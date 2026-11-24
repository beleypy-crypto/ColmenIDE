package dev.colmenide.app.puente

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PruebaPuenteTest {
    /** Puente falso: responde a cada método y emite la salida de los procesos en dos trozos. */
    private class ClienteFalso(
        private val salidaPython: String = "¡Hola desde ColmenIDE! ñ 😀\r\n",
        private val fallaEn: String? = null,
    ) : ClientePuente {
        private val _eventos = MutableSharedFlow<Evento>(extraBufferCapacity = 64)
        override val estado: StateFlow<EstadoConexion> = MutableStateFlow(EstadoConexion.Conectado)
        override val eventos: SharedFlow<Evento> = _eventos
        private var escrito = ""
        private var sesiones = 0

        override suspend fun conectar() = true
        override fun cerrar() {}

        override suspend fun llamar(metodo: String, params: JsonObject): JsonObject {
            if (metodo == fallaEn) throw ErrorPuente("INTERNO", "falló $metodo")
            return when (metodo) {
                "puente.info" -> buildJsonObject { put("version", "0.1.0"); put("python", "3.13.1") }
                "archivos.crear" -> JsonObject(emptyMap())
                "archivos.escribir" -> { escrito = params["contenido"]!!.jsonPrimitive.content; buildJsonObject { put("modificado", 1) } }
                "archivos.leer" -> buildJsonObject { put("contenido", escrito); put("codificacion", "utf-8"); put("modificado", 1) }
                "sesiones.abrir" -> {
                    val id = "s${++sesiones}"
                    val comando = params["comando"]!!.jsonPrimitive.content
                    val bytes = (if (comando.startsWith("python3")) salidaPython else "git version 2.43.0\r\n").toByteArray()
                    val corte = bytes.indexOf(0xC3.toByte()).takeIf { it > 0 }?.plus(1) ?: (bytes.size / 2)
                    listOf(bytes.copyOfRange(0, corte), bytes.copyOfRange(corte, bytes.size)).forEach { trozo ->
                        _eventos.emit(Evento("sesion.salida", buildJsonObject {
                            put("sesion_id", id); put("datos_b64", Base64.getEncoder().encodeToString(trozo))
                        }))
                    }
                    _eventos.emit(Evento("sesion.terminada", buildJsonObject { put("sesion_id", id); put("codigo_salida", 0) }))
                    buildJsonObject { put("sesion_id", id) }
                }
                "sesiones.cerrar" -> JsonObject(emptyMap())
                "paquetes.catalogo" -> JsonObject(mapOf("lenguajes" to JsonArray(listOf(
                    buildJsonObject { put("id", "python"); put("instalado", true); put("version", "3.13.1") },
                    buildJsonObject { put("id", "rust"); put("instalado", false); put("version", JsonPrimitive(null as String?)) },
                ))))
                else -> throw ErrorPuente("METODO_DESCONOCIDO", metodo)
            }
        }
    }

    @Test fun test_todo_bien_da_seis_pasos_ok() = runTest {
        val pasos = PruebaPuente(ClienteFalso()).ejecutar {}
        assertEquals(6, pasos.size)
        assertEquals(List(5) { ResultadoPaso.OK } + ResultadoPaso.INFO, pasos.map { it.resultado })
    }

    @Test fun test_fallo_en_un_paso_marca_los_siguientes_no_ejecutados() = runTest {
        val pasos = PruebaPuente(ClienteFalso(fallaEn = "archivos.escribir")).ejecutar {}
        assertEquals(
            listOf(ResultadoPaso.OK, ResultadoPaso.OK, ResultadoPaso.FALLO) + List(3) { ResultadoPaso.NO_EJECUTADO },
            pasos.map { it.resultado },
        )
        assertTrue(pasos[2].detalle.contains("falló archivos.escribir"))
    }

    @Test fun test_salida_de_python_se_decodifica_base64_utf8() = runTest {
        val pasos = PruebaPuente(ClienteFalso()).ejecutar {}
        assertTrue(pasos[3].detalle, pasos[3].detalle.contains("¡Hola desde ColmenIDE! ñ 😀"))
    }

    @Test fun test_python_con_otra_salida_falla() = runTest {
        val pasos = PruebaPuente(ClienteFalso(salidaPython = "Traceback…\r\n")).ejecutar {}
        assertEquals(ResultadoPaso.FALLO, pasos[3].resultado)
    }

    @Test fun test_avisa_de_cada_paso_al_terminarlo() = runTest {
        val avisados = mutableListOf<String>()
        PruebaPuente(ClienteFalso()).ejecutar { avisados += it.nombre }
        assertEquals(6, avisados.size)
    }
}
