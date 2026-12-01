package dev.colmenide.app.agente

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Lo que la app necesita de un proveedor de IA (se puede sustituir por uno falso en las pruebas). */
interface ClienteIA {
    /** Los modelos de chat que ofrece el proveedor (se piden a la API). */
    suspend fun modelos(): List<ModeloIA>

    /** La respuesta del modelo, en streaming. Cancelar la colección cierra la conexión. */
    fun conversar(modelo: ModeloIA, mensajes: List<MensajeIA>, esfuerzo: Esfuerzo?): Flow<EventoIA>

    fun conversar(modeloId: String, mensajes: List<MensajeIA>, esfuerzo: Esfuerzo?): Flow<EventoIA> =
        conversar(ModeloIA(modeloId, modeloId, null, razonamiento = false, herramientas = null), mensajes, esfuerzo)

    /**
     * Como [conversar], ofreciendo [herramientas] al modelo; si las usa llega [EventoIA.Herramientas].
     * Con [sinMasLlamadas] se declaran igual (algunos proveedores lo exigen si el historial ya tiene llamadas)
     * pero se le pide contestar sin usarlas (`tool_choice: "none"`).
     */
    fun conversarConHerramientas(
        modelo: ModeloIA,
        mensajes: List<MensajeIA>,
        esfuerzo: Esfuerzo?,
        herramientas: List<Herramienta>,
        sinMasLlamadas: Boolean = false,
    ): Flow<EventoIA> = conversar(modelo, mensajes, esfuerzo)

    fun conversarConHerramientas(
        modeloId: String,
        mensajes: List<MensajeIA>,
        esfuerzo: Esfuerzo?,
        herramientas: List<Herramienta>,
        sinMasLlamadas: Boolean = false,
    ): Flow<EventoIA> =
        conversarConHerramientas(ModeloIA(modeloId, modeloId, null, razonamiento = false, herramientas = null), mensajes, esfuerzo, herramientas, sinMasLlamadas)
}

private val JSON = Json { ignoreUnknownKeys = true; isLenient = true }
private val NO_CHAT = listOf("embed", "whisper", "tts", "dall-e", "moderation", "image", "audio", "realtime", "transcribe", "davinci", "babbage", "sora", "rerank", "retriev", "clip", "guard", "parse")
private val RAZONA_OPENAI = Regex("^(o\\d|gpt-5)")
private val PARECE_CLAVE = Regex("(sk|nvapi|gsk|or)-[A-Za-z0-9_-]{8,}")

/**
 * Cliente de un proveedor «compatible con OpenAI» (OpenAI, NVIDIA NIM, OpenRouter, Ollama…) con OkHttp.
 * La [clave] solo viaja en la cabecera `Authorization` hacia [urlBase]; nunca aparece en los errores.
 */
