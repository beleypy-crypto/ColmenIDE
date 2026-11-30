package dev.colmenide.app.lsp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Markdown de un servidor a texto llano: sin vallas de código ni rayas, sin espacios sobrantes. */
private fun aTextoLlano(markdown: String): String =
    markdown.lines()
        .filterNot { it.trimStart().startsWith("```") }
        .map { if (it.trim() == "---") "" else it.trimEnd() }
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()

private fun contenido(e: JsonElement): String? = when (e) {
    is JsonPrimitive -> e.contentOrNull
    is JsonObject -> e["value"]?.jsonPrimitive?.contentOrNull
    else -> null
}

/** La documentación de un servidor (cadena o `MarkupContent`), en texto llano. */
fun textoDeDocumentacion(e: JsonElement): String? = contenido(e)?.let(::aTextoLlano)?.takeIf { it.isNotEmpty() }

/** El texto de la respuesta a `textDocument/hover` (cadena, `MarkupContent` o lista), en texto llano. */
fun textoDeHover(respuesta: JsonElement?): String? {
    val c = (respuesta as? JsonObject)?.get("contents") ?: return null
    val partes = when (c) {
        is JsonArray -> c.mapNotNull { contenido(it) }
        else -> listOfNotNull(contenido(c))
    }
    return partes.map(::aTextoLlano).filter { it.isNotEmpty() }.joinToString("\n\n").takeIf { it.isNotEmpty() }
}

/** (uri, línea, columna) del primer sitio de una respuesta a `textDocument/definition` (`Location` o `LocationLink`). */
fun primeraUbicacion(respuesta: JsonElement?): Triple<String, Int, Int>? {
    val o = (if (respuesta is JsonArray) respuesta.firstOrNull() else respuesta) as? JsonObject ?: return null
    return runCatching {
        val uri = (o["targetUri"] ?: o["uri"])!!.jsonPrimitive.content
        val rango = (o["targetSelectionRange"] ?: o["targetRange"] ?: o["range"])!!.jsonObject
        val inicio = rango["start"]!!.jsonObject
        Triple(uri, inicio["line"]!!.jsonPrimitive.int, inicio["character"]!!.jsonPrimitive.int)
    }.getOrNull()
}
