package dev.colmenide.app.terminal

import dev.colmenide.app.teclas.Modificadores
import dev.colmenide.app.teclas.Tecla
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TeclasTerminalTest {
    private val nada = Modificadores()
    private val ctrl = Modificadores(ctrl = true)
    private val alt = Modificadores(alt = true)

    private fun b(vararg x: Int) = ByteArray(x.size) { x[it].toByte() }
    private fun s(t: String) = t.toByteArray(Charsets.UTF_8)

    @Test fun test_ctrl_letra_da_caracter_de_control() {
        assertArrayEquals(b(3), TeclasTerminal.texto("c", ctrl))
        assertArrayEquals(b(3), TeclasTerminal.texto("C", ctrl))
        assertArrayEquals(b(4), TeclasTerminal.texto("d", ctrl))
        assertArrayEquals(b(27), TeclasTerminal.texto("[", ctrl))
        assertArrayEquals(b(0), TeclasTerminal.texto(" ", ctrl))
        assertArrayEquals(b(31), TeclasTerminal.texto("_", ctrl))
    }

    @Test fun test_alt_antepone_escape() {
        assertArrayEquals(s("\u001bx"), TeclasTerminal.texto("x", alt))
        assertArrayEquals(b(27, 3), TeclasTerminal.texto("c", Modificadores(ctrl = true, alt = true)))
    }

    @Test fun test_texto_normal_en_utf8() {
        assertArrayEquals(s("é😀"), TeclasTerminal.texto("é😀", nada))
        assertArrayEquals(s("\r"), TeclasTerminal.texto("\n", nada))
        assertArrayEquals(s("ab"), TeclasTerminal.texto("ab", ctrl))
    }

    @Test fun test_teclas_especiales() {
        assertArrayEquals(s("\u001b[A"), TeclasTerminal.tecla(Tecla.Arriba, nada, cursorAplicacion = false))
        assertArrayEquals(s("\u001bOA"), TeclasTerminal.tecla(Tecla.Arriba, nada, cursorAplicacion = true))
        assertArrayEquals(s("\u001b[D"), TeclasTerminal.tecla(Tecla.Izquierda, nada, cursorAplicacion = false))
        assertArrayEquals(s("\t"), TeclasTerminal.tecla(Tecla.Tab, nada, cursorAplicacion = false))
        assertArrayEquals(s("\u001b"), TeclasTerminal.tecla(Tecla.Esc, nada, cursorAplicacion = false))
        assertArrayEquals(s("{"), TeclasTerminal.tecla(Tecla.Texto("{"), nada, cursorAplicacion = false))
        assertArrayEquals(b(3), TeclasTerminal.tecla(Tecla.Texto("c"), ctrl, cursorAplicacion = false))
        assertNull(TeclasTerminal.tecla(Tecla.Deshacer, nada, cursorAplicacion = false))
        assertNull(TeclasTerminal.tecla(Tecla.Ctrl, nada, cursorAplicacion = false))
    }

    @Test fun test_tecla_muerta_se_combina_con_la_siguiente() {
        val acento = 0x00B4 or android.view.KeyCharacterMap.COMBINING_ACCENT
        val combinar = { a: Int, c: Int -> if (a == 0x00B4 && c == 'e'.code) 'é'.code else 0 }
        assertEquals(null to 0x00B4, TeclasTerminal.combinar(acento, 0, combinar))
        assertEquals("é" to 0, TeclasTerminal.combinar('e'.code, 0x00B4, combinar))
        assertEquals("´x" to 0, TeclasTerminal.combinar('x'.code, 0x00B4, combinar))
        assertEquals("a" to 0, TeclasTerminal.combinar('a'.code, 0, combinar))
    }
}
