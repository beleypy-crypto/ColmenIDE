package dev.miapp.pruebaeditores.web

/** Devuelve [texto] como literal de cadena JavaScript entre comillas dobles. */
fun comoLiteralJs(texto: String): String = buildString(texto.length + 2) {
    append('"')
    for (c in texto) {
        when (c) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            ' ' -> append("\\u2028")
            ' ' -> append("\\u2029")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
    }
    append('"')
}
