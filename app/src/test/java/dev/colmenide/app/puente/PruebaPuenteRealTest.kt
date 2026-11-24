package dev.colmenide.app.puente

import dev.colmenide.app.PuenteDePrueba
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PruebaPuenteRealTest {
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var cliente: ClientePuenteOkHttp

    @Before fun arrancar() {
        puente = PuenteDePrueba.arrancar()
        cliente = ClientePuenteOkHttp(puente.puerto, puente.token)
    }

    @After fun detener() {
        cliente.cerrar()
        puente.detener()
    }

    @Test fun test_prueba_completa_contra_el_puente_real() = runBlocking<Unit> {
        assertTrue(cliente.conectar())
        val pasos = PruebaPuente(cliente).ejecutar {}
        pasos.take(5).forEach { assertEquals("${it.nombre}: ${it.detalle}", ResultadoPaso.OK, it.resultado) }
        assertEquals(ResultadoPaso.INFO, pasos[5].resultado)
        // La segunda vez el proyecto ya existe (YA_EXISTE también vale).
        assertEquals(ResultadoPaso.OK, PruebaPuente(cliente).ejecutar {}[1].resultado)
    }
}
