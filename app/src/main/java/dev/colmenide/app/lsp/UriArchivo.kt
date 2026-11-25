package dev.colmenide.app.lsp

import java.io.ByteArrayOutputStream

private const val HEX = "0123456789ABCDEF"

private fun libre(b: Int): Boolean =
    b in 'a'.code..'z'.code || b in 'A'.code..'Z'.code || b in '0'.code..'9'.code ||
        b == '-'.code || b == '.'.code || b == '_'.code || b == '~'.code || b == '/'.code

/** URI `file://` de una ruta absoluta (UTF-8 y `%XX` para todo lo que no sea seguro). */
fun uriDeArchivo(absoluta: String): String {
    val sb = StringBuilder("file://")
    for (byte in absoluta.toByteArray(Charsets.UTF_8)) {
        val b = byte.toInt() and 0xFF
        if (libre(b)) sb.append(b.toChar()) else sb.append('%').append(HEX[b shr 4]).append(HEX[b and 0xF])
    }
    return sb.toString()
}

/** Ruta absoluta de una URI `file:` (acepta `file:///…` y `file:/…`); `null` si no es de archivo. */
fun rutaDeUri(uri: String): String? {
    if (!uri.startsWith("file:")) return null
    var resto = uri.removePrefix("file:")
    if (resto.startsWith("//")) {
        // «file://host/ruta»: se ignora la autoridad (vacía en las URIs locales).
        val sinBarras = resto.removePrefix("//")
        resto = sinBarras.substring(sinBarras.indexOf('/').coerceAtLeast(0))
    }
    if (!resto.startsWith("/")) return null
    val bytes = ByteArrayOutputStream()
    var i = 0
    while (i < resto.length) {
        val c = resto[i]
        if (c == '%' && i + 2 <= resto.lastIndex) {
            val valor = resto.substring(i + 1, i + 3).toIntOrNull(16)
            if (valor != null) {
                bytes.write(valor)
                i += 3
                continue
            }
        }
        bytes.write(c.toString().toByteArray(Charsets.UTF_8))
        i++
    }
    return bytes.toString(Charsets.UTF_8)
}
