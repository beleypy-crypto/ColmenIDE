package dev.colmenide.app.editor

import dev.colmenide.app.lsp.EdicionTexto
import org.junit.Assert.assertEquals
import org.junit.Test

/** Los cambios de un renombrado en un archivo cerrado se aplican sobre su texto. */
class AplicarEnTextoTest {
    @Test fun test_varias_ediciones_en_orden_inverso() {
        val t = "x = 1\nprint(x)\ny = x\n"
        val e = listOf(EdicionTexto(0, 0, 0, 1, "total"), EdicionTexto(1, 6, 1, 7, "total"), EdicionTexto(2, 4, 2, 5, "total"))
        assertEquals("total = 1\nprint(total)\ny = total\n", aplicarEnTexto(t, e))
    }

    @Test fun test_inserciones_y_borrados_y_fuera_de_rango() {
        assertEquals("import os\nx", aplicarEnTexto("x", listOf(EdicionTexto(0, 0, 0, 0, "import os\n"))))
        assertEquals("ac", aplicarEnTexto("abc", listOf(EdicionTexto(0, 1, 0, 2, ""))))
        assertEquals("ab!", aplicarEnTexto("ab", listOf(EdicionTexto(9, 9, 9, 9, "!"))))
    }

    @Test fun test_acentos_y_emoji_cuentan_como_utf16() {
        assertEquals("😀 nuevo", aplicarEnTexto("😀 viejo", listOf(EdicionTexto(0, 3, 0, 8, "nuevo"))))
    }

    @Test fun test_saltos_de_linea_windows_se_conservan() {
        assertEquals("b = 1\r\nc = 2\r\n", aplicarEnTexto("a = 1\r\nc = 2\r\n", listOf(EdicionTexto(0, 0, 0, 1, "b"))))
    }
}
