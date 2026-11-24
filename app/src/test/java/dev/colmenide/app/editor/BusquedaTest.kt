package dev.colmenide.app.editor

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BusquedaTest {
    @Test fun test_validar_busqueda() {
        assertNotNull(validarBusqueda("(", regex = true))
        assertNotNull(validarBusqueda("[a-", regex = true))
        assertNull(validarBusqueda("(", regex = false))
        assertNull(validarBusqueda("", regex = true))
        assertNull(validarBusqueda("fun\\s+\\w+", regex = true))
    }
}
