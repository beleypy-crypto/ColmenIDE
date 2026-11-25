package dev.colmenide.app.puente

import dev.colmenide.app.PuenteDePrueba
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

class ClientePuenteTest {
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

    @Test fun test_info_devuelve_version() = runBlocking<Unit> {
        assertTrue(cliente.conectar())
        assertEquals(EstadoConexion.Conectado, cliente.estado.value)
        assertEquals(PuenteDePrueba.version, cliente.llamar("puente.info")["version"]!!.jsonPrimitive.content)
    }

    @Test fun test_token_incorrecto_no_conecta() = runBlocking<Unit> {
        val malo = ClientePuenteOkHttp(puente.puerto, "otro")
        assertFalse(malo.conectar())
        val estado = malo.estado.value
        assertTrue(estado.toString(), estado is EstadoConexion.Error && estado.mensaje.contains("token"))
    }

    @Test fun test_error_remoto_lleva_codigo() = runBlocking<Unit> {
        cliente.conectar()
        try {
            cliente.llamar("archivos.leer", buildJsonObject { put("ruta", "no-existe") })
            fail("debía lanzar ErrorPuente")
        } catch (e: ErrorPuente) {
            assertEquals("NO_EXISTE", e.codigo)
        }
    }

    @Test fun test_llamadas_en_paralelo_no_se_mezclan() = runBlocking<Unit> {
        cliente.conectar()
        val resultados = (1..20).map { i ->
            async {
                if (i % 2 == 0) cliente.llamar("puente.info")["version"]!!.jsonPrimitive.content
                else cliente.llamar("archivos.listar", buildJsonObject { put("ruta", "") })["entradas"]!!.jsonArray.size.toString()
            }
        }.awaitAll()
        resultados.forEachIndexed { indice, r -> assertEquals(if ((indice + 1) % 2 == 0) PuenteDePrueba.version else "0", r) }
    }

    @Test fun test_eventos_llegan_por_el_flujo() = runBlocking<Unit> {
        cliente.conectar()
        cliente.llamar("archivos.vigilar", buildJsonObject { put("ruta", ""); put("intervalo", JsonPrimitive(0.2)) })
        val evento = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5000) { cliente.eventos.first { it.nombre == "archivos.cambio" } }
        }
        File(puente.raiz, "nuevo.txt").writeText("hola")
        assertTrue(evento.await().params["rutas"]!!.jsonArray.any { it.jsonPrimitive.content == "nuevo.txt" })
    }

    @Test fun test_cierre_del_servidor_cambia_estado_a_desconectado() = runBlocking<Unit> {
        cliente.conectar()
        ProcessBuilder("kill", "-STOP", puente.pid.toString()).start().waitFor()
        val pendiente = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching { cliente.llamar("puente.info") }.exceptionOrNull()
        }
        ProcessBuilder("kill", "-KILL", puente.pid.toString()).start().waitFor()
        val error = withTimeout(5000) { pendiente.await() }
        assertTrue(error.toString(), error is ErrorPuente && error.codigo == "DESCONECTADO")
        withTimeout(5000) { cliente.estado.first { it == EstadoConexion.Desconectado } }
    }
}
