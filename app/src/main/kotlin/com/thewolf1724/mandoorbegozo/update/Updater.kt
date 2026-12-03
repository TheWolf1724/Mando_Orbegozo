// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val progress: Float) : UpdateState
    data object Installing : UpdateState
    data class NeedsConfirmation(val intent: Intent) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Actualización remota: consulta la última publicación de GitHub (como mucho una vez al día, o
 * a petición), descarga la APK, comprueba tamaño y SHA-256 y la entrega al instalador de
 * Android, que además exige la misma firma que la instalada. No se envía ningún dato.
 */
object Updater {
    private const val TAG = "Actualizacion"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val MAX_APK_BYTES = 100L * 1024 * 1024
    private const val MAX_JSON_BYTES = 256 * 1024

    private val mutable = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = mutable

    private class UpdateError(message: String) : IOException(message)

    /** [manual] ignora el intervalo diario y muestra también "al día" y los fallos. */
    suspend fun check(context: Context, installed: String, manual: Boolean) {
        if (mutable.value.let { it is UpdateState.Downloading || it is UpdateState.Installing || it is UpdateState.NeedsConfirmation }) return
        val prefs = context.getSharedPreferences("actualizaciones", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("ultima", 0) in 0 until DAY_MS) return
        if (manual) mutable.value = UpdateState.Checking
        try {
            val release = withContext(Dispatchers.IO) { fetch() }
            val newer = release != null && Releases.isNewer(release.version, installed)
            // Solo se da por consultado el día si no hay nada pendiente: un aviso no atendido reaparece.
            if (!newer) prefs.edit().putLong("ultima", now).apply()
            mutable.value = when {
                newer -> UpdateState.Available(release)
                manual -> UpdateState.UpToDate
                else -> UpdateState.Idle
            }
        } catch (e: CancellationException) {
            mutable.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            Log.i(TAG, "Sin comprobar versiones: ${e.message}")
            mutable.value = if (manual) UpdateState.Failed("No se pudo consultar GitHub. Revisa la conexión.") else UpdateState.Idle
        }
    }

    private fun open(link: String): HttpURLConnection = (URL(link).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "MandoOrbegozo")
    }

    /** Nulo si el repositorio aún no tiene publicaciones. */
    private fun fetch(): AppRelease? {
        val conn = open(Releases.API)
        try {
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw UpdateError("GitHub respondió ${conn.responseCode}")
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_JSON_BYTES) throw UpdateError("Respuesta demasiado grande")
                }
            }
            return Releases.parse(out.toString(Charsets.UTF_8.name()))
        } finally {
            conn.disconnect()
        }
    }

    /** Descarga, verifica e instala. La primera vez Android pide permitir instalar a la app. */
    suspend fun install(context: Context, release: AppRelease) {
        if (mutable.value.let { it is UpdateState.Downloading || it is UpdateState.Installing }) return
        val url = release.apkUrl
        val sha = release.apkSha256
        if (url == null || sha == null || !url.startsWith(Releases.DOWNLOAD_PREFIX)) {
            mutable.value = UpdateState.Failed("Esta versión no trae una APK verificable")
            return
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            // Se deja el aviso en pantalla: al volver con el permiso se pulsa "Actualizar" otra vez.
            mutable.value = UpdateState.Available(release)
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return
        }
        mutable.value = UpdateState.Downloading(0f)
        val apk = File(context.cacheDir, "actualizacion.apk")
        try {
            withContext(Dispatchers.IO) {
                download(url, release.apkSize, sha, apk)
                mutable.value = UpdateState.Installing
                commit(context, apk)
            }
        } catch (e: CancellationException) {
            mutable.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Fallo al actualizar", e)
            mutable.value = UpdateState.Failed((e as? UpdateError)?.message ?: "No se pudo descargar la actualización")
        } finally {
            apk.delete()
        }
    }

    private suspend fun download(link: String, size: Long, sha: String, target: File) {
        val conn = open(link)
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw UpdateError("GitHub no entregó la descarga (${conn.responseCode})")
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            conn.inputStream.use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        done += n
                        if (done > MAX_APK_BYTES) throw UpdateError("La descarga es demasiado grande")
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        if (size > 0) mutable.value = UpdateState.Downloading((done.toFloat() / size).coerceAtMost(1f))
                    }
                }
            }
            if (size > 0 && done != size) throw UpdateError("La descarga quedó incompleta")
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != sha) throw UpdateError("La APK descargada no coincide con la publicada")
        } finally {
            conn.disconnect()
        }
    }

    private fun commit(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                apk.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apk.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val intent = Intent(context, InstallResultReceiver::class.java)
                // Mutable: el instalador añade el resultado al intent (que es explícito).
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    internal fun onResult(context: Context, status: Int, message: String?, confirm: Intent?) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirm == null) {
                    mutable.value = UpdateState.Failed("Android no pidió la confirmación")
                    return
                }
                // Con la app en segundo plano Android ignora la apertura: queda el botón "Instalar".
                mutable.value = UpdateState.NeedsConfirmation(confirm)
                confirm(context, confirm)
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> mutable.value = UpdateState.Idle
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                mutable.value = UpdateState.Failed("Android rechaza la actualización (firma o versión distinta)")
            else -> mutable.value = UpdateState.Failed(message ?: "No se pudo instalar")
        }
    }

    fun confirm(context: Context, intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { mutable.value = UpdateState.Failed("No se pudo abrir la confirmación de Android") }
    }

    fun dismiss() {
        mutable.value = UpdateState.Idle
    }
}

/** Recibe el resultado del instalador del sistema. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        @Suppress("DEPRECATION")
        val confirm: Intent? = intent.getParcelableExtra(Intent.EXTRA_INTENT)
        Updater.onResult(context, status, message, confirm)
    }
}
