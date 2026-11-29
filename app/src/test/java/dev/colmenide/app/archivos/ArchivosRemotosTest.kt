package dev.colmenide.app.archivos

import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.puente.CanalDeCliente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

class ArchivosRemotosTest {
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var cliente: ClientePuenteOkHttp
    private lateinit var archivos: ArchivosRemotos

    @Before fun arrancar() = runBlocking {
        puente = PuenteDePrueba.arrancar()
        cliente = ClientePuenteOkHttp(puente.puerto, puente.token)
        assertTrue(cliente.conectar())
        archivos = ArchivosRemotos(CanalDeCliente(cliente))
    }

    @After fun detener() {
        cliente.cerrar()
        puente.detener()
    }

    @Test fun test_crear_escribir_leer_listar() = runBlocking<Unit> {
        archivos.crear("p", carpeta = true)
        val modificado = archivos.escribir("p/á.txt", "hola 😀\n")
        val leido = archivos.leer("p/á.txt")
        assertEquals("hola 😀\n", leido.texto)
        assertEquals(modificado, leido.modificado)
        val entradas = archivos.listar("p")
        assertEquals(listOf("á.txt"), entradas.map { it.nombre })
        assertEquals(TipoEntrada.ARCHIVO, entradas[0].tipo)
        assertEquals(TipoEntrada.CARPETA, archivos.listar("").single { it.nombre == "p" }.tipo)
    }

    @Test fun test_escribir_con_esperado_distinto_da_conflicto() = runBlocking<Unit> {
        archivos.crear("p", carpeta = true)
        val modificado = archivos.escribir("p/a.txt", "uno")
        try {
            archivos.escribir("p/a.txt", "dos", modificadoEsperado = modificado - 1)
            fail("debía dar CONFLICTO")
        } catch (e: ErrorPuente) {
            assertEquals("CONFLICTO", e.codigo)
        }
        assertEquals("uno", archivos.leer("p/a.txt").texto)
    }

    @Test fun test_binario_se_lee_sin_texto() = runBlocking<Unit> {
        File(puente.raiz, "p").mkdirs()
        File(puente.raiz, "p/datos.bin").writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        assertNull(archivos.leer("p/datos.bin").texto)
    }

    @Test fun test_renombrar_y_borrar() = runBlocking<Unit> {
        archivos.crear("p", carpeta = true)
        archivos.crear("p/sub", carpeta = true)
        archivos.escribir("p/sub/a.txt", "x")
        archivos.renombrar("p/sub", "p/otra")
        assertEquals("x", archivos.leer("p/otra/a.txt").texto)
        archivos.borrar("p/otra")
        assertEquals(emptyList<Entrada>(), archivos.listar("p"))
    }

    @Test fun test_vigilar_avisa_de_cambios() = runBlocking<Unit> {
        archivos.crear("p", carpeta = true)
        val id = archivos.vigilar("p", 0.2)
        File(puente.raiz, "p/b.txt").writeText("nuevo")
        val evento = withTimeout(5_000) {
            cliente.eventos.first { it.nombre == "archivos.cambio" && it.params["vigilancia_id"]?.jsonPrimitive?.content == id }
        }
        assertTrue(evento.params["rutas"]!!.jsonArray.map { it.jsonPrimitive.content }.contains("p/b.txt"))
        archivos.dejarDeVigilar(id)
    }

    @Test fun test_buscar_indice_y_reemplazar() = runBlocking<Unit> {
        File(puente.raiz, "p/src").mkdirs()
        File(puente.raiz, "p/main.py").writeText("😀 hola\nadiós\n")
        File(puente.raiz, "p/src/util.py").writeText("Hola holas\n")
        val b = archivos.buscar("p", "hola", OpcionesBusqueda(palabra = true))
        assertEquals(
            listOf(Resultado("p/main.py", 0, 3, 4, "😀 hola"), Resultado("p/src/util.py", 0, 0, 4, "Hola holas")),
            b.resultados,
        )
        assertEquals(false, b.truncado)
        assertEquals(Indice(listOf("p/main.py", "p/src/util.py"), false), archivos.indice("p"))
        assertEquals(Indice(listOf("p/main.py"), true), archivos.indice("p", limite = 1))
        assertEquals(1, archivos.reemplazar("p", "hola", "chao", OpcionesBusqueda(mayusculas = true, palabra = true)))
        assertEquals("😀 chao\nadiós\n", File(puente.raiz, "p/main.py").readText())
        try {
            archivos.buscar("p", "(", OpcionesBusqueda(regex = true))
            fail("debía fallar")
        } catch (e: ErrorPuente) {
            assertEquals("PARAMS_INVALIDOS", e.codigo)
        }
    }

    @Test fun test_unir_rutas() {
        assertEquals("p/src/a.py", archivos.unir("p", "src", "a.py"))
        assertEquals("a.py", archivos.unir("", "a.py"))
        assertEquals("p", archivos.unir("p", ""))
    }
}
