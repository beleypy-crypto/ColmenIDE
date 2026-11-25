package dev.colmenide.app.vista

import java.net.URI

private val LOCALES = setOf("localhost", "127.0.0.1", "[::1]", "::1", "0.0.0.0")

/** Si [url] apunta a este teléfono (`localhost`, `127.0.0.1`, `[::1]`, `0.0.0.0`). */
fun esLocal(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    if (uri.scheme?.lowercase() !in setOf("http", "https")) return false
    return uri.host?.lowercase() in LOCALES
}

/**
 * URL que se carga en la vista previa: `0.0.0.0` pasa a `127.0.0.1` y se añade `/` si no hay
 * ruta. `null` si no es una web local (eso se abre fuera, en el navegador).
 */
fun urlVistaPrevia(url: String): String? {
    if (!esLocal(url)) return null
    val uri = URI(url)
    val host = if (uri.host == "0.0.0.0") "127.0.0.1" else uri.host
    val ruta = uri.rawPath?.ifEmpty { "/" } ?: "/"
    val consulta = uri.rawQuery?.let { "?$it" }.orEmpty()
    val puerto = if (uri.port >= 0) ":${uri.port}" else ""
    return "${uri.scheme.lowercase()}://$host$puerto$ruta$consulta"
}

/** Solo los enlaces web (http/https) se abren fuera, en el navegador; `file:`, `intent:`… nunca. */
fun esEnlaceExterno(url: String): Boolean {
    val esquema = runCatching { URI(url).scheme }.getOrNull()?.lowercase()
    return esquema == "http" || esquema == "https"
}
