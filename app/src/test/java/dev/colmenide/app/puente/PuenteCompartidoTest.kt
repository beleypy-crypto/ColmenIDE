package dev.colmenide.app.puente

import dev.colmenide.app.AlmacenMemoria
import dev.colmenide.app.Preferencias
import dev.colmenide.app.termux.PeticionTermux
import dev.colmenide.app.termux.ResultadoTermux
import dev.colmenide.app.termux.Termux
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration

class PuenteCompartidoTest {
    private object TermuxFalso : Termux {
        override fun instalado() = true
        override fun tienePermiso() = true
        override suspend fun ejecutar(peticion: PeticionTermux, espera: Duration): ResultadoTermux = ResultadoTermux.Terminado(0, "", "")
    }

    /** Un cliente que se cae justo en la llamada [cuandoCae] (si la hay). */
    private class Falso(val nombre: String, private val cuandoCae: String? = null, private val conecta: Boolean = true) : ClientePuente {
        val estadoMutable = MutableStateFlow<EstadoConexion>(EstadoConexion.Desconectado)
        override val estado: StateFlow<EstadoConexion> = estadoMutable
        override val eventos: SharedFlow<Evento> = MutableSharedFlow()
        val llamadas = mutableListOf<String>()
        override suspend fun conectar(): Boolean { estadoMutable.value = if (conecta) EstadoConexion.Conectado else EstadoConexion.Desconectado; return conecta }
        override suspend fun llamar(metodo: String, params: JsonObject): JsonObject {
            llamadas += metodo
            if (metodo == cuandoCae) {
                estadoMutable.value = EstadoConexion.Desconectado
                throw ErrorPuente("DESCONECTADO", "Se perdió la conexión con el puente.")
            }
            return JsonObject(mapOf("version" to JsonPrimitive("0.1.0"), "quien" to JsonPrimitive(nombre)))
        }
        override fun cerrar() { estadoMutable.value = EstadoConexion.Desconectado }
    }

    private var fabricados = 0

    private fun canal(vararg clientes: Falso): Pair<PuenteCompartido, GestorPuente> {
        val cola = ArrayDeque(clientes.toList())
        val g = GestorPuente(
            TermuxFalso,
            PuenteEmpaquetado { ruta -> (if (ruta.endsWith("version")) "0.1.0\n" else "pyz").byteInputStream() },
            { fabricados++; cola.removeFirstOrNull() ?: clientes.last() },
            Preferencias(AlmacenMemoria()),
            {},
        )
        return PuenteCompartido(g) to g
    }

    @Test fun test_una_lectura_que_pilla_la_caida_se_repite_con_la_conexion_nueva() = runTest {
        val a = Falso("A", cuandoCae = "archivos.listar")
        val b = Falso("B")
        val (canal, gestor) = canal(a, b)
        gestor.asegurar()
        val r = canal.llamar("archivos.listar")
        assertEquals("B", (r["quien"] as JsonPrimitive).content)
        assertEquals(listOf("puente.info", "archivos.listar"), a.llamadas)
    }

    @Test fun test_lo_que_cambia_cosas_no_se_repite_solo() = runTest {
        val a = Falso("A", cuandoCae = "git.commit")
        val b = Falso("B")
        val (canal, gestor) = canal(a, b)
        gestor.asegurar()
        try {
            canal.llamar("git.commit")
            fail("debía fallar: no se sabe si el commit llegó a hacerse")
        } catch (e: ErrorPuente) {
            assertEquals("DESCONECTADO", e.codigo)
        }
        assertTrue(b.llamadas.none { it == "git.commit" })
    }

    @Test fun test_si_tras_reintentar_sigue_sin_conexion_falla_una_sola_vez() = runTest {
        val a = Falso("A", cuandoCae = "archivos.indice")
        val b = Falso("B", cuandoCae = "archivos.indice")
        val (canal, gestor) = canal(a, b)
        gestor.asegurar()
        try {
            canal.llamar("archivos.indice")
            fail("debía fallar")
        } catch (e: ErrorPuente) {
            assertEquals("DESCONECTADO", e.codigo)
        }
        assertEquals(1, b.llamadas.count { it == "archivos.indice" })
    }

    @Test fun test_si_el_puente_no_arranca_no_se_repite_todo_el_arranque_para_una_lectura() = runTest {
        // Una lectura se repite si la conexión cayó EN la llamada; no si el propio intento de conectar falló.
        val sinPuente = { Falso("X", conecta = false) }
        val (soloAsegurar, g1) = canal(sinPuente())
        runCatching { g1.asegurar() }
        val intentosDeUnArranque = fabricados
        fabricados = 0
        val (canal2, _) = canal(sinPuente())
        runCatching { canal2.llamar("archivos.listar") }
        assertEquals("un solo arranque, no dos seguidos", intentosDeUnArranque, fabricados)
        assertTrue(soloAsegurar != null)
    }
}
