// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.ir

/**
 * Convierte un [IrCode] en el patrón que pide ConsumerIrManager: microsegundos alternos de
 * emisión y silencio, empezando siempre por emisión.
 */
object IrEncoder {

    /** [toggle] solo lo usan RC5 y RC6: debe cambiar en cada pulsación. */
    fun encode(code: IrCode, toggle: Boolean = false): IntArray = when (code.protocol) {
        Protocol.NEC -> pulseDistance(9000, 4500, bytes(code.address, code.address.inv(), code.command, code.command.inv()))
        Protocol.NECEXT -> pulseDistance(9000, 4500, (code.address.toLong() and 0xFFFF) or ((code.command.toLong() and 0xFFFF) shl 16))
        Protocol.SAMSUNG32 -> pulseDistance(4500, 4500, bytes(code.address, code.address, code.command, code.command.inv()))
        Protocol.RC5 -> rc5(code.address, code.command, toggle)
        Protocol.RC6 -> rc6(code.address, code.command, toggle)
        Protocol.SONY12 -> sony12(code.address, code.command)
        Protocol.SYMPHONY -> symphony(code.command)
        Protocol.RAW -> code.raw.toIntArray()
    }

    private fun bytes(b0: Int, b1: Int, b2: Int, b3: Int): Long =
        (b0.toLong() and 0xFF) or ((b1.toLong() and 0xFF) shl 8) or
            ((b2.toLong() and 0xFF) shl 16) or ((b3.toLong() and 0xFF) shl 24)

    /** Familia NEC: 32 bits, el menos significativo primero; el valor del bit lo da el silencio. */
    private fun pulseDistance(headerMark: Int, headerSpace: Int, data: Long): IntArray {
        val out = ArrayList<Int>(67)
        out += headerMark
        out += headerSpace
        for (i in 0 until 32) {
            out += 560
            out += if ((data shr i) and 1L == 1L) 1690 else 560
        }
        out += 560
        return out.toIntArray()
    }

    /** Acumula tramos Manchester uniendo los contiguos del mismo nivel. */
    private class Signal {
        private val out = ArrayList<Int>()
        private var markLast = false

        fun add(mark: Boolean, micros: Int) {
            if (out.isEmpty() && !mark) return // no se puede empezar con silencio
            if (out.isNotEmpty() && mark == markLast) out[out.lastIndex] += micros else out += micros
            markLast = mark
        }

        fun build(): IntArray = (if (markLast) out else out.dropLast(1)).toIntArray()
    }

    /** RC5 (con el bit de campo para órdenes 64-127): 1 = silencio-emisión. */
    private fun rc5(address: Int, command: Int, toggle: Boolean): IntArray {
        val bits = ArrayList<Boolean>(14)
        bits += true
        bits += command < 64
        bits += toggle
        for (i in 4 downTo 0) bits += (address shr i) and 1 == 1
        for (i in 5 downTo 0) bits += (command shr i) and 1 == 1
        val signal = Signal()
        for (bit in bits) {
            signal.add(!bit, 889)
            signal.add(bit, 889)
        }
        return signal.build()
    }

    /** RC6 modo 0: 1 = emisión-silencio; el bit de alternancia dura el doble. */
    private fun rc6(address: Int, command: Int, toggle: Boolean): IntArray {
        val signal = Signal()
        signal.add(true, 2666)
        signal.add(false, 889)
        fun bit(value: Boolean, half: Int = 444) {
            signal.add(value, half)
            signal.add(!value, half)
        }
        bit(true) // inicio
        repeat(3) { bit(false) } // modo 0
        bit(toggle, 889)
        for (i in 7 downTo 0) bit((address shr i) and 1 == 1)
        for (i in 7 downTo 0) bit((command shr i) and 1 == 1)
        return signal.build()
    }

    /** Sony SIRC de 12 bits: se emite tres veces con un periodo de 45 ms. */
    private fun sony12(address: Int, command: Int): IntArray {
        val data = (command and 0x7F) or ((address and 0x1F) shl 7)
        val frame = ArrayList<Int>(26)
        frame += 2400
        frame += 600
        for (i in 0 until 12) {
            frame += if ((data shr i) and 1 == 1) 1200 else 600
            frame += 600
        }
        frame[frame.lastIndex] += 45_000 - frame.sum()
        return repeatFrame(frame, 3)
    }

    /**
     * 12 bits, el más significativo primero; es el formato capturado del ventilador Orbegozo
     * SF0243 (Flipper-IRDB). La trama se repite cuatro veces.
     */
    private fun symphony(command: Int): IntArray {
        val frame = ArrayList<Int>(24)
        for (i in 11 downTo 0) {
            val one = (command shr i) and 1 == 1
            frame += if (one) 1280 else 430
            frame += if (one) 430 else 1270
        }
        frame[frame.lastIndex] += 7270
        return repeatFrame(frame, 4)
    }

    private fun repeatFrame(frame: List<Int>, times: Int): IntArray =
        List(times) { frame }.flatten().dropLast(1).toIntArray()
}
