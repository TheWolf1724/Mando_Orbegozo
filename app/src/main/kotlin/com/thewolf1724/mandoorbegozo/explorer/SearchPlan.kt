// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.explorer

import com.thewolf1724.mandoorbegozo.ir.IrCode
import com.thewolf1724.mandoorbegozo.ir.Protocol

/** Qué recorre el explorador. [protocol] nulo = lista de códigos ya publicados. */
enum class ScanMode(val label: String, val protocol: Protocol?, val defaultAddresses: String) {
    KNOWN("Conocidos", null, ""),
    NEC("NEC", Protocol.NEC, "00, 80, 01"),
    SYMPHONY("Symphony 12", Protocol.SYMPHONY, ""),
    NECEXT("NECext", Protocol.NECEXT, "FC00, CDAB"),
    SAMSUNG32("Samsung32", Protocol.SAMSUNG32, "07, 00"),
    RC5("RC5", Protocol.RC5, "00-1F"),
    RC6("RC6", Protocol.RC6, "00, 04"),
    SONY12("Sony 12", Protocol.SONY12, "01-1F"),
}

/** Código ya publicado que merece probarse antes de barrer. */
data class Candidate(val label: String, val code: IrCode)

/** Recorrido ordenado y direccionable por posición (permite pausar, retroceder y reanudar). */
class SearchPlan(val size: Int, private val item: (Int) -> Candidate) {
    operator fun get(index: Int): Candidate = item(index.coerceIn(0, size - 1))

    companion object {
        val FREQUENCIES = listOf(38_000, 36_000, 40_000)

        private const val MAX_ADDRESSES = 65_536

        /**
         * Lista de direcciones en hexadecimal, separadas por comas, con rangos "00-1F".
         * Nulo si algo no se entiende o no cabe en el protocolo.
         */
        fun parseAddresses(text: String, protocol: Protocol): List<Int>? {
            val limit = 1 shl protocol.addressBits
            val out = LinkedHashSet<Int>()
            for (token in text.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }) {
                val ends = token.split('-').map { it.trim().toIntOrNull(16) ?: return null }
                if (ends.size > 2 || ends.any { it !in 0 until limit }) return null
                if (ends.first() > ends.last()) return null
                if (ends.last() - ends.first() >= MAX_ADDRESSES) return null
                for (a in ends.first()..ends.last()) out += a
                if (out.size > MAX_ADDRESSES) return null
            }
            return out.toList().takeIf { it.isNotEmpty() }
        }

        private fun commands(protocol: Protocol): List<Int> = when (protocol) {
            // En NECext se barre el byte bajo y el alto es su inverso, como en NEC.
            Protocol.NECEXT -> List(256) { it or ((it.inv() and 0xFF) shl 8) }
            // El ventilador Orbegozo usa 0xD8x-0xD9x: ese bloque va primero.
            Protocol.SYMPHONY -> (0xD80..0xDFF).toList() + (0..0xFFF).filter { it !in 0xD80..0xDFF }
            else -> List(1 shl protocol.commandBits) { it }
        }

        /**
         * Orden: para cada dirección, cada portadora, todas las órdenes. Así cada dirección se
         * agota en las tres portadoras antes de pasar a la siguiente. Los códigos conocidos se
         * prueban uno a uno en todas las portadoras elegidas.
         */
        fun build(mode: ScanMode, frequencies: List<Int>, addresses: List<Int>, known: List<Candidate>): SearchPlan? {
            if (frequencies.isEmpty()) return null
            val protocol = mode.protocol
            if (protocol == null) {
                if (known.isEmpty()) return null
                return SearchPlan(known.size * frequencies.size) { i ->
                    val base = known[i / frequencies.size]
                    base.copy(code = base.code.copy(frequency = frequencies[i % frequencies.size]))
                }
            }
            val addressList = if (protocol.addressBits == 0) listOf(0) else addresses
            if (addressList.isEmpty()) return null
            val commandList = commands(protocol)
            val total = addressList.size.toLong() * frequencies.size * commandList.size
            if (total > Int.MAX_VALUE) return null
            return SearchPlan(total.toInt()) { i ->
                val block = commandList.size * frequencies.size
                val address = addressList[i / block]
                val frequency = frequencies[(i % block) / commandList.size]
                val code = IrCode(protocol, frequency, address, commandList[i % commandList.size])
                Candidate(mode.label, code)
            }
        }

        /** Formato de assets/candidatos.txt: PROTOCOLO;portadora;dirección;orden;nombre[;tiempos]. */
        fun parseCandidates(text: String): List<Candidate> = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val f = line.split(';')
                if (f.size < 5) return@mapNotNull null
                val protocol = Protocol.entries.firstOrNull { it.name == f[0] } ?: return@mapNotNull null
                val frequency = f[1].toIntOrNull() ?: return@mapNotNull null
                val raw = f.getOrNull(5)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()
                val code = IrCode(protocol, frequency, f[2].toIntOrNull(16) ?: 0, f[3].toIntOrNull(16) ?: 0, raw)
                Candidate(f[4], code).takeIf { code.isValid() }
            }
            .toList()
    }
}
