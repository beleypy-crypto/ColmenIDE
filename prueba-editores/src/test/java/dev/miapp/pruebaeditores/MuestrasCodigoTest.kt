package dev.miapp.pruebaeditores

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MuestrasCodigoTest {
    @Test
    fun hayMuestraParaCadaLenguaje() {
        Lenguaje.entries.forEach { assertTrue(it.name, MuestrasCodigo.muestra(it).lines().size >= 15) }
    }

    @Test
    fun archivoGrandeTieneLasLineasPedidas() {
        Lenguaje.entries.forEach {
            assertEquals(it.name, 5000, MuestrasCodigo.generarArchivoGrande(it, 5000).lines().size)
        }
    }

    @Test
    fun muestraDePythonTieneTildesYEmoji() {
        val m = MuestrasCodigo.muestra(Lenguaje.PYTHON)
        assertTrue(m.contains("ñ") && m.contains("á") && m.contains("😀"))
    }
}
