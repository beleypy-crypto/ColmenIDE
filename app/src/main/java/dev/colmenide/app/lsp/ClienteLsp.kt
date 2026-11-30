package dev.colmenide.app.lsp

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Un mensaje que llega del servidor sin que se lo pidieran. */
data class Notificacion(val metodo: String, val params: JsonElement?)

/** El servidor respondió con un error JSON-RPC. */
class ErrorLsp(val codigo: Int, mensaje: String) : Exception(mensaje)

/**
 * Cliente JSON-RPC de un servidor de lenguaje que corre en Termux, a través del puente
 * (`lsp.iniciar/enviar/detener` y el evento `lsp.mensaje`). Los envíos van de uno en uno y
 * esperando al puente: así llegan al servidor en el mismo orden en que se hicieron.
 */
class ClienteLsp(
    private val canal: CanalPuente,
    val servidor: String,
    private val proyecto: String,
    private val alcance: CoroutineScope,
    /** Identifica a la app ante el puente: si la conexión se cae, el puente conserva el servidor un rato para reanudarlo. */
    private val clienteId: String? = null,
    /** Contesta las peticiones del servidor (p. ej. `workspace/configuration`). */
    private val responder: suspend (metodo: String, params: JsonElement?) -> JsonElement = { _, _ -> JsonNull },
) {
    private val pendientes = ConcurrentHashMap<Int, CompletableDeferred<JsonElement>>()
    private val siguiente = AtomicInteger(1)
    private val envio = Mutex()
    private var escucha: Job? = null
    private val _notificaciones = MutableSharedFlow<Notificacion>(extraBufferCapacity = 512)
    val notificaciones: SharedFlow<Notificacion> = _notificaciones
    private val _terminado = MutableStateFlow(false)
    val terminado: StateFlow<Boolean> = _terminado

    @Volatile var lspId: String? = null
        private set

    /** Carpeta absoluta del proyecto en Termux (la da el puente). */
    @Volatile var ruta: String? = null
        private set

    /**
     * Arranca el servidor y hace `initialize` + `initialized`. [inicializar] recibe la carpeta
     * absoluta del proyecto y devuelve los parámetros de `initialize`. Lanza [ErrorPuente]
     * (`NO_INSTALADO`, …) o [ErrorLsp].
     */
    suspend fun iniciar(inicializar: suspend (ruta: String) -> JsonObject, tiempo: Duration = 60.seconds): JsonElement {
        val r = canal.llamar("lsp.iniciar", buildJsonObject {
            put("servidor", servidor)
            put("proyecto", proyecto)
            if (clienteId != null) put("cliente_id", clienteId)
        })
        val id = r["lsp_id"]!!.jsonPrimitive.content
        val carpeta = r["ruta"]!!.jsonPrimitive.content
        lspId = id
        ruta = carpeta
        // Se escucha antes de enviar nada: la respuesta a initialize no se puede perder.
        escucha = alcance.launch(start = CoroutineStart.UNDISPATCHED) {
            canal.eventos.collect { e ->
                if (e.params["lsp_id"]?.jsonPrimitive?.contentOrNull != id) return@collect
                when (e.nombre) {
                    "lsp.mensaje" -> e.params["mensaje"]?.let { recibir(it.jsonObject) }
                    "lsp.terminado" -> terminar()
                }
            }
        }
        val resultado = pedir("initialize", inicializar(carpeta), tiempo)
        avisar("initialized", JsonObject(emptyMap()))
        return resultado
    }

    /** Petición: espera la respuesta (o lanza [ErrorLsp]; `TimeoutException`-like si tarda). */
    suspend fun pedir(metodo: String, params: JsonElement, tiempo: Duration = 10.seconds): JsonElement {
        val id = siguiente.getAndIncrement()
        val respuesta = CompletableDeferred<JsonElement>()
        pendientes[id] = respuesta
        try {
            enviar(buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                put("method", metodo)
                put("params", params)
            })
            return withTimeoutOrNull(tiempo) { respuesta.await() }
                ?: run {
                    cancelar(id)
                    throw ErrorLsp(-32800, "$servidor no respondió a $metodo a tiempo.")
                }
        } catch (e: CancellationException) {
            // Quien preguntó ya no lo quiere (p. ej. se siguió escribiendo): que el servidor no trabaje en balde.
            cancelar(id)
            throw e
        } finally {
            pendientes.remove(id)
        }
    }

    /** Notificación: no hay respuesta. */
    suspend fun avisar(metodo: String, params: JsonElement) {
        enviar(buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", metodo)
            put("params", params)
        })
    }

    private fun cancelar(id: Int) {
        alcance.launch {
            runCatching { avisar("\$/cancelRequest", buildJsonObject { put("id", id) }) }
        }
    }

    private suspend fun enviar(mensaje: JsonObject) {
        val id = lspId ?: throw ErrorPuente("NO_EXISTE", "El servidor de lenguaje no ha arrancado.")
        if (_terminado.value) throw ErrorPuente("NO_EXISTE", "El servidor de lenguaje se cerró.")
        envio.withLock {
            canal.llamar("lsp.enviar", buildJsonObject {
                put("lsp_id", id)
                put("mensaje", mensaje)
            })
        }
    }

    private fun recibir(m: JsonObject) {
        val metodo = m["method"]?.jsonPrimitive?.contentOrNull
        val id = m["id"]
        when {
            metodo == null && id != null -> {
                val n = (id as? JsonPrimitive)?.intOrNull ?: return
                val espera = pendientes[n] ?: return
                val error = m["error"] as? JsonObject
                if (error != null) {
                    val codigo = error["code"]?.jsonPrimitive?.intOrNull ?: -32603
                    espera.completeExceptionally(ErrorLsp(codigo, error["message"]?.jsonPrimitive?.contentOrNull ?: "Error"))
                } else {
                    espera.complete(m["result"] ?: JsonNull)
                }
            }
            metodo != null && id != null -> alcance.launch {
                val resultado = runCatching { responder(metodo, m["params"]) }.getOrDefault(JsonNull)
                runCatching {
                    enviar(buildJsonObject {
                        put("jsonrpc", "2.0")
                        put("id", id)
                        put("result", resultado)
                    })
                }
            }
            metodo != null -> _notificaciones.tryEmit(Notificacion(metodo, m["params"]))
        }
    }

    private fun terminar() {
        _terminado.value = true
        pendientes.values.forEach { it.completeExceptionally(ErrorLsp(-32099, "$servidor se cerró.")) }
        pendientes.clear()
    }

    /** Para el servidor (si sigue vivo) y deja de escuchar. */
    suspend fun detener() {
        val id = lspId
        if (id != null && !_terminado.value) {
            runCatching { canal.llamar("lsp.detener", buildJsonObject { put("lsp_id", id) }) }
        }
        terminar()
        escucha?.cancel()
    }
}
