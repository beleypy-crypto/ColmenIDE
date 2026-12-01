package dev.colmenide.app.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Los colores con los que un tema pinta el código, para los círculos y la vista previa del selector de temas.
 * [marca] es el color destacado del círculo: el de la marca en los temas propios, el de las palabras clave en el resto.
 */
data class MuestraTema(
    val fondo: Int,
    val texto: Int,
    val palabra: Int,
    val cadena: Int,
    val funcion: Int,
    val comentario: Int,
    val numero: Int,
    val marca: Int,
)

private val JSON_TEMA = Json { ignoreUnknownKeys = true; isLenient = true }
private val CACHE_MUESTRAS = java.util.concurrent.ConcurrentHashMap<String, MuestraTema>()

/** Como [muestraDeTema], pero cada tema se lee una sola vez (el selector pinta muchos círculos). */
fun muestraDeTemaConCache(t: TemaApp, leer: (String) -> String?): MuestraTema =
    CACHE_MUESTRAS[t.id] ?: muestraDeTema(t, leer).also { CACHE_MUESTRAS[t.id] = it }

/** Lee de `textmate/themes/<editorId>.json` (vía [leer]) los colores del código de [t]. */
fun muestraDeTema(t: TemaApp, leer: (String) -> String?): MuestraTema {
    val raiz = leer("textmate/themes/${t.editorId}.json")?.let { runCatching { JSON_TEMA.parseToJsonElement(it).jsonObject }.getOrNull() }
    val colores = t.propios ?: ((raiz?.get("colors") as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap()).orEmpty()
    val reglas = (raiz?.get("tokenColors") as? JsonArray).orEmpty().mapNotNull { r ->
        val o = r as? JsonObject ?: return@mapNotNull null
        val scope = o["scope"]
        val alcances = when (scope) {
            is JsonPrimitive -> scope.contentOrNull.orEmpty().split(',')
            is JsonArray -> scope.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.flatMap { it.split(',') }
            else -> emptyList()
        }.map { it.trim() }.filter { it.isNotEmpty() }
        val color = ((o["settings"] as? JsonObject)?.get("foreground") as? JsonPrimitive)?.contentOrNull?.let(::leerColor) ?: return@mapNotNull null
        alcances to color
    }
    // Primero el alcance exacto; si no, uno más concreto («keyword.control» vale por «keyword»).
    fun token(vararg buscados: String): Int? =
        buscados.firstNotNullOfOrNull { b -> reglas.firstOrNull { (a, _) -> b in a }?.second }
            ?: buscados.firstNotNullOfOrNull { b -> reglas.firstOrNull { (a, _) -> a.any { it.startsWith("$b.") } }?.second }
    val fondo = leerColor(colores["editor.background"]) ?: if (t.oscuro) 0xFF1E1E1E.toInt() else 0xFFFFFFFF.toInt()
    val texto = leerColor(colores["editor.foreground"]) ?: leerColor(colores["foreground"]) ?: if (t.oscuro) 0xFFD4D4D4.toInt() else 0xFF333333.toInt()
    val palabra = token("keyword.control", "keyword", "storage.type", "storage") ?: texto
    return MuestraTema(
        fondo = fondo,
        texto = texto,
        palabra = palabra,
        cadena = token("string", "string.quoted") ?: texto,
        funcion = token("entity.name.function", "support.function") ?: texto,
        comentario = token("comment") ?: texto,
        numero = token("constant.numeric") ?: texto,
        marca = t.propios?.get("button.background")?.let(::leerColor) ?: palabra,
    )
}
