package dev.colmenide.app.editor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorCodigoTest {
    @Test fun test_salta_el_cierre_igual_a_la_derecha() {
        assertTrue(debeSaltarCierre(")", ')', haySeleccion = false))
        assertTrue(debeSaltarCierre("\"", '"', haySeleccion = false))
    }

    @Test fun test_no_salta_con_seleccion_ni_con_otro_caracter() {
        assertFalse(debeSaltarCierre(")", ')', haySeleccion = true))
        assertFalse(debeSaltarCierre(")", ']', haySeleccion = false))
        assertFalse(debeSaltarCierre(")", null, haySeleccion = false))
        assertFalse(debeSaltarCierre("a", 'a', haySeleccion = false))
        assertFalse(debeSaltarCierre("))", ')', haySeleccion = false))
    }
}
