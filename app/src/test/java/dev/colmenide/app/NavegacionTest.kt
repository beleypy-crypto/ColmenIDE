package dev.colmenide.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavegacionTest {
    @Test fun test_ir_y_volver() {
        val n = Navegacion()
        assertFalse(n.atras())
        n.ir(Pantalla.Espacio("hola"))
        n.ir(Pantalla.Espacio("hola"))
        n.ir(Pantalla.Puente)
        assertEquals(listOf(Pantalla.Inicio, Pantalla.Espacio("hola"), Pantalla.Puente), n.pila.value)
        assertTrue(n.atras())
        assertEquals(Pantalla.Espacio("hola"), n.pila.value.last())
    }
}
