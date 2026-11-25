package dev.colmenide.app.editor

import dev.colmenide.app.lsp.Diagnostico
import dev.colmenide.app.lsp.Severidad
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.text.Content
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagnosticosTest {
    private fun d(l: Int, c: Int, lf: Int, cf: Int, s: Severidad = Severidad.ERROR) =
        Diagnostico(l, c, lf, cf, s, "mensaje $l", "Pyright")

    @Test fun test_severidades() {
        val texto = Content("a = 1\nb = 2\nc = 3\n")
        val r = regiones(texto, listOf(d(0, 0, 0, 1), d(1, 0, 1, 5, Severidad.AVISO), d(2, 4, 2, 5, Severidad.INFO)))
        assertEquals(listOf(DiagnosticRegion.SEVERITY_ERROR, DiagnosticRegion.SEVERITY_WARNING, DiagnosticRegion.SEVERITY_TYPO), r.map { it.severity })
        assertEquals(0, r[0].startIndex)
        assertEquals(1, r[0].endIndex)
        assertEquals(6, r[1].startIndex)
        assertEquals(11, r[1].endIndex)
        assertEquals("mensaje 0", r[0].detail!!.briefMessage.toString())
        assertEquals("Pyright", r[0].detail!!.detailedMessage.toString())
    }

    @Test fun test_diagnostico_fuera_de_rango() {
        val texto = Content("ab\ncd")
        val r = regiones(texto, listOf(d(9, 9, 12, 40), d(0, 50, 0, 60), d(1, 1, 1, 1), d(-3, -1, -2, -5)))
        r.forEach {
            assertTrue("${it.startIndex}..${it.endIndex}", it.startIndex in 0..texto.length && it.endIndex in 0..texto.length)
            assertTrue(it.startIndex < it.endIndex)
        }
        assertEquals(4, r.size)
        assertTrue(regiones(Content(""), listOf(d(0, 0, 0, 0))).isEmpty())
    }
}
