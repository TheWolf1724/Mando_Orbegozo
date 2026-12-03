// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo

import com.thewolf1724.mandoorbegozo.data.RemoteButton
import com.thewolf1724.mandoorbegozo.explorer.ScanMode
import com.thewolf1724.mandoorbegozo.explorer.SearchPlan
import com.thewolf1724.mandoorbegozo.ir.IrCode
import com.thewolf1724.mandoorbegozo.ir.IrEncoder
import com.thewolf1724.mandoorbegozo.ir.Protocol
import com.thewolf1724.mandoorbegozo.update.Releases
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoreTest {
    /** Lee los 32 bits (LSB primero) de una trama de la familia NEC. */
    private fun bits32(pattern: IntArray): Long {
        var value = 0L
        for (i in 0 until 32) if (pattern[3 + 2 * i] > 1000) value = value or (1L shl i)
        return value
    }

    private fun code(p: Protocol, a: Int, c: Int, f: Int = 38_000) = IrCode(p, f, a, c)

    @Test fun necLlevaDireccionOrdenYSusInversos() {
        val pattern = IrEncoder.encode(code(Protocol.NEC, 0x00, 0x8C))
        assertEquals(67, pattern.size)
        assertEquals(9000, pattern[0])
        assertEquals(4500, pattern[1])
        assertEquals(0x738CFF00L, bits32(pattern))
    }

    @Test fun necExtendidoYSamsung() {
        assertEquals(0x5EA1CDABL, bits32(IrEncoder.encode(code(Protocol.NECEXT, 0xCDAB, 0x5EA1))))
        val samsung = IrEncoder.encode(code(Protocol.SAMSUNG32, 0x07, 0x02))
        assertEquals(4500, samsung[0])
        assertEquals(0xFD020707L, bits32(samsung))
    }

    @Test fun symphonyReproduceLaCapturaDelVentiladorOrbegozo() {
        // 0xD81 = 110110000001: la captura de POWER de Flipper-IRDB (1309/376 = 1, 433/1252 = 0).
        val pattern = IrEncoder.encode(code(Protocol.SYMPHONY, 0, 0xD81))
        assertEquals(4 * 24 - 1, pattern.size)
        assertArrayEquals(intArrayOf(1280, 430, 1280, 430, 430, 1270), pattern.copyOfRange(0, 6))
        assertEquals(1280, pattern[22])
        assertEquals(7700, pattern[23])
    }

    /** Reconstruye los medios bits de una señal Manchester a partir de las duraciones. */
    private fun halves(pattern: IntArray, unit: Int): String = buildString {
        pattern.forEachIndexed { i, d ->
            repeat((d + unit / 2) / unit) { append(if (i % 2 == 0) '1' else '0') }
        }
    }

    @Test fun rc5CodificaCatorceBits() {
        // S1=1, campo=1, T=0, dirección 00101, orden 110101. Un 1 es "01" y un 0 es "10".
        val bits = "11" + "0" + "00101" + "110101"
        val expected = bits.map { if (it == '1') "01" else "10" }.joinToString("").drop(1).trimEnd('0')
        assertEquals(expected, halves(IrEncoder.encode(code(Protocol.RC5, 5, 0x35, 36_000)), 889))
    }

    @Test fun rc6EmpiezaPorSuCabecera() {
        val pattern = IrEncoder.encode(code(Protocol.RC6, 0, 0x0C, 36_000))
        // Cabecera, inicio (1), modo 000 y alternancia 0 de doble duración.
        assertTrue(halves(pattern, 444).startsWith("111111" + "00" + "10" + "010101" + "0011"))
    }

    @Test fun sonyRepiteTresTramasDe45ms() {
        val pattern = IrEncoder.encode(code(Protocol.SONY12, 1, 0x15, 40_000))
        assertEquals(3 * 26 - 1, pattern.size)
        assertEquals(45_000, pattern.copyOfRange(0, 26).sum())
        assertEquals(1200, pattern[2]) // el bit menos significativo de 0x15 es 1
        assertEquals(600, pattern[4])
    }

    @Test fun todosLosProtocolosGeneranPatronesValidos() {
        for (protocol in Protocol.entries.filter { it != Protocol.RAW }) {
            for (command in listOf(0, (1 shl protocol.commandBits) - 1)) {
                for (toggle in listOf(false, true)) {
                    val pattern = IrEncoder.encode(code(protocol, 0, command), toggle)
                    assertTrue("$protocol", pattern.all { it > 0 })
                    assertTrue("$protocol", pattern.size % 2 == 1)
                    assertTrue("$protocol", pattern.sum() < 2_000_000)
                }
            }
        }
    }

    @Test fun capturaDelArduinoYValoresInvalidos() {
        val parsed = IrCode.parseRaw("RAW 38000: 9000,4500, 560\n", 36_000)
        assertEquals(38_000, parsed?.frequency)
        assertEquals(listOf(9000, 4500, 560), parsed?.raw)
        assertEquals(36_000, IrCode.parseRaw("100 200", 36_000)?.frequency)
        assertNull(IrCode.parseRaw("hola", 38_000))
        assertNull(IrCode.parseRaw("", 38_000))
        assertNull(IrCode.parseRaw("-5,10", 38_000))
        assertNull(IrCode.parseRaw("3000000,1", 38_000))
        assertFalse(code(Protocol.NEC, 256, 0).isValid())
        assertFalse(code(Protocol.NEC, 0, 0, 100).isValid())
    }

    @Test fun losBotonesSobrevivenAlGuardado() {
        val buttons = RemoteButton.DEFAULTS.map {
            if (it.id == "subir") it.copy(code = code(Protocol.NEC, 0, 0x98)) else it
        } + RemoteButton("x", "Raw", code = IrCode(Protocol.RAW, 40_000, raw = listOf(1, 2, 3)))
        assertEquals(buttons, RemoteButton.listFromJson(RemoteButton.listToJson(buttons)))
        assertNull(RemoteButton.listFromJson("no es json"))
    }

    @Test fun direccionesEnHexadecimalYRangos() {
        assertEquals(listOf(0, 0x80, 1, 2), SearchPlan.parseAddresses("00, 80, 01-02, 80", Protocol.NEC))
        assertEquals(65_536, SearchPlan.parseAddresses("0-FFFF", Protocol.NECEXT)?.size)
        for (bad in listOf("", "100", "zz", "5-1", "1-2-3", "0-7FFFFFFF", "-1")) {
            assertNull(bad, SearchPlan.parseAddresses(bad, Protocol.NEC))
        }
    }

    @Test fun elBarridoRecorreOrdenesPortadorasYDirecciones() {
        val plan = SearchPlan.build(ScanMode.NEC, listOf(38_000, 36_000), listOf(0, 0x80), emptyList())!!
        assertEquals(2 * 2 * 256, plan.size)
        assertEquals(code(Protocol.NEC, 0, 0), plan[0].code)
        assertEquals(code(Protocol.NEC, 0, 255), plan[255].code)
        assertEquals(code(Protocol.NEC, 0, 0, 36_000), plan[256].code)
        assertEquals(code(Protocol.NEC, 0x80, 0), plan[512].code)
        assertEquals(code(Protocol.NEC, 0x80, 255, 36_000), plan[plan.size - 1].code)
        assertNull(SearchPlan.build(ScanMode.NEC, emptyList(), listOf(0), emptyList()))
        for (mode in ScanMode.entries.filter { it.protocol != null }) {
            val protocol = mode.protocol!!
            val addresses = if (protocol.addressBits == 0) emptyList() else SearchPlan.parseAddresses(mode.defaultAddresses, protocol)!!
            val all = SearchPlan.build(mode, SearchPlan.FREQUENCIES, addresses, emptyList())!!
            assertTrue(all[0].code.isValid() && all[all.size - 1].code.isValid())
        }
        val symphony = SearchPlan.build(ScanMode.SYMPHONY, listOf(38_000), emptyList(), emptyList())!!
        assertEquals(4096, symphony.size)
        assertEquals(0xD80, symphony[0].code.command)
        assertEquals(4096, (0 until 4096).map { symphony[it].code.command }.toSet().size)
    }

    @Test fun losCandidatosIncluidosSeLeenEnterosYEmpiezanPorOrbegozo() {
        val text = File("src/main/assets/candidatos.txt").readText()
        val lines = text.lines().count { it.isNotBlank() && !it.startsWith("#") }
        val known = SearchPlan.parseCandidates(text)
        assertEquals(lines, known.size)
        assertEquals(code(Protocol.NEC, 0, 0x8C), known[0].code)
        assertTrue(known.take(8).all { it.label.startsWith("Orbegozo") })
        val plan = SearchPlan.build(ScanMode.KNOWN, SearchPlan.FREQUENCIES, emptyList(), known)!!
        assertEquals(known.size * 3, plan.size)
        assertEquals(36_000, plan[1].code.frequency)
        assertNotNull(plan[plan.size - 1])
    }

    @Test fun comparacionDeVersiones() {
        assertTrue(Releases.isNewer("v1.0.1", "1.0.0"))
        assertTrue(Releases.isNewer("1.10.0", "1.9.9"))
        assertFalse(Releases.isNewer("1.0.0", "1.0.0"))
        assertFalse(Releases.isNewer("1.0", "1.0.0"))
        assertFalse(Releases.isNewer("beta", "1.0.0"))
        assertFalse(Releases.isNewer("", "1.0.0"))
    }

    @Test fun soloSeAceptaUnaApkDelRepositorioConHuella() {
        val sha = "a".repeat(64)
        fun json(url: String, digest: String) =
            """{"tag_name":"v1.2.0","body":"## Novedades","assets":[{"name":"app.apk","size":10,
               "browser_download_url":"$url","digest":"$digest"}]}"""
        val ok = Releases.parse(json(Releases.DOWNLOAD_PREFIX + "v1.2.0/app.apk", "sha256:$sha"))!!
        assertEquals("1.2.0", ok.version)
        assertEquals(sha, ok.apkSha256)
        assertEquals("Novedades", ok.notes)
        assertNull(Releases.parse(json("https://example.com/app.apk", "sha256:$sha"))!!.apkUrl)
        assertNull(Releases.parse(json(Releases.DOWNLOAD_PREFIX + "v1.2.0/app.apk", ""))!!.apkUrl)
        assertNull(Releases.parse("""{"tag_name":"v2","draft":true}"""))
    }
}
