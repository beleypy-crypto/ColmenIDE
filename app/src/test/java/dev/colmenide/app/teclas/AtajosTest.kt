package dev.colmenide.app.teclas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AtajosTest {
    @Test fun test_atajos_del_editor() {
        val casos = mapOf(
            'z' to Atajo.DESHACER, 'Z' to Atajo.REHACER, 'y' to Atajo.REHACER, 's' to Atajo.GUARDAR,
            'S' to Atajo.GUARDAR, 'f' to Atajo.BUSCAR, 'a' to Atajo.SELECCIONAR_TODO, 'c' to Atajo.COPIAR,
            'x' to Atajo.CORTAR, 'v' to Atajo.PEGAR,
        )
        casos.forEach { (c, atajo) -> assertEquals("Ctrl+$c", atajo, atajoEditor(c)) }
        assertNull(atajoEditor('q'))
        assertNull(atajoEditor('1'))
    }

    @Test fun test_ctrl_se_consume_tras_una_tecla() {
        val m = Modificadores().pulsar(Tecla.Ctrl)
        assertTrue(m.ctrl)
        assertTrue(m.activo)
        assertEquals(Modificadores(), m.pulsar(Tecla.Texto("z")))
        assertEquals(Modificadores(), m.pulsar(Tecla.Izquierda))
        assertFalse(m.pulsar(Tecla.Ctrl).ctrl)
    }

    @Test fun test_ctrl_y_alt_a_la_vez() {
        val m = Modificadores().pulsar(Tecla.Ctrl).pulsar(Tecla.Alt)
        assertEquals(Modificadores(ctrl = true, alt = true), m)
        assertFalse(Modificadores().activo)
    }

    @Test fun test_la_barra_tiene_todas_las_teclas() {
        val textos = TECLAS_BARRA.mapNotNull { (it.tecla as? Tecla.Texto)?.texto }
        listOf("{", "}", "[", "]", "(", ")", "<", ">", ";", ":", "\"", "'", "=", "/", "\\", "|", "_", "-")
            .forEach { assertTrue("falta $it", it in textos) }
        val especiales = TECLAS_BARRA.map { it.tecla }.toSet()
        listOf(Tecla.Tab, Tecla.Esc, Tecla.Ctrl, Tecla.Alt, Tecla.Izquierda, Tecla.Derecha, Tecla.Arriba, Tecla.Abajo,
            Tecla.Inicio, Tecla.Fin, Tecla.Deshacer, Tecla.Rehacer).forEach { assertTrue("falta $it", it in especiales) }
    }
}
