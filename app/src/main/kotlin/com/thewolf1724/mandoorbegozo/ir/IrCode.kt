// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.ir

import org.json.JSONArray
import org.json.JSONObject

/** Protocolos que la app sabe generar. [RAW] es una captura en microsegundos (plan B). */
enum class Protocol(val label: String, val addressBits: Int, val commandBits: Int) {
    NEC("NEC", 8, 8),
    NECEXT("NECext", 16, 16),
    SAMSUNG32("Samsung32", 8, 8),
    RC5("RC5", 5, 7),
    RC6("RC6", 8, 8),
    SONY12("Sony 12", 5, 7),
    SYMPHONY("Symphony 12", 0, 12),
    RAW("Captura", 0, 0),
}

/**
 * Una orden infrarroja completa: protocolo, portadora y datos. En [Protocol.RAW] solo cuentan
 * [frequency] y [raw] (tiempos alternos de emisión y silencio, empezando por emisión).
 */
data class IrCode(
    val protocol: Protocol,
    val frequency: Int,
    val address: Int = 0,
    val command: Int = 0,
    val raw: List<Int> = emptyList(),
) {
    /** Texto corto para listas y para identificar el código encontrado. */
    fun describe(): String {
        val khz = if (frequency % 1000 == 0) "${frequency / 1000} kHz" else "$frequency Hz"
        return when (protocol) {
            Protocol.RAW -> "Captura de ${raw.size} tiempos · $khz"
            Protocol.SYMPHONY -> "${protocol.label} · ${hex(command, 12)} · $khz"
            else -> "${protocol.label} · dir ${hex(address, protocol.addressBits)} · " +
                "cmd ${hex(command, protocol.commandBits)} · $khz"
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("p", protocol.name)
        .put("f", frequency)
        .put("a", address)
        .put("c", command)
        .also { if (raw.isNotEmpty()) it.put("r", JSONArray(raw)) }

    companion object {
        const val MIN_FREQUENCY = 20_000
        const val MAX_FREQUENCY = 60_000
        const val MAX_RAW_ENTRIES = 1_000

        /** Límite de ConsumerIrManager para una transmisión. */
        const val MAX_RAW_MICROS = 2_000_000L

        fun hex(value: Int, bits: Int): String =
            value.toString(16).uppercase().padStart((bits + 3) / 4, '0')

        /** Nulo si los datos guardados no forman un código transmisible. */
        fun fromJson(o: JSONObject): IrCode? {
            val protocol = Protocol.entries.firstOrNull { it.name == o.optString("p") } ?: return null
            val list = o.optJSONArray("r")
            val raw = if (list == null) emptyList() else List(list.length()) { list.optInt(it) }
            return IrCode(protocol, o.optInt("f"), o.optInt("a"), o.optInt("c"), raw).takeIf { it.isValid() }
        }

        /**
         * Lee una captura escrita como números separados por comas, espacios o saltos de línea,
         * con un "RAW 38000:" opcional delante (formato que imprime el sketch de Arduino).
         */
        fun parseRaw(text: String, defaultFrequency: Int): IrCode? {
            val header = Regex("""^\s*RAW\s+(\d+)\s*:""", RegexOption.IGNORE_CASE).find(text)
            val frequency = header?.groupValues?.get(1)?.toIntOrNull() ?: defaultFrequency
            val body = if (header != null) text.substring(header.range.last + 1) else text
            val tokens = body.split(Regex("""[\s,;]+""")).filter { it.isNotEmpty() }
            val values = tokens.map { it.toIntOrNull() ?: return null }
            return IrCode(Protocol.RAW, frequency, raw = values).takeIf { it.isValid() }
        }
    }

    fun isValid(): Boolean {
        if (frequency !in MIN_FREQUENCY..MAX_FREQUENCY) return false
        if (protocol == Protocol.RAW) {
            return raw.size in 2..MAX_RAW_ENTRIES && raw.all { it > 0 } &&
                raw.sumOf { it.toLong() } <= MAX_RAW_MICROS
        }
        return address in 0 until (1 shl protocol.addressBits) && command in 0 until (1 shl protocol.commandBits)
    }
}
