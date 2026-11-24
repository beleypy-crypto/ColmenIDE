package dev.colmenide.app.terminal

import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.puente.CanalDeCliente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.time.Duration.Companion.seconds

class SesionesRemotasTest {
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var cliente: ClientePuenteOkHttp
    private lateinit var sesiones: SesionesRemotas

    private fun conectar(capacidad: Int = 512) = runBlocking {
        cliente = ClientePuenteOkHttp(puente.puerto, puente.token, capacidadEventos = capacidad)
        assertTrue(cliente.conectar())
        sesiones = SesionesRemotas(CanalDeCliente(cliente))
    }

    @Before fun arrancar() {
        puente = PuenteDePrueba.arrancar()
        File(puente.raiz, "p").mkdirs()
    }

    @After fun detener() {
        cliente.cerrar()
        puente.detener()
    }

    /** Abre un proceso y junta su salida hasta que termina. */
    private suspend fun ejecutar(comando: String, lento: Boolean = false): Pair<String, Int> {
        val salida = ByteArrayOutputStream()
        var codigo = -1
        var id: String? = null
        val pendientes = mutableListOf<EventoSesion>()
        kotlinx.coroutines.coroutineScope {
            val trabajo = launch(start = CoroutineStart.UNDISPATCHED) {
                var n = 0
                sesiones.eventos.takeWhile { e ->
                    val mio = id
                    if (mio == null) { pendientes += e; return@takeWhile true }
                    (pendientes + e).also { pendientes.clear() }.forEach { ev ->
                        if (ev.id != mio) return@forEach
                        when (ev) {
                            is EventoSesion.Salida -> salida.write(ev.datos)
                            is EventoSesion.Terminada -> codigo = ev.codigo
                            else -> Unit
                        }
                    }
                    if (lento && ++n % 50 == 0) delay(1)
                    codigo == -1
                }.collect {}
            }
            id = sesiones.abrir(TipoSesion.PROCESO, cwd = "p", comando = comando)
            withTimeout(30.seconds) { trabajo.join() }
        }
        return salida.toString(Charsets.UTF_8) to codigo
    }

    @Test fun test_abrir_proceso_y_recibir_salida_y_fin() = runBlocking<Unit> {
        conectar()
        val (salida, codigo) = ejecutar("printf 'hola ñ\\n'")
        assertTrue(salida, salida.contains("hola ñ"))
        assertEquals(0, codigo)
        assertEquals(7, ejecutar("exit 7").second)
    }

    @Test fun test_terminal_interactiva() = runBlocking<Unit> {
        conectar()
        val salida = ByteArrayOutputStream()
        val id = sesiones.abrir(TipoSesion.TERMINAL, cwd = "p", columnas = 100, filas = 30)
        val trabajo = launch(start = CoroutineStart.UNDISPATCHED) {
            sesiones.eventos.filter { it.id == id }.takeWhile { e ->
                if (e is EventoSesion.Salida) salida.write(e.datos)
                !salida.toString(Charsets.UTF_8).contains("42")
            }.collect {}
        }
        sesiones.redimensionar(id, 120, 40)
        sesiones.escribir(id, "echo $((6*7))\r".toByteArray())
        withTimeout(10.seconds) { trabajo.join() }
        sesiones.senal(id, "INT")
        sesiones.cerrar(id)
    }

    @Test fun test_adjuntar_devuelve_el_historial() = runBlocking<Unit> {
        conectar()
        val (_, codigo) = ejecutar("echo historial-$((1+1))")
        assertEquals(0, codigo)
        val id = sesiones.listar().single().id
        val adjunto = sesiones.adjuntar(id)
        assertTrue(adjunto.historial.toString(Charsets.UTF_8).contains("historial-2"))
        assertFalse(adjunto.viva)
        assertEquals(0, adjunto.codigoSalida)
    }

    @Test fun test_listar_y_cerrar() = runBlocking<Unit> {
        conectar()
        val id = sesiones.abrir(TipoSesion.TERMINAL, cwd = "p")
        val info = sesiones.listar().single { it.id == id }
        assertEquals(TipoSesion.TERMINAL, info.tipo)
        assertEquals("p", info.cwd)
        assertTrue(info.viva)
        sesiones.cerrar(id)
        assertTrue(sesiones.listar().none { it.id == id })
    }

    @Test fun test_url_local_se_publica() = runBlocking<Unit> {
        conectar()
        val url = launch(start = CoroutineStart.UNDISPATCHED) {
            val e = withTimeout(10.seconds) { sesiones.eventos.first { it is EventoSesion.Url } } as EventoSesion.Url
            assertEquals("http://127.0.0.1:5173/", e.url)
        }
        sesiones.abrir(TipoSesion.PROCESO, cwd = "p", comando = "echo 'Listo en http://127.0.0.1:5173/'; sleep 1")
        url.join()
    }

    @Test fun test_rafaga_de_salida_llega_entera_y_en_orden() = runBlocking<Unit> {
        conectar()
        val (salida, codigo) = ejecutar("seq 1 20000", lento = true)
        assertEquals(0, codigo)
        val lineas = salida.split("\r\n", "\n").filter { it.isNotEmpty() }
        assertEquals((1..20000).map { it.toString() }, lineas)
    }

    @Test fun test_desborde_avisa_desincronizada() = runBlocking<Unit> {
        conectar(capacidad = 4)
        var desincronizada = false
        var id: String? = null
        val trabajo = launch(start = CoroutineStart.UNDISPATCHED) {
            sesiones.eventos.takeWhile { e ->
                if (e is EventoSesion.Desincronizada && e.id == id) desincronizada = true
                delay(20) // recolector muy lento
                !(desincronizada || (e is EventoSesion.Terminada && e.id == id))
            }.collect {}
        }
        id = sesiones.abrir(TipoSesion.PROCESO, cwd = "p", comando = "for i in $(seq 1 300); do echo linea-\$i; sleep 0.002; done")
        withTimeout(30.seconds) { trabajo.join() }
        assertTrue("debía avisar de la desincronización", desincronizada)
        // Tras resincronizar, el historial tiene todo.
        delay(1500)
        assertTrue(sesiones.adjuntar(id).historial.toString(Charsets.UTF_8).contains("linea-300"))
    }
}
