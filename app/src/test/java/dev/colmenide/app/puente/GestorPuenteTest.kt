package dev.colmenide.app.puente

import dev.colmenide.app.AlmacenMemoria
import dev.colmenide.app.Preferencias
import dev.colmenide.app.termux.GuionesTermux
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
import org.junit.Test
import kotlin.time.Duration

class GestorPuenteTest {
    private class TermuxFalso(private val respuestas: (String) -> ResultadoTermux) : Termux {
        val llamadas = mutableListOf<String>()
        override fun instalado() = true
        override fun tienePermiso() = true
        override suspend fun ejecutar(peticion: PeticionTermux, espera: Duration): ResultadoTermux {
            val nombre = when (peticion.argumentos) {
                GuionesTermux.arrancarPuente() -> "arrancar"
                GuionesTermux.detenerPuente() -> "detener"
                else -> if (peticion.entrada != null) "instalar" else "otro"
            }
            llamadas += nombre
            return respuestas(nombre)
        }
    }

    private class ClienteFalso(private val conecta: Boolean, private val version: String) : ClientePuente {
        override val estado: StateFlow<EstadoConexion> = MutableStateFlow(EstadoConexion.Desconectado)
        override val eventos: SharedFlow<Evento> = MutableSharedFlow()
        override suspend fun conectar() = conecta
        override suspend fun llamar(metodo: String, params: JsonObject) =
            JsonObject(mapOf("version" to JsonPrimitive(version)))
        override fun cerrar() {}
    }

    private val ok = ResultadoTermux.Terminado(0, "listo", "")
    private val empaquetado = PuenteEmpaquetado { ruta ->
        (if (ruta.endsWith("version")) "0.1.0\n" else "pyz").byteInputStream()
    }

    private fun gestor(termux: Termux, clientes: List<ClientePuente>, prefs: Preferencias = Preferencias(AlmacenMemoria())): GestorPuente {
        val cola = ArrayDeque(clientes)
        return GestorPuente(termux, empaquetado, { cola.removeFirstOrNull() ?: cola.lastOrNull() ?: clientes.last() }, prefs, {})
    }

    @Test fun test_ya_conectado_con_misma_version_no_toca_termux() = runTest {
        val termux = TermuxFalso { ok }
        val estado = gestor(termux, listOf(ClienteFalso(true, "0.1.0"))).asegurar()
        assertEquals(EstadoPuente.Listo("0.1.0"), estado)
        assertEquals(emptyList<String>(), termux.llamadas)
    }

    @Test fun test_sin_conexion_instala_arranca_y_conecta() = runTest {
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.TiempoAgotado else ok }
        val clientes = listOf(ClienteFalso(false, ""), ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))
        val estado = gestor(termux, clientes).asegurar()
        assertEquals(EstadoPuente.Listo("0.1.0"), estado)
        assertEquals(listOf("instalar", "detener", "arrancar"), termux.llamadas)
    }

    @Test fun test_version_distinta_reinstala_y_reinicia() = runTest {
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.TiempoAgotado else ok }
        val estado = gestor(termux, listOf(ClienteFalso(true, "0.0.9"), ClienteFalso(true, "0.1.0"))).asegurar()
        assertEquals(EstadoPuente.Listo("0.1.0"), estado)
        assertEquals(listOf("instalar", "detener", "arrancar"), termux.llamadas)
    }

    @Test fun test_puerto_ocupado_cuenta_como_en_marcha() = runTest {
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.Terminado(3, "", "puerto ocupado") else ok }
        val estado = gestor(termux, listOf(ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))).asegurar()
        assertEquals(EstadoPuente.Listo("0.1.0"), estado)
    }

    @Test fun test_fallo_al_arrancar_muestra_stderr() = runTest {
        val termux = TermuxFalso {
            if (it == "arrancar") ResultadoTermux.Terminado(4, "", "El archivo de token tiene permisos de grupo") else ok
        }
        val estado = gestor(termux, listOf(ClienteFalso(false, ""))).asegurar()
        assertTrue(estado.toString(), estado is EstadoPuente.Fallo && estado.mensaje.contains("token"))
    }

    @Test fun test_termux_no_responde_da_fallo_con_pista() = runTest {
        val termux = TermuxFalso { ResultadoTermux.TiempoAgotado }
        val estado = gestor(termux, listOf(ClienteFalso(false, ""))).asegurar()
        assertTrue(estado.toString(), estado is EstadoPuente.Fallo && estado.pista.contains("allow-external-apps"))
    }

    @Test fun test_token_se_genera_una_vez_y_se_reutiliza() = runTest {
        val prefs = Preferencias(AlmacenMemoria())
        val g = gestor(TermuxFalso { ok }, listOf(ClienteFalso(true, "0.1.0")), prefs)
        g.asegurar()
        val token = prefs.token
        g.asegurar()
        assertEquals(token, prefs.token)
        assertTrue(token!!.matches(Regex("[0-9a-f]{64}")))
    }
}
