package dev.colmenide.app.proyectos

import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.puente.CanalDeCliente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

class ProyectosTest {
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var cliente: ClientePuenteOkHttp
    private lateinit var archivos: ArchivosRemotos
    private lateinit var proyectos: Proyectos

    @Before fun arrancar() = runBlocking {
        puente = PuenteDePrueba.arrancar()
        cliente = ClientePuenteOkHttp(puente.puerto, puente.token)
        assertTrue(cliente.conectar())
        archivos = ArchivosRemotos(CanalDeCliente(cliente))
        proyectos = Proyectos(archivos)
    }

    @After fun detener() {
        cliente.cerrar()
        puente.detener()
    }

    @Test fun test_validar_nombres() {
        listOf("mi app", "día 1", "🐝", "a.b").forEach { assertNull(it, validarNombre(it)) }
        listOf("", "   ", ".", "..", "a/b", ".oculto", "x".repeat(81), "a\u0000b").forEach {
            assertNotNull("debía rechazar «$it»", validarNombre(it))
        }
    }

    @Test fun test_crear_desde_plantilla_y_listar() = runBlocking<Unit> {
        proyectos.crear("hola", Plantilla.REACT)
        assertTrue(archivos.leer("hola/src/App.jsx").texto!!.contains("ColmenIDE"))
        assertTrue(File(puente.raiz, "hola/package.json").isFile)
        assertEquals(listOf("hola"), proyectos.listar().map { it.nombre })
    }

    @Test fun test_crear_vacio_y_con_espacios() = runBlocking<Unit> {
        proyectos.crear("mi proyecto", Plantilla.VACIO)
        assertTrue(File(puente.raiz, "mi proyecto").isDirectory)
    }

    @Test fun test_crear_dos_veces_da_ya_existe() = runBlocking<Unit> {
        proyectos.crear("hola", Plantilla.PYTHON)
        try {
            proyectos.crear("hola", Plantilla.PYTHON)
            fail("debía dar YA_EXISTE")
        } catch (e: ErrorPuente) {
            assertEquals("YA_EXISTE", e.codigo)
            assertEquals("Ya hay un proyecto con ese nombre.", e.message)
        }
    }

    @Test fun test_nombre_invalido_no_llega_al_puente() = runBlocking<Unit> {
        try {
            proyectos.crear("../fuera", Plantilla.PYTHON)
            fail("debía rechazar el nombre")
        } catch (e: ErrorPuente) {
            assertEquals("NOMBRE_INVALIDO", e.codigo)
        }
    }

    @Test fun test_las_carpetas_ocultas_no_son_proyectos() = runBlocking<Unit> {
        File(puente.raiz, ".cache").mkdirs()
        File(puente.raiz, "suelto.txt").writeText("x")
        proyectos.crear("b", Plantilla.VACIO)
        proyectos.crear("A", Plantilla.VACIO)
        assertEquals(listOf("A", "b"), proyectos.listar().map { it.nombre })
    }

    @Test fun test_renombrar_y_borrar() = runBlocking<Unit> {
        proyectos.crear("uno", Plantilla.PYTHON)
        proyectos.renombrar("uno", "dos")
        assertEquals(listOf("dos"), proyectos.listar().map { it.nombre })
        proyectos.borrar("dos")
        assertFalse(File(puente.raiz, "dos").exists())
    }
}
