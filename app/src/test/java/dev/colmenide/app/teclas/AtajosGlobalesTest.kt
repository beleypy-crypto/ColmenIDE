package dev.colmenide.app.teclas

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AtajosGlobalesTest {
    private fun a(codigo: Int, ctrl: Boolean = false, mayus: Boolean = false, alt: Boolean = false, enTerminal: Boolean = false) =
        atajoGlobal(codigo, ctrl, mayus, alt, enTerminal)

    @Test fun test_atajos_en_el_editor() {
        assertEquals(AtajoGlobal.GUARDAR, a(KeyEvent.KEYCODE_S, ctrl = true))
        assertEquals(AtajoGlobal.ABRIR_RAPIDO, a(KeyEvent.KEYCODE_P, ctrl = true))
        assertEquals(AtajoGlobal.BUSCAR, a(KeyEvent.KEYCODE_F, ctrl = true))
        assertEquals(AtajoGlobal.BUSCAR_PROYECTO, a(KeyEvent.KEYCODE_F, ctrl = true, mayus = true))
        assertEquals(AtajoGlobal.SIMBOLOS, a(KeyEvent.KEYCODE_O, ctrl = true, mayus = true))
        assertEquals(AtajoGlobal.CERRAR_PESTANA, a(KeyEvent.KEYCODE_W, ctrl = true))
        assertEquals(AtajoGlobal.SIGUIENTE_PESTANA, a(KeyEvent.KEYCODE_TAB, ctrl = true))
        assertEquals(AtajoGlobal.ANTERIOR_PESTANA, a(KeyEvent.KEYCODE_TAB, ctrl = true, mayus = true))
        assertEquals(AtajoGlobal.DEFINICION, a(KeyEvent.KEYCODE_F12))
        assertEquals(AtajoGlobal.COMENTAR, a(KeyEvent.KEYCODE_SLASH, ctrl = true))
        assertEquals(AtajoGlobal.EJECUTAR, a(KeyEvent.KEYCODE_F5))
        assertEquals(AtajoGlobal.EJECUTAR, a(KeyEvent.KEYCODE_ENTER, ctrl = true))
        assertEquals(AtajoGlobal.TERMINAL, a(KeyEvent.KEYCODE_GRAVE, ctrl = true))
    }

    @Test fun test_lo_que_no_es_atajo() {
        assertNull(a(KeyEvent.KEYCODE_S)) // una «s» normal
        assertNull(a(KeyEvent.KEYCODE_Z, ctrl = true)) // deshacer: lo hace Sora
        assertNull(a(KeyEvent.KEYCODE_C, ctrl = true))
        assertNull(a(KeyEvent.KEYCODE_S, ctrl = true, alt = true))
        assertNull(a(KeyEvent.KEYCODE_ENTER))
    }

    @Test fun test_en_la_terminal_ctrl_letra_es_de_bash() {
        for (c in listOf(KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_TAB)) {
            assertNull("Ctrl+$c", a(c, ctrl = true, enTerminal = true))
        }
        assertEquals(AtajoGlobal.BUSCAR_PROYECTO, a(KeyEvent.KEYCODE_F, ctrl = true, mayus = true, enTerminal = true))
        assertEquals(AtajoGlobal.ANTERIOR_PESTANA, a(KeyEvent.KEYCODE_TAB, ctrl = true, mayus = true, enTerminal = true))
        assertEquals(AtajoGlobal.EJECUTAR, a(KeyEvent.KEYCODE_F5, enTerminal = true))
        assertEquals(AtajoGlobal.TERMINAL, a(KeyEvent.KEYCODE_GRAVE, ctrl = true, enTerminal = true))
    }

    @Test fun test_despacho_traga_el_soltar_y_las_repeticiones() {
        val d = DespachoAtajos()
        val vistos = mutableListOf<AtajoGlobal>()
        val receptor: (AtajoGlobal) -> Boolean = { vistos += it; true }
        assertEquals(true, d.pulsar(KeyEvent.KEYCODE_P, 0, AtajoGlobal.ABRIR_RAPIDO, receptor))
        assertEquals(true, d.pulsar(KeyEvent.KEYCODE_P, 1, AtajoGlobal.ABRIR_RAPIDO, receptor)) // repetición: tragada
        assertEquals(listOf(AtajoGlobal.ABRIR_RAPIDO), vistos)
        assertEquals(true, d.soltar(KeyEvent.KEYCODE_P))
        assertEquals(false, d.soltar(KeyEvent.KEYCODE_P))
    }

    @Test fun test_despacho_deja_pasar_lo_que_nadie_atiende() {
        val d = DespachoAtajos()
        val nadie: (AtajoGlobal) -> Boolean = { false }
        assertEquals(false, d.pulsar(KeyEvent.KEYCODE_TAB, 0, AtajoGlobal.SIGUIENTE_PESTANA, nadie))
        assertEquals(false, d.pulsar(KeyEvent.KEYCODE_TAB, 1, AtajoGlobal.SIGUIENTE_PESTANA, nadie)) // sus repeticiones tampoco
        assertEquals(false, d.soltar(KeyEvent.KEYCODE_TAB))
        assertEquals(false, d.pulsar(KeyEvent.KEYCODE_S, 0, null, { true }))
        assertEquals(false, d.pulsar(KeyEvent.KEYCODE_S, 0, AtajoGlobal.GUARDAR, null))
    }

    @Test fun test_comentar_en_teclado_espanol() {
        // En el teclado español «/» es Mayús+7: cuenta el carácter, no la tecla.
        assertEquals(AtajoGlobal.COMENTAR, atajoGlobal(KeyEvent.KEYCODE_7, ctrl = true, mayus = true, alt = false, enTerminal = false, caracter = '/'))
        assertEquals(AtajoGlobal.COMENTAR, atajoGlobal(KeyEvent.KEYCODE_NUMPAD_DIVIDE, ctrl = true, mayus = false, alt = false, enTerminal = false))
        assertNull(atajoGlobal(KeyEvent.KEYCODE_7, ctrl = true, mayus = true, alt = false, enTerminal = true, caracter = '/'))
    }

    @Test fun test_una_tecla_cuyo_soltar_se_perdio_no_queda_marcada() {
        val d = DespachoAtajos()
        d.pulsar(KeyEvent.KEYCODE_P, 0, AtajoGlobal.ABRIR_RAPIDO) { true } // el «soltar» lo recibe el diálogo
        // Luego se escribe una «p» normal y se mantiene: sus repeticiones y su soltar llegan al editor.
        assertEquals(false, d.pulsar(KeyEvent.KEYCODE_P, 0, null, null))
        assertEquals(false, d.pulsar(KeyEvent.KEYCODE_P, 1, null, null))
        assertEquals(false, d.soltar(KeyEvent.KEYCODE_P))
    }

    @Test fun test_atajos_de_codigo_inteligente() {
        assertEquals(AtajoGlobal.USOS, a(KeyEvent.KEYCODE_F12, mayus = true))
        assertEquals(AtajoGlobal.RENOMBRAR, a(KeyEvent.KEYCODE_F2))
        assertEquals(AtajoGlobal.SIMBOLOS_PROYECTO, a(KeyEvent.KEYCODE_T, ctrl = true))
        assertEquals(AtajoGlobal.DEFINICION, a(KeyEvent.KEYCODE_F12))
        assertNull(a(KeyEvent.KEYCODE_T, ctrl = true, enTerminal = true)) // Ctrl+T es de bash (transponer)
        // F2 y Mayús+F12 son de programas como mc o htop: en la terminal no se atienden.
        assertNull(a(KeyEvent.KEYCODE_F2, enTerminal = true))
        assertNull(a(KeyEvent.KEYCODE_F12, mayus = true, enTerminal = true))
    }
}
