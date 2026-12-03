// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thewolf1724.mandoorbegozo.data.ExplorerSettings
import com.thewolf1724.mandoorbegozo.data.RemoteButton
import com.thewolf1724.mandoorbegozo.data.Store
import com.thewolf1724.mandoorbegozo.explorer.Candidate
import com.thewolf1724.mandoorbegozo.explorer.SearchPlan
import com.thewolf1724.mandoorbegozo.ir.IrCode
import com.thewolf1724.mandoorbegozo.ir.IrSender
import com.thewolf1724.mandoorbegozo.update.AppRelease
import com.thewolf1724.mandoorbegozo.update.Updater
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val sender = IrSender(app)

    private val known: List<Candidate> = runCatching {
        app.assets.open("candidatos.txt").bufferedReader().use { SearchPlan.parseCandidates(it.readText()) }
    }.getOrDefault(emptyList())

    var buttons by mutableStateOf(store.loadButtons())
        private set

    var explorer by mutableStateOf(store.loadExplorer())
        private set

    /** Nulo si faltan portadoras o las direcciones no se entienden. */
    var plan by mutableStateOf(buildPlan())
        private set

    var scanning by mutableStateOf(false)
        private set

    /** Últimos códigos emitidos por el explorador, el más reciente primero. */
    var recent by mutableStateOf(emptyList<Candidate>())
        private set

    /** Mensaje breve para el usuario (fallos de emisión, confirmaciones). */
    var message by mutableStateOf<String?>(null)

    var autoUpdate by mutableStateOf(store.autoUpdate)
        private set

    private var scanJob: Job? = null

    /** Nombre del botón cuya repetición está en marcha (para poder detenerla). */
    var repeating by mutableStateOf<String?>(null)
        private set
    private var repeatJob: Job? = null

    init {
        if (autoUpdate) checkUpdates(manual = false)
    }

    // ---------- Mando ----------

    /** Código que acabará emitiendo el botón, siguiendo la repetición un solo nivel. */
    fun codeOf(button: RemoteButton): IrCode? =
        button.code ?: buttons.firstOrNull { it.id == button.repeatOf }?.code

    fun press(button: RemoteButton) {
        stopRepeat()
        val code = codeOf(button)
        if (code == null) {
            message = "\"${button.name}\" aún no tiene código. Búscalo en Explorador o edítalo."
            return
        }
        val times = if (button.code == null) button.times else 1
        // LAZY: el trabajo queda asignado antes de ejecutarse, aunque termine sin suspenderse.
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            if (times > 1) repeating = button.name
            try {
                for (i in 0 until times) {
                    val error = sender.send(code)
                    if (error != null) {
                        message = error
                        break
                    }
                    if (i < times - 1) delay(REPEAT_GAP_MS)
                }
            } finally {
                if (repeatJob === coroutineContext[Job]) repeating = null
            }
        }
        repeatJob = job
        job.start()
    }

    fun stopRepeat() {
        repeatJob?.cancel()
        repeatJob = null
        repeating = null
    }

    fun test(code: IrCode) {
        viewModelScope.launch { message = sender.send(code) ?: "Enviado: ${code.describe()}" }
    }

    fun newButton() = RemoteButton(UUID.randomUUID().toString(), "")

    fun save(button: RemoteButton) {
        val list = buttons.toMutableList()
        val index = list.indexOfFirst { it.id == button.id }
        if (index >= 0) list[index] = button else list += button
        update(list)
    }

    fun delete(id: String) {
        update(buttons.filter { it.id != id }.map { if (it.repeatOf == id) it.copy(repeatOf = null, times = 1) else it })
    }

    fun move(id: String, offset: Int) {
        val list = buttons.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        val to = from + offset
        if (from < 0 || to !in list.indices) return
        list.add(to, list.removeAt(from))
        update(list)
    }

    private fun update(list: List<RemoteButton>) {
        buttons = list
        store.saveButtons(list)
    }

    // ---------- Explorador ----------

    private fun buildPlan(): SearchPlan? {
        val s = explorer
        val protocol = s.mode.protocol
        val addresses = if (protocol == null || protocol.addressBits == 0) {
            emptyList()
        } else {
            SearchPlan.parseAddresses(s.addressText(), protocol) ?: return null
        }
        return SearchPlan.build(s.mode, s.frequencies, addresses, known)
    }

    fun position(): Int = explorer.position().coerceIn(0, ((plan?.size ?: 1) - 1).coerceAtLeast(0))

    /** Cambia ajustes: detiene el barrido; si cambian portadoras o direcciones, vuelve al principio. */
    fun configure(settings: ExplorerSettings) {
        pause()
        val old = explorer
        explorer = when {
            // El orden de todos los barridos depende de cuántas portadoras haya.
            settings.frequencies != old.frequencies -> settings.copy(positions = emptyMap())
            settings.addresses != old.addresses -> settings.copy(positions = settings.positions - settings.mode)
            else -> settings
        }
        plan = buildPlan()
        store.saveExplorer(explorer)
    }

    private fun setPosition(index: Int) {
        explorer = explorer.copy(positions = explorer.positions + (explorer.mode to index))
    }

    private suspend fun emit(index: Int): Boolean {
        val candidate = plan?.get(index) ?: return false
        setPosition(index)
        val error = sender.send(candidate.code)
        if (error != null) {
            message = error
            return false
        }
        recent = (listOf(candidate) + recent).distinctBy { it.code }.take(RECENT_SIZE)
        return true
    }

    /** Barrido automático desde la posición actual. */
    fun start() {
        val current = plan ?: return
        if (scanning) return
        scanning = true
        scanJob = viewModelScope.launch {
            var index = position()
            val started = SystemClock.elapsedRealtime()
            while (index < current.size && emit(index)) {
                delay(explorer.intervalMs)
                index++
                // Se está mandando órdenes a un calefactor: no se barre sin supervisión.
                if (index < current.size && SystemClock.elapsedRealtime() - started >= SAFETY_PAUSE_MS) {
                    setPosition(index)
                    message = "Pausa de seguridad: mira el calefactor y pulsa Iniciar para seguir"
                    break
                }
            }
            if (index >= current.size) {
                message = "Barrido terminado: comprueba cómo ha quedado el calefactor"
                setPosition(0)
            }
            scanning = false
            store.saveExplorer(explorer)
        }
    }

    fun pause() {
        scanJob?.cancel()
        scanJob = null
        if (scanning) {
            scanning = false
            store.saveExplorer(explorer)
        }
    }

    /** Avanza o retrocede un código y lo emite. */
    fun step(offset: Int) {
        val current = plan ?: return
        pause()
        val index = (position() + offset).coerceIn(0, current.size - 1)
        viewModelScope.launch {
            emit(index)
            store.saveExplorer(explorer)
        }
    }

    fun restart() {
        pause()
        setPosition(0)
        recent = emptyList()
        store.saveExplorer(explorer)
    }

    /** Guarda un código encontrado en un botón existente ([buttonId]) o en uno nuevo. */
    fun assign(code: IrCode, buttonId: String?, newName: String) {
        val button = buttons.firstOrNull { it.id == buttonId } ?: newButton().copy(name = newName.trim())
        if (button.name.isBlank()) return
        save(button.copy(code = code, repeatOf = null, times = 1))
        message = "Guardado en \"${button.name}\""
    }

    // ---------- Actualización ----------

    fun checkUpdates(manual: Boolean) {
        // La versión de depuración tiene otro identificador: no puede instalar la publicada.
        if (BuildConfig.DEBUG) {
            if (manual) message = "La versión de depuración no se actualiza"
            return
        }
        viewModelScope.launch { Updater.check(getApplication(), BuildConfig.VERSION_NAME, manual) }
    }

    fun installUpdate(release: AppRelease) {
        viewModelScope.launch { Updater.install(getApplication(), release) }
    }

    fun setAutoUpdates(enabled: Boolean) {
        autoUpdate = enabled
        store.autoUpdate = enabled
    }

    private companion object {
        const val REPEAT_GAP_MS = 350L
        const val RECENT_SIZE = 8
        const val SAFETY_PAUSE_MS = 5L * 60 * 1000
    }
}
