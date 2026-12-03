// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.data

import android.content.Context
import com.thewolf1724.mandoorbegozo.explorer.ScanMode
import com.thewolf1724.mandoorbegozo.explorer.SearchPlan
import com.thewolf1724.mandoorbegozo.ir.IrCode
import org.json.JSONArray
import org.json.JSONObject

/**
 * Botón del mando. Emite su [code] propio o, si no tiene, repite [times] veces el del botón
 * [repeatOf] (así "Máximo" puede ser "Subir" muchas veces).
 */
data class RemoteButton(
    val id: String,
    val name: String,
    val code: IrCode? = null,
    val repeatOf: String? = null,
    val times: Int = 1,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("nombre", name)
        .also { o ->
            code?.let { o.put("codigo", it.toJson()) }
            repeatOf?.let { o.put("repite", it).put("veces", times) }
        }

    companion object {
        const val MAX_TIMES = 60

        val DEFAULTS = listOf(
            RemoteButton("encendido", "Encendido"),
            RemoteButton("subir", "Subir"),
            RemoteButton("bajar", "Bajar"),
            RemoteButton("maximo", "Máximo", repeatOf = "subir", times = 25),
            RemoteButton("fijar", "Fijar"),
            RemoteButton("temporizador", "Temporizador"),
            RemoteButton("modo", "Modo"),
        )

        fun listToJson(buttons: List<RemoteButton>): String = JSONArray(buttons.map { it.toJson() }).toString()

        /** Nulo si el texto no es una lista (se usan los de fábrica). Un botón dañado se descarta solo él. */
        fun listFromJson(text: String): List<RemoteButton>? = runCatching {
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { i -> runCatching {
                val o = array.getJSONObject(i)
                RemoteButton(
                    id = o.getString("id"),
                    name = o.getString("nombre"),
                    code = o.optJSONObject("codigo")?.let { IrCode.fromJson(it) },
                    repeatOf = o.optString("repite").takeIf { it.isNotEmpty() },
                    times = o.optInt("veces", 1).coerceIn(1, MAX_TIMES),
                )
            }.getOrNull() }
        }.getOrNull()
    }
}

/** Ajustes del explorador, incluida la posición para reanudar. */
data class ExplorerSettings(
    val mode: ScanMode = ScanMode.KNOWN,
    val frequencies: List<Int> = listOf(38_000),
    val addresses: Map<ScanMode, String> = emptyMap(),
    val intervalMs: Long = 1_200,
    val positions: Map<ScanMode, Int> = emptyMap(),
) {
    fun addressText(): String = addresses[mode] ?: mode.defaultAddresses
    fun position(): Int = positions[mode] ?: 0
}

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("datos", Context.MODE_PRIVATE)

    fun loadButtons(): List<RemoteButton> =
        prefs.getString("botones", null)?.let { RemoteButton.listFromJson(it) } ?: RemoteButton.DEFAULTS

    fun saveButtons(buttons: List<RemoteButton>) {
        prefs.edit().putString("botones", RemoteButton.listToJson(buttons)).apply()
    }

    fun loadExplorer(): ExplorerSettings {
        val o = runCatching { JSONObject(prefs.getString("explorador", null) ?: "{}") }.getOrDefault(JSONObject())
        val defaults = ExplorerSettings()
        val frequencies = o.optJSONArray("frecuencias")?.let { a -> List(a.length()) { a.optInt(it) } }
        fun <T> byMode(key: String, read: (JSONObject, String) -> T): Map<ScanMode, T> {
            val map = o.optJSONObject(key) ?: return emptyMap()
            return ScanMode.entries.filter { map.has(it.name) }.associateWith { read(map, it.name) }
        }
        return ExplorerSettings(
            mode = ScanMode.entries.firstOrNull { it.name == o.optString("modo") } ?: defaults.mode,
            frequencies = frequencies?.filter { it in SearchPlan.FREQUENCIES }?.takeIf { it.isNotEmpty() } ?: defaults.frequencies,
            addresses = byMode("direcciones") { m, k -> m.optString(k) },
            intervalMs = o.optLong("intervalo", defaults.intervalMs).coerceIn(400, 5_000),
            positions = byMode("posiciones") { m, k -> m.optInt(k) },
        )
    }

    fun saveExplorer(s: ExplorerSettings) {
        val o = JSONObject()
            .put("modo", s.mode.name)
            .put("frecuencias", JSONArray(s.frequencies))
            .put("intervalo", s.intervalMs)
            .put("direcciones", JSONObject(s.addresses.mapKeys { it.key.name }))
            .put("posiciones", JSONObject(s.positions.mapKeys { it.key.name }))
        prefs.edit().putString("explorador", o.toString()).apply()
    }

    var autoUpdate: Boolean
        get() = prefs.getBoolean("buscar_actualizaciones", true)
        set(value) = prefs.edit().putBoolean("buscar_actualizaciones", value).apply()
}
