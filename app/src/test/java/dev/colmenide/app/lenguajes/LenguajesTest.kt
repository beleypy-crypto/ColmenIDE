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
        assertEquals(listOf("Python", "JavaScript", "Java", "C++", "Rust"), lista.map { it.nombre })
        assertEquals(listOf(100, 80, 450, 350, 600), lista.map { it.aproximadoMb })
        val python = lista.first()
        // Cada lenguaje lleva sus complementos para el editor.
        assertEquals(listOf("Pyright", "Ruff", "Pyrefly"), python.complementos.map { it.nombre })
        assertTrue(python.complementos.none { it.instalado })
        assertTrue(python.complementos.all { it.descripcion.isNotBlank() && it.aproximadoMb > 0 })
        assertEquals(emptyList<Complemento>(), lista.single { it.id == "rust" }.complementos)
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

    @Test fun test_instalar_un_complemento() = runBlocking<Unit> {
        val sesion = lenguajes.instalarComplemento("ruff")
        assertTrue(sesion.isNotEmpty())
        var ruff: Complemento? = null
        repeat(100) {
            ruff = lenguajes.catalogo().first().complementos.single { it.id == "ruff" }
            if (ruff!!.instalado) return@repeat
            Thread.sleep(100)
        }
        assertTrue(ruff!!.instalado)
        assertEquals("1.0-ruff", ruff!!.version)
    }

    @Test fun test_diagnostico_de_python() = runBlocking<Unit> {
        val c = lenguajes.diagnostico()
        assertEquals(listOf("node", "uv", "pyright", "ruff", "pyrefly"), c.map { it.id })
        // En el puente de prueba no hay nada de esto instalado: cada uno dice qué instalar.
        assertTrue(c.single { it.id == "pyright" }.detalle.isNotBlank())
        assertFalse(c.single { it.id == "ruff" }.ok)
        assertTrue(c.single { it.id == "ruff" }.detalle.contains("pkg install ruff"))
    }

    @Test fun test_informe_para_copiar() {
        val informe = informeDeDiagnostico(
            listOf(Comprobacion("node", "Node", true, "v24.1.0"), Comprobacion("ruff", "Ruff", false, "No está instalado: pkg install ruff")),
            versionApp = "1.4.1",
            versionPuente = "0.1.6",
        )
        assertEquals(
            "ColmenIDE 1.4.1 · puente 0.1.6\n✓ Node: v24.1.0\n✗ Ruff: No está instalado: pkg install ruff",
            informe,
        )
    }
}
