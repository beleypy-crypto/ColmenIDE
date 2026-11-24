package dev.colmenide.app.puente

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Error que devuelve el puente (`{"error": {"codigo", "mensaje"}}`) o que detecta el cliente. */
class ErrorPuente(val codigo: String, mensaje: String) : Exception(mensaje)

/** Evento que el puente envía sin que se le pida (`{"evento", "params"}`). */
data class Evento(val nombre: String, val params: JsonObject)

/** Lo que puede llegar por el WebSocket, ya interpretado. */
sealed interface Mensaje {
    data class Respuesta(val id: Long, val resultado: JsonObject) : Mensaje
    data class Fallo(val id: Long?, val error: ErrorPuente) : Mensaje
    data class Aviso(val evento: Evento) : Mensaje
    data object Desconocido : Mensaje
}

object Protocolo {
    private val json = Json { ignoreUnknownKeys = true }

    fun peticion(id: Long, metodo: String, params: JsonObject): String =
        json.encodeToString(JsonObject.serializer(), buildJsonObject {
            put("id", JsonPrimitive(id))
            put("metodo", JsonPrimitive(metodo))
            put("params", params)
        })

    fun interpretar(texto: String): Mensaje {
        val objeto = runCatching { json.parseToJsonElement(texto).jsonObject }.getOrNull() ?: return Mensaje.Desconocido
        val id = (objeto["id"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.longOrNull
        objeto["error"]?.let { error ->
            val e = error as? JsonObject ?: return Mensaje.Desconocido
            return Mensaje.Fallo(id, ErrorPuente(texto(e["codigo"]) ?: "INTERNO", texto(e["mensaje"]) ?: "Error del puente."))
        }
        if (id != null) {
            val resultado = objeto["resultado"] as? JsonObject ?: JsonObject(emptyMap())
            return Mensaje.Respuesta(id, resultado)
        }
        val nombre = texto(objeto["evento"]) ?: return Mensaje.Desconocido
        return Mensaje.Aviso(Evento(nombre, objeto["params"] as? JsonObject ?: JsonObject(emptyMap())))
    }

    private fun texto(elemento: JsonElement?): String? = (elemento as? JsonPrimitive)?.contentOrNull
}
