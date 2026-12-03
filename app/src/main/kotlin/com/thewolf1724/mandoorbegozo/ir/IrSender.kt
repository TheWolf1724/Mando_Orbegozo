// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Envía códigos por el emisor infrarrojo del móvil, de uno en uno. */
class IrSender(context: Context) {
    private val manager = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    private val mutex = Mutex()
    private var toggle = false

    val available: Boolean = manager?.hasIrEmitter() == true

    /** Texto con las portadoras que declara el móvil (para la pantalla de ajustes). */
    fun frequencyRanges(): String = runCatching {
        manager?.carrierFrequencies?.joinToString { "${it.minFrequency}-${it.maxFrequency} Hz" }
    }.getOrNull().orEmpty()

    /** Devuelve nulo si se envió, o el motivo del fallo para enseñarlo en pantalla. */
    suspend fun send(code: IrCode): String? {
        val ir = manager
        if (ir == null || !available) return "Este móvil no tiene emisor infrarrojo"
        if (!code.isValid()) return "El código no es válido"
        return mutex.withLock {
            toggle = !toggle
            val pattern = IrEncoder.encode(code, toggle)
            withContext(Dispatchers.Default) {
                runCatching { ir.transmit(code.frequency, pattern) }
                    .exceptionOrNull()
                    ?.let { "No se pudo emitir a ${code.frequency} Hz: ${it.message}" }
            }
        }
    }
}
