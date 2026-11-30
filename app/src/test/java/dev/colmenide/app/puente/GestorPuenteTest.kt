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
        val peticiones = mutableListOf<PeticionTermux>()
        override fun instalado() = true
        override fun tienePermiso() = true
        override suspend fun ejecutar(peticion: PeticionTermux, espera: Duration): ResultadoTermux {
            val nombre = when (peticion.argumentos) {
                GuionesTermux.arrancarPuente() -> "arrancar"
                GuionesTermux.detenerPuente() -> "detener"
                GuionesTermux.leerRegistroPuente(5) -> "registro"
                else -> if (peticion.entrada != null) "instalar" else "otro"
            }
            llamadas += nombre
            peticiones += peticion
            return respuestas(nombre)
        }
    }

    private class ClienteFalso(
        private val conecta: Boolean,
        private val version: String,
        private val errorAlConectar: String? = null,
    ) : ClientePuente {
        val estadoMutable = MutableStateFlow<EstadoConexion>(EstadoConexion.Desconectado)
        override val estado: StateFlow<EstadoConexion> = estadoMutable
        override val eventos: SharedFlow<Evento> = MutableSharedFlow()
        var cerrado = false
        override suspend fun conectar(): Boolean {
            estadoMutable.value = when {
                conecta -> EstadoConexion.Conectado
                errorAlConectar != null -> EstadoConexion.Error(errorAlConectar)
                else -> EstadoConexion.Desconectado
            }
            return conecta
        }
        override suspend fun llamar(metodo: String, params: JsonObject) =
            JsonObject(mapOf("version" to JsonPrimitive(version)))
        override fun cerrar() { cerrado = true; estadoMutable.value = EstadoConexion.Desconectado }
    }

    private val ok = ResultadoTermux.Terminado(0, "listo", "")
    private val empaquetado = PuenteEmpaquetado { ruta ->
        (if (ruta.endsWith("version")) "0.1.0\n" else "pyz").byteInputStream()
    }

    private var fabricados = 0
    private val registro = mutableListOf<String>()

    private fun gestor(termux: Termux, clientes: List<ClientePuente>, prefs: Preferencias = Preferencias(AlmacenMemoria())): GestorPuente {
        val cola = ArrayDeque(clientes)
        return GestorPuente(termux, empaquetado, { fabricados++; cola.removeFirstOrNull() ?: clientes.last() }, prefs, { registro += it })
    }

    @Test fun test_cliente_actual_se_publica_al_quedar_listo() = runTest {
        val cliente = ClienteFalso(true, "0.1.0")
        val g = gestor(TermuxFalso { ok }, listOf(cliente))
        assertEquals(null, g.clienteActual.value)
        g.asegurar()
        assertTrue(g.clienteActual.value === cliente)
    }

    @Test fun test_ya_conectado_con_misma_version_no_toca_termux() = runTest {
        val termux = TermuxFalso { ok }
        val estado = gestor(termux, listOf(ClienteFalso(true, "0.1.0"))).asegurar()
        assertEquals(EstadoPuente.Listo("0.1.0"), estado)
        assertEquals(emptyList<String>(), termux.llamadas)
    }

    @Test fun test_sin_conexion_arranca_sin_reinstalar() = runTest {
        // Si el puente instalado arranca (o ya estaba en marcha), no se reinstala ni se detiene:
        // detenerlo cerraría las terminales que siguen abiertas.
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.TiempoAgotado else ok }
        val clientes = listOf(ClienteFalso(false, ""), ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))
        val estado = gestor(termux, clientes).asegurar()
        assertEquals(EstadoPuente.Listo("0.1.0"), estado)
        assertEquals(listOf("arrancar"), termux.llamadas)
    }

    @Test fun test_puente_ocupado_que_vuelve_a_responder_no_se_detiene() = runTest {
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.Terminado(3, "", "puerto ocupado") else ok }
        val clientes = listOf(ClienteFalso(false, ""), ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))
        assertEquals(EstadoPuente.Listo("0.1.0"), gestor(termux, clientes).asegurar())
        assertTrue(termux.llamadas.toString(), "detener" !in termux.llamadas)
    }

    @Test fun test_arranque_con_resultado_raro_no_mata_un_puente_que_responde_despues() = runTest {
        // Antes, cualquier resultado que no fuera «en marcha» llevaba a reinstalar, y reinstalar detiene el
        // puente (y cierra terminales y servidores de lenguaje). Un puente dormido por el teléfono despierta
        // al recibir el aviso: se le da tiempo antes de tocarlo.
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.FalloTermux(1, "no se pudo contactar") else ok }
        val clientes = listOf(ClienteFalso(false, ""), ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))
        assertEquals(EstadoPuente.Listo("0.1.0"), gestor(termux, clientes).asegurar())
        assertTrue(termux.llamadas.toString(), "instalar" !in termux.llamadas && "detener" !in termux.llamadas)
        assertTrue(registro.toString(), registro.any { it.contains("Resultado de arrancar") })
    }

    @Test fun test_si_tras_el_aviso_sigue_sin_responder_se_reinstala() = runTest {
        var arranques = 0
        val termux = TermuxFalso {
            if (it == "arrancar") { if (arranques++ == 0) ResultadoTermux.FalloTermux(1, "x") else ResultadoTermux.TiempoAgotado } else ok
        }
        val clientes = List(12) { ClienteFalso(false, "") } + ClienteFalso(true, "0.1.0")
        assertEquals(EstadoPuente.Listo("0.1.0"), gestor(termux, clientes).asegurar())
        assertTrue(termux.llamadas.toString(), "instalar" in termux.llamadas)
    }

    @Test fun test_por_defecto_el_puente_arranca_en_segundo_plano() = runTest {
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.TiempoAgotado else ok }
        gestor(termux, listOf(ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))).asegurar()
        val p = termux.peticiones.first { it.etiqueta == "ColmenIDE: puente" }
        assertTrue(p.segundoPlano)
        assertEquals(null, p.accionSesion)
    }

    @Test fun test_como_sesion_de_termux_si_se_pide_en_los_ajustes() = runTest {
        val prefs = Preferencias(AlmacenMemoria()).also { it.puenteEnSesion = true }
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.TiempoAgotado else ok }
        gestor(termux, listOf(ClienteFalso(false, ""), ClienteFalso(true, "0.1.0")), prefs).asegurar()
        val p = termux.peticiones.first { it.etiqueta == "ColmenIDE: puente" }
        assertEquals(false, p.segundoPlano)
        assertEquals("3", p.accionSesion)
    }

    @Test fun test_sin_instalar_instala_y_arranca() = runTest {
        var arranques = 0
        val termux = TermuxFalso {
            if (it == "arrancar") {
                // La primera vez no hay puente instalado (Python no encuentra el archivo).
                if (arranques++ == 0) ResultadoTermux.Terminado(2, "", "can't open file") else ResultadoTermux.TiempoAgotado
            } else {
                ok
            }
        }
        val clientes = listOf(ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))
        assertEquals(EstadoPuente.Listo("0.1.0"), gestor(termux, clientes).asegurar())
        assertEquals(listOf("arrancar", "instalar", "detener", "arrancar"), termux.llamadas)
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
        assertTrue((estado as EstadoPuente.Fallo).termuxNoResponde)
    }

    @Test fun test_cliente_conectado_se_reutiliza() = runTest {
        val g = gestor(TermuxFalso { ok }, listOf(ClienteFalso(true, "0.1.0")))
        g.asegurar()
        g.asegurar()
        assertEquals(1, fabricados)
    }

    @Test fun test_cliente_anterior_se_cierra_al_cambiar() = runTest {
        val primero = ClienteFalso(true, "0.1.0")
        val g = gestor(TermuxFalso { ok }, listOf(primero, ClienteFalso(true, "0.1.0")))
        g.asegurar()
        primero.estadoMutable.value = EstadoConexion.Desconectado
        g.asegurar()
        assertTrue(primero.cerrado)
    }

    @Test fun test_salida_inesperada_al_arrancar_intenta_conectar() = runTest {
        // Un resultado viejo o una salida rara al arrancar no basta para dar por fallado el puente.
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.Terminado(0, "", "") else ok }
        val estado = gestor(termux, listOf(ClienteFalso(false, ""), ClienteFalso(true, "0.1.0"))).asegurar()
        assertEquals(EstadoPuente.Listo("0.1.0"), estado)
    }

    @Test fun test_fallo_al_arrancar_explica_codigo_y_trae_registro() = runTest {
        val termux = TermuxFalso {
            when (it) {
                "arrancar" -> ResultadoTermux.Terminado(127, "", "")
                "registro" -> ResultadoTermux.Terminado(0, "bash: python3: orden no encontrada\n", "")
                else -> ok
            }
        }
        val estado = gestor(termux, listOf(ClienteFalso(false, ""))).asegurar()
        assertTrue(estado.toString(), estado is EstadoPuente.Fallo)
        val fallo = estado as EstadoPuente.Fallo
        assertTrue(fallo.mensaje, fallo.mensaje.contains("Python"))
        assertTrue(fallo.mensaje, fallo.mensaje.contains("orden no encontrada"))
    }

    @Test fun test_version_anterior_sigue_en_marcha_reintenta() = runTest {
        val termux = TermuxFalso { if (it == "arrancar") ResultadoTermux.TiempoAgotado else ok }
        val clientes = listOf(ClienteFalso(false, ""), ClienteFalso(true, "0.0.9"), ClienteFalso(true, "0.1.0"))
        assertEquals(EstadoPuente.Listo("0.1.0"), gestor(termux, clientes).asegurar())
    }

    @Test fun test_error_de_conexion_queda_en_el_registro() = runTest {
        val termux = TermuxFalso { ResultadoTermux.TiempoAgotado }
        gestor(termux, listOf(ClienteFalso(false, "", errorAlConectar = "El puente rechazó el token."))).asegurar()
        assertTrue(registro.joinToString("\n"), registro.any { it.contains("El puente rechazó el token.") })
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
