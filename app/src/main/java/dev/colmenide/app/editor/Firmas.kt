package dev.colmenide.app.editor

import dev.colmenide.app.lsp.textoDeDocumentacion
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * La firma de la función que se está llamando: [etiqueta] es `f(a: int, b: str) -> None`,
 * [parametros] dónde está cada parámetro dentro de la etiqueta y [activo] el que se está
 * escribiendo (`-1` si ninguno).
 */
data class Firma(val etiqueta: String, val parametros: List<IntRange>, val activo: Int, val documentacion: String?)

/**
 * Si el cursor está dentro de los paréntesis de una llamada sin cerrar. [textoHastaCursor] es el
 * texto del archivo hasta el cursor. Ignora cadenas (también las de tres comillas) y comentarios.
 */
fun llamadaAbierta(textoHastaCursor: String): Boolean {
    // Todo el texto hasta el cursor: mirar solo el final tomaba el cierre de un docstring por una apertura.
    val t = textoHastaCursor
    var abiertos = 0
    var comilla: Char? = null
    var triple = false
    var i = 0
    while (i < t.length) {
        val c = t[i]
        when {
            // Un docstring o cadena de tres comillas sigue por varias líneas hasta que se cierra.
            comilla != null && triple -> {
                if (c == '\\') i++ else if (c == comilla && t.startsWith("$c$c$c", i)) { comilla = null; triple = false; i += 2 }
            }
            comilla != null -> {
                if (c == '\\') i++ else if (c == comilla || c == '\n') comilla = null
            }
            c == '#' -> while (i < t.length && t[i] != '\n') i++
            c == '"' || c == '\'' -> {
                comilla = c
                if (t.startsWith("$c$c$c", i)) { triple = true; i += 2 }
            }
            c == '(' -> abiertos++
            c == ')' -> if (abiertos > 0) abiertos--
        }
        i++
    }
    return abiertos > 0
}

/** La firma de una respuesta a `textDocument/signatureHelp`, o `null` si no hay. */
fun firmaDeRespuesta(respuesta: JsonElement?): Firma? {
    val o = respuesta as? JsonObject ?: return null
    val firmas = o["signatures"] as? JsonArray ?: return null
    val indice = (o["activeSignature"] as? JsonPrimitive)?.intOrNull ?: 0
    val f = (firmas.getOrNull(indice) ?: firmas.firstOrNull()) as? JsonObject ?: return null
    val etiqueta = f["label"]?.jsonPrimitive?.contentOrNull ?: return null
    // Cada parámetro se busca después del anterior (Pyright y Pyrefly mandan texto, no posiciones):
    // así «a» de «f(data, a)» no se confunde con la «a» de «data». Los que no se encuentran o se
    // cruzan quedan como rango vacío, para que el índice del parámetro activo siga valiendo.
    var desde = etiqueta.indexOf('(').takeIf { it >= 0 }?.plus(1) ?: 0
    val parametros = f["parameters"]?.jsonArray.orEmpty().map { p ->
        val l = (p as? JsonObject)?.get("label")
        val rango: IntRange? = when {
            l is JsonArray && l.size == 2 -> {
                val a = l[0].jsonPrimitive.intOrNull
                val b = l[1].jsonPrimitive.intOrNull
                if (a != null && b != null && a in 0 until b && b <= etiqueta.length) a until b else null
            }
            l is JsonPrimitive -> l.contentOrNull?.takeIf { it.isNotEmpty() }?.let { t ->
                val i = etiqueta.indexOf(t, desde)
                if (i >= 0) i until i + t.length else null
            }
            else -> null
        }?.takeIf { it.first >= desde }
        if (rango != null) desde = rango.last + 1
        rango ?: IntRange.EMPTY
    }
    val activo = ((f["activeParameter"] ?: o["activeParameter"]) as? JsonPrimitive)?.intOrNull ?: -1
    return Firma(
        etiqueta = etiqueta,
        parametros = parametros,
        activo = if (activo in parametros.indices && !parametros[activo].isEmpty()) activo else -1,
        documentacion = f["documentation"]?.let(::textoDeDocumentacion),
    )
}
