package dev.colmenide.app.puente

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

sealed interface EstadoConexion {
    data object Desconectado : EstadoConexion
    data object Conectando : EstadoConexion
    data object Conectado : EstadoConexion
    data class Error(val mensaje: String) : EstadoConexion
}

interface ClientePuente {
    val estado: StateFlow<EstadoConexion>
    val eventos: SharedFlow<Evento>
    suspend fun conectar(): Boolean
    suspend fun llamar(metodo: String, params: JsonObject = JsonObject(emptyMap())): JsonObject
    fun cerrar()
}

/** Cliente del puente sobre WebSocket (OkHttp), en `ws://127.0.0.1:<puerto>` con token Bearer. */
class ClientePuenteOkHttp(
    private val puerto: Int,
    private val token: String,
    private val http: OkHttpClient = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build(),
    private val esperaRespuesta: Long = 30_000,
    capacidadEventos: Int = 512,
) : ClientePuente {
    private val _estado = MutableStateFlow<EstadoConexion>(EstadoConexion.Desconectado)
    override val estado: StateFlow<EstadoConexion> = _estado.asStateFlow()

    private val _eventos = MutableSharedFlow<Evento>(extraBufferCapacity = capacidadEventos)
    override val eventos: SharedFlow<Evento> = _eventos.asSharedFlow()

    // Si un recolector va tan lento que el búfer se llena, el evento se pierde, pero se apunta
    // de qué sesión o vigilancia era y se avisa en cuanto haya sitio (sesion.desincronizada o
    // archivos.cambio con truncado): el consumidor se resincroniza con el puente. Así el hilo de
    // lectura nunca se bloquea (una llamada hecha desde un recolector se quedaría sin respuesta).
    private val candadoAvisos = Any()
    private val perdidasSesion = linkedSetOf<String>()
    private val perdidasVigilancia = linkedSetOf<String>()
    private val avisosProgramados = java.util.concurrent.atomic.AtomicBoolean(false)
    private val reintentos by lazy { Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "avisos-puente").apply { isDaemon = true } } }

    private val ids = AtomicLong()
    private val pendientes = ConcurrentHashMap<Long, CompletableDeferred<JsonObject>>()

    @Volatile private var socket: WebSocket? = null

    override suspend fun conectar(): Boolean {
        if (_estado.value == EstadoConexion.Conectado && socket != null) return true
        _estado.value = EstadoConexion.Conectando
        val abierto = CompletableDeferred<Boolean>()
        val peticion = Request.Builder()
            .url("ws://127.0.0.1:$puerto")
            .header("Authorization", "Bearer $token")
            .build()
        val nuevo = http.newWebSocket(peticion, Oyente(abierto))
        val ok = try {
            withTimeout(10_000) { abierto.await() }
        } catch (e: TimeoutCancellationException) {
            nuevo.cancel()
            _estado.value = EstadoConexion.Error("El puente no respondió al conectar.")
            false
        }
        return ok
    }

    override suspend fun llamar(metodo: String, params: JsonObject): JsonObject {
        val ws = socket
        if (ws == null || _estado.value != EstadoConexion.Conectado) {
            throw ErrorPuente("DESCONECTADO", "No hay conexión con el puente.")
        }
        val id = ids.incrementAndGet()
        val respuesta = CompletableDeferred<JsonObject>()
        pendientes[id] = respuesta
        try {
            if (!ws.send(Protocolo.peticion(id, metodo, params))) {
                throw ErrorPuente("DESCONECTADO", "No hay conexión con el puente.")
            }
            return withTimeout(esperaRespuesta) { respuesta.await() }
        } catch (e: TimeoutCancellationException) {
            throw ErrorPuente("TIEMPO_AGOTADO", "El puente no respondió a tiempo.")
        } finally {
            pendientes.remove(id)
        }
    }

    override fun cerrar() {
        socket?.close(1000, null)
        socket = null
        perderConexion()
    }

    private fun entregar(evento: Evento) = synchronized(candadoAvisos) {
        avisarPerdidas()
        if (!_eventos.tryEmit(evento)) {
            val id = { clave: String -> evento.params[clave]?.jsonPrimitive?.contentOrNull }
            when {
                evento.nombre.startsWith("sesion.") -> id("sesion_id")?.let { perdidasSesion += it }
                evento.nombre == "archivos.cambio" -> id("vigilancia_id")?.let { perdidasVigilancia += it }
            }
            programarAvisos()
        }
    }

    /** Emite los avisos de eventos perdidos que quepan ahora. Devuelve si quedan pendientes. */
    private fun avisarPerdidas(): Boolean {
        perdidasSesion.toList().forEach { id ->
            val aviso = Evento("sesion.desincronizada", buildJsonObject { put("sesion_id", id) })
            if (_eventos.tryEmit(aviso)) perdidasSesion -= id
        }
        perdidasVigilancia.toList().forEach { id ->
            val aviso = Evento("archivos.cambio", buildJsonObject {
                put("vigilancia_id", id)
                put("rutas", JsonArray(emptyList()))
                put("truncado", true)
            })
            if (_eventos.tryEmit(aviso)) perdidasVigilancia -= id
        }
        return perdidasSesion.isNotEmpty() || perdidasVigilancia.isNotEmpty()
    }

    /** Como mucho una cadena de reintentos a la vez, aunque se pierdan cientos de eventos. */
    private fun programarAvisos() {
        if (!avisosProgramados.compareAndSet(false, true)) return
        reintentos.schedule({
            val quedan = synchronized(candadoAvisos) { avisarPerdidas() }
            avisosProgramados.set(false)
            if (quedan) programarAvisos()
        }, 50, TimeUnit.MILLISECONDS)
    }

    private fun perderConexion() {
        _estado.value = EstadoConexion.Desconectado
        val error = ErrorPuente("DESCONECTADO", "Se perdió la conexión con el puente.")
        pendientes.values.forEach { it.completeExceptionally(error) }
        pendientes.clear()
    }

    private inner class Oyente(private val abierto: CompletableDeferred<Boolean>) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            // Se guarda el socket antes de anunciar Conectado: si el servidor cierra enseguida,
            // terminado() lo reconoce y el estado no queda en Conectado.
            socket = webSocket
            _estado.value = EstadoConexion.Conectado
            abierto.complete(true)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            when (val mensaje = Protocolo.interpretar(text)) {
                is Mensaje.Respuesta -> pendientes[mensaje.id]?.complete(mensaje.resultado)
                is Mensaje.Fallo -> mensaje.id?.let { pendientes[it]?.completeExceptionally(mensaje.error) }
                is Mensaje.Aviso -> entregar(mensaje.evento)
                Mensaje.Desconocido -> Unit
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
            terminado(webSocket)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = terminado(webSocket)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!abierto.isCompleted) {
                _estado.value = EstadoConexion.Error(
                    when (response?.code) {
                        401 -> "El puente rechazó el token. Reinstala el puente desde la pantalla Puente."
                        null -> "No se pudo conectar con el puente (${t.message ?: "sin respuesta"})."
                        else -> "El puente respondió con un error ${response.code}."
                    },
                )
                abierto.complete(false)
                return
            }
            terminado(webSocket)
        }

        private fun terminado(webSocket: WebSocket) {
            if (socket === webSocket) {
                socket = null
                perderConexion()
            }
        }
    }
}