class ClienteIAHttp(
    private val proveedor: Proveedor,
    private val urlBase: String,
    private val clave: String?,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS) // los modelos que razonan tardan en soltar la primera palabra
        .build(),
) : ClienteIA {

    private fun url(ruta: String) = urlBase.trimEnd('/') + ruta

    private fun peticion(ruta: String): Request.Builder =
        Request.Builder().url(url(ruta)).apply { if (!clave.isNullOrBlank()) header("Authorization", "Bearer $clave") }

    /** Quita la clave (y todo lo que parezca una) de un texto que viene del proveedor. */
    private fun limpiar(texto: String): String {
        var t = texto.trim()
        if (!clave.isNullOrBlank()) t = t.replace(clave, "[clave]")
        return PARECE_CLAVE.replace(t, "[clave]").take(300)
    }

    private fun errorHttp(codigo: Int, cuerpo: String): ErrorIA {
        val detalle = runCatching {
            val e = JSON.parseToJsonElement(cuerpo).jsonObject["error"]
            when (e) {
                is JsonObject -> e["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> e.contentOrNull
                else -> null
            }
        }.getOrNull() ?: cuerpo
        val (tipo, texto) = when (codigo) {
            401, 403 -> TipoError.CLAVE to "El proveedor no aceptó la clave (HTTP $codigo). Revísala en Ajustes → ColmenAgent."
            402 -> TipoError.SALDO to "No hay saldo o créditos en la cuenta (HTTP 402)."
            404 -> TipoError.MODELO to "No se encontró el modelo o la dirección (HTTP 404)."
            429 -> TipoError.LIMITE to "Demasiadas peticiones o límite de uso alcanzado (HTTP 429). Espera un momento."
            in 500..599 -> TipoError.SERVIDOR to "El proveedor tuvo un problema (HTTP $codigo). Prueba de nuevo en un rato."
            else -> TipoError.OTRO to "El proveedor rechazó la petición (HTTP $codigo)."
        }
        val extra = limpiar(detalle)
        return ErrorIA(tipo, if (extra.isBlank()) texto else "$texto $extra", codigo)
    }

    private fun errorRed(e: IOException) =
        ErrorIA(TipoError.RED, "No se pudo conectar con ${proveedor.nombre}. Revisa tu conexión a internet.")

    override suspend fun modelos(): List<ModeloIA> = withContext(Dispatchers.IO) {
        val llamada = http.newBuilder().readTimeout(30, TimeUnit.SECONDS).build().newCall(peticion("/models").get().build())
        val cuerpo = try {
            llamada.execute().use { r ->
                if (!r.isSuccessful) throw errorHttp(r.code, r.peekBody(16_384).string())
                r.body.string()
            }
        } catch (e: IOException) {
            throw errorRed(e)
        }
        val raiz = runCatching { JSON.parseToJsonElement(cuerpo) }.getOrNull()
        val lista = (raiz as? JsonObject)?.get("data") as? JsonArray ?: raiz as? JsonArray
            ?: throw ErrorIA(TipoError.FORMATO, "${proveedor.nombre} contestó algo que no es una lista de modelos.")
        lista.mapNotNull { modelo(it) }.sortedBy { it.nombre.lowercase() }
    }

    private fun modelo(e: JsonElement): ModeloIA? {
        val o = e as? JsonObject ?: return null
        val id = o["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val minus = id.lowercase()
        if (NO_CHAT.any { it in minus }) return null
        val salidas = (o["architecture"] as? JsonObject)?.get("output_modalities") as? JsonArray
        if (salidas != null && salidas.none { it.jsonPrimitive.contentOrNull == "text" }) return null
        val params = (o["supported_parameters"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }
        val razona = when (proveedor.tipo) {
            TipoProveedor.OPENAI -> RAZONA_OPENAI.containsMatchIn(minus) && "chat" !in minus
            TipoProveedor.OPENROUTER -> params?.any { it == "reasoning" || it == "include_reasoning" || it == "reasoning_effort" } == true
            else -> false
        }
        return ModeloIA(
            id = id,
            nombre = o["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: id,
            contexto = (o["context_length"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 },
            razonamiento = razona,
            herramientas = params?.let { "tools" in it },
        )
    }

    override fun conversar(modelo: ModeloIA, mensajes: List<MensajeIA>, esfuerzo: Esfuerzo?): Flow<EventoIA> =
        conversarConHerramientas(modelo, mensajes, esfuerzo, emptyList())

    override fun conversarConHerramientas(
        modelo: ModeloIA,
        mensajes: List<MensajeIA>,
        esfuerzo: Esfuerzo?,
        herramientas: List<Herramienta>,
        sinMasLlamadas: Boolean,
    ): Flow<EventoIA> = channelFlow {
        val cuerpo = buildJsonObject {
            put("model", modelo.id)
            put("stream", true)
            put("messages", buildJsonArray { mensajes.forEach { add(mensajeJson(it)) } })
            if (herramientas.isNotEmpty()) {
                put("tools", buildJsonArray {
                    herramientas.forEach { h ->
                        add(buildJsonObject {
                            put("type", "function")
                            putJsonObject("function") {
                                put("name", h.nombre)
                                put("description", h.descripcion)
                                put("parameters", h.parametros)
                            }
                        })
                    }
                })
                put("tool_choice", if (sinMasLlamadas) "none" else "auto")
            }
            // El esfuerzo solo se manda a quien lo admite: en los demás podría rechazar la petición.
            if (esfuerzo != null && modelo.razonamiento) {
                when (proveedor.tipo) {
                    TipoProveedor.OPENAI -> put("reasoning_effort", esfuerzo.api)
                    TipoProveedor.OPENROUTER -> putJsonObject("reasoning") { put("effort", esfuerzo.api) }
                    else -> Unit
                }
            }
        }
        val llamada = http.newCall(
            peticion("/chat/completions").header("Accept", "text/event-stream")
                .post(cuerpo.toString().toRequestBody("application/json".toMediaType())).build(),
        )
        // La lectura bloquea el hilo mientras el servidor calla; por eso se hace en otra corrutina y esta, que sí
        // se entera al instante de que quien escucha se fue, cierra la conexión (eso desbloquea la lectura).
        // Un error no se lanza desde aquí (cancelaría el flujo y se perdería lo ya leído que aún no se entregó):
        // se cierra el canal con él, y quien escucha lo recibe después de todo lo anterior.
        launch(Dispatchers.IO) {
            val error = try {
                leer(llamada) { send(it) }
                null
            } catch (e: Throwable) {
                e
            }
            close(error)
        }
        awaitClose { llamada.cancel() }
    }

    private suspend fun leer(llamada: okhttp3.Call, emitir: suspend (EventoIA) -> Unit) {
        val r = try {
            llamada.execute()
        } catch (e: IOException) {
            throw if (llamada.isCanceled()) CancellationException("cancelado") else errorRed(e)
        }
        r.use {
            if (!it.isSuccessful) throw errorHttp(it.code, it.peekBody(16_384).string())
            val tipoContenido = it.header("Content-Type").orEmpty()
            if ("json" in tipoContenido && "event-stream" !in tipoContenido) {
                // Un proveedor que ignora «stream»: toda la respuesta llega de golpe.
                val texto = it.peekBody(2_000_000).string()
                val o = runCatching { JSON.parseToJsonElement(texto).jsonObject }.getOrNull()
                if (o?.get("error").let { e -> e != null && e !is JsonNull }) throw errorHttp(200, texto)
                val mensaje = ((o?.get("choices") as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject
                val msg = (mensaje?.get("content") as? JsonPrimitive)?.takeIf { c -> c !is JsonNull }?.contentOrNull
                if (!msg.isNullOrEmpty()) emitir(EventoIA.Texto(msg))
                val llamadas = (mensaje?.get("tool_calls") as? JsonArray).orEmpty().mapIndexedNotNull { i, t ->
                    val f = (t as? JsonObject)?.get("function") as? JsonObject ?: return@mapIndexedNotNull null
                    val nombre = (f["name"] as? JsonPrimitive)?.contentOrNull ?: return@mapIndexedNotNull null
                    val id = ((t["id"] as? JsonPrimitive)?.contentOrNull).orEmpty().ifBlank { "llamada_$i" }
                    LlamadaHerramienta(id, nombre, (f["arguments"] as? JsonPrimitive)?.contentOrNull.orEmpty())
                }
                if (llamadas.isNotEmpty()) emitir(EventoIA.Herramientas(llamadas))
                emitir(EventoIA.Fin(if (llamadas.isNotEmpty()) "tool_calls" else "stop", null, null))
                return
            }
            var motivo: String? = null
            var entrada: Int? = null
            var salida: Int? = null
            val llamadas = sortedMapOf<Int, Array<String>>() // índice → [id, nombre, argumentos]
            val fuente = it.body.source()
            try {
                while (true) {
                    val linea = fuente.readUtf8Line() ?: break
                    if (!linea.startsWith("data:")) continue // comentarios («: PROCESSING») y líneas vacías
                    val dato = linea.removePrefix("data:").trim()
                    if (dato == "[DONE]") break
                    val o = runCatching { JSON.parseToJsonElement(dato).jsonObject }.getOrNull() ?: continue
                    o["error"]?.takeIf { e -> e !is JsonNull }?.let { e ->
                        val m = (e as? JsonObject)?.get("message")?.let { x -> (x as? JsonPrimitive)?.contentOrNull } ?: e.toString()
                        throw ErrorIA(TipoError.OTRO, "${proveedor.nombre} avisó de un error: ${limpiar(m)}")
                    }
                    val eleccion = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                    val texto = ((eleccion?.get("delta") as? JsonObject)?.get("content") as? JsonPrimitive)?.takeIf { c -> c !is JsonNull }?.contentOrNull
                    if (!texto.isNullOrEmpty()) emitir(EventoIA.Texto(texto))
                    ((eleccion?.get("delta") as? JsonObject)?.get("tool_calls") as? JsonArray)?.forEach { t ->
                        val o2 = t as? JsonObject ?: return@forEach
                        val idNuevo = (o2["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { id -> id.isNotBlank() }
                        // Sin índice se sigue la última llamada (sus argumentos llegan a trozos), salvo que traiga un id nuevo.
                        var indice = (o2["index"] as? JsonPrimitive)?.intOrNull ?: (llamadas.keys.maxOrNull() ?: 0)
                        val previa = llamadas[indice]
                        // Algunos proveedores repiten el índice 0 en llamadas en paralelo: un id distinto es otra llamada.
                        if (previa != null && idNuevo != null && previa[0].isNotEmpty() && previa[0] != idNuevo) indice = (llamadas.keys.maxOrNull() ?: 0) + 1
                        val acumulada = llamadas.getOrPut(indice) { arrayOf("", "", "") }
                        if (idNuevo != null) acumulada[0] = idNuevo
                        val f = o2["function"] as? JsonObject
                        (f?.get("name") as? JsonPrimitive)?.contentOrNull?.let { n -> if (n.isNotBlank()) acumulada[1] = n }
                        (f?.get("arguments") as? JsonPrimitive)?.contentOrNull?.let { a -> acumulada[2] += a }
                    }
                    (eleccion?.get("finish_reason") as? JsonPrimitive)?.takeIf { f -> f !is JsonNull }?.contentOrNull?.let { f -> motivo = f }
                    (o["usage"] as? JsonObject)?.let { u ->
                        entrada = (u["prompt_tokens"] as? JsonPrimitive)?.intOrNull ?: entrada
                        salida = (u["completion_tokens"] as? JsonPrimitive)?.intOrNull ?: salida
                    }
                }
            } catch (e: IOException) {
                throw if (llamada.isCanceled()) CancellationException("cancelado") else errorRed(e)
            }
            if (llamadas.isNotEmpty()) emitir(EventoIA.Herramientas(llamadas.values.mapIndexed { i, (id, nombre, args) -> LlamadaHerramienta(id.ifBlank { "llamada_$i" }, nombre, args) }.filter { l -> l.nombre.isNotBlank() }))
            emitir(EventoIA.Fin(motivo, entrada, salida))
        }
    }
}

/** Un mensaje en el formato de la API (con sus llamadas a herramientas o la respuesta de una). */
private fun mensajeJson(m: MensajeIA): JsonObject = buildJsonObject {
    put("role", m.rol)
    if (m.rol == "assistant" && m.llamadas.isNotEmpty()) {
        if (m.texto.isEmpty()) put("content", JsonNull) else put("content", m.texto)
        put("tool_calls", buildJsonArray {
            m.llamadas.forEach { l ->
                add(buildJsonObject {
                    put("id", l.id)
                    put("type", "function")
                    putJsonObject("function") {
                        put("name", l.nombre)
                        put("arguments", l.argumentos)
                    }
                })
            }
        })
    } else {
        put("content", m.texto)
    }
    m.idLlamada?.let { put("tool_call_id", it) }
}
