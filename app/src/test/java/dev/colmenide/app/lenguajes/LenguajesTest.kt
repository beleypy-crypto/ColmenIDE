package dev.colmenide.app.lenguajes

import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.puente.CanalDeCliente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class LenguajesTest {
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var cliente: ClientePuenteOkHttp
    private lateinit var lenguajes: Lenguajes

    @Before fun arrancar() = runBlocking {
        puente = PuenteDePrueba.arrancar(conPkgFalso = 0.1)
        cliente = ClientePuenteOkHttp(puente.puerto, puente.token)
        assertTrue(cliente.conectar())
        lenguajes = Lenguajes(CanalDeCliente(cliente))
    }

    @After fun detener() {
        cliente.cerrar()
        puente.detener()
    }

    @Test fun test_catalogo_en_orden_y_con_aproximados() = runBlocking<Unit> {
        val lista = lenguajes.catalogo()
        assertEquals(listOf("Python", "Ayuda para Python", "JavaScript", "Java", "C++", "Rust"), lista.map { it.nombre })
        assertEquals(listOf(100, 120, 80, 450, 350, 600), lista.map { it.aproximadoMb })
        assertEquals(listOf("ruff", "nodejs-lts", "npm", "pyright"), lista.single { it.id == "ayuda-python" }.paquetes)
        assertTrue(lista.single { it.id == "ayuda-python" }.quitable)
        val python = lista.first()
        assertTrue(python.instalado)
        assertEquals("1.0-python", python.version)
        assertFalse(lista.single { it.id == "rust" }.instalado)
        assertEquals(listOf("openjdk-21", "maven", "gradle"), lista.single { it.id == "java" }.paquetes)
    }

    @Test fun test_python_no_se_quita() = runBlocking<Unit> {
        assertFalse(lenguajes.catalogo().first().quitable)
        try {
            lenguajes.quitar("python")
            fail("debía negarse")
        } catch (e: ErrorPuente) {
            assertEquals("REQUERIDO_POR_PUENTE", e.codigo)
        }
    }
}
