package dev.colmenide.app.comunidad

private const val LINEAS = 40

/**
 * La pregunta para ColmenAgent a partir de la salida de la terminal: desde el último «Traceback» de Python
 * (o, si no hay, las últimas líneas), con el archivo mencionado con @ para que lo lea.
 */
fun preguntaExplicarError(salida: String, ruta: String?): String {
    val lineas = salida.trimEnd().lines().dropLastWhile { it.isBlank() || it.trimEnd().endsWith("$") }
    val inicio = lineas.indexOfLast { it.startsWith("Traceback (most recent call last)") }
    val fragmento = (if (inicio >= 0) lineas.drop(inicio) else lineas.takeLast(LINEAS)).takeLast(LINEAS * 2).joinToString("\n")
    return buildString {
        append("Explícame este error en palabras sencillas: qué significa, por qué pasa y cómo lo arreglo")
        if (ruta != null) append(" en @$ruta")
        append(".\n\n```\n").append(fragmento.trim()).append("\n```")
    }
}

/** La pregunta para explicar un problema que marca el editor ([linea] desde 0). */
fun preguntaExplicarProblema(ruta: String, linea: Int, mensaje: String): String =
    "Explícame en palabras sencillas este problema de @$ruta en la línea ${linea + 1} y cómo arreglarlo:\n\n> $mensaje"

private val LINEA_FILE = Regex("""^\s*File "([^"]+)", line \d+""")

/** El último archivo de [proyecto] que sale en un traceback (ruta relativa), o `null` si no sale ninguno. */
fun rutaDelError(salida: String, proyecto: String): String? =
    salida.lines().mapNotNull { LINEA_FILE.find(it)?.groupValues?.get(1) }
        // Lo del entorno (.venv, librerías instaladas) no: interesa el código del propio proyecto.
        .lastOrNull { "/$proyecto/" in it && "/.venv/" !in it && "site-packages" !in it }
        ?.substringAfter("/$proyecto/")
