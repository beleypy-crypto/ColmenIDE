package dev.colmenide.app.editor

/** Los símbolos que contienen la línea [linea] (de fuera adentro): clase › método. */
fun cadenaDeSimbolos(simbolos: List<Simbolo>, linea: Int): List<Simbolo> =
    simbolos.filter { it.linea <= linea && linea <= it.fin }
        .groupBy { it.nivel }
        .toSortedMap()
        .values
        .map { it.last() }

/** Las migas de pan: proyecto › carpetas › archivo › clase › método. */
fun migas(ruta: String, proyecto: String, cadena: List<Simbolo>): List<String> =
    listOf(proyecto) + ruta.removePrefix("$proyecto/").split('/') + cadena.map { it.nombre }

/** El nombre del lenguaje de un archivo para la barra de estado. */
fun nombreDeLenguaje(ruta: String): String = when (ruta.substringAfterLast('.', "").lowercase()) {
    "py", "pyi" -> "Python"
    "js", "mjs", "cjs", "jsx" -> "JavaScript"
    "ts", "tsx" -> "TypeScript"
    "java" -> "Java"
    "kt", "kts" -> "Kotlin"
    "c", "h" -> "C"
    "cc", "cpp", "cxx", "hpp", "hh", "hxx" -> "C++"
    "rs" -> "Rust"
    "html", "htm" -> "HTML"
    "css", "scss" -> "CSS"
    "json", "jsonc" -> "JSON"
    "md" -> "Markdown"
    "sh", "bash", "zsh" -> "Shell"
    "toml" -> "TOML"
    "yaml", "yml" -> "YAML"
    "xml" -> "XML"
    "sql" -> "SQL"
    else -> "Texto"
}

private val PALABRAS_RESERVADAS = setOf(
    "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class", "continue", "def", "del",
    "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal",
    "not", "or", "pass", "raise", "return", "try", "while", "with", "yield", "match", "case", "type",
)

/** Si [nuevo] sirve como nombre nuevo de un símbolo de Python (distinto de [actual], sin espacios y no reservado). */
fun nombreDeSimboloValido(nuevo: String, actual: String): Boolean =
    nuevo.isNotEmpty() && nuevo != actual && !nuevo.first().isDigit() &&
        nuevo.all { it.isLetterOrDigit() || it == '_' } && nuevo !in PALABRAS_RESERVADAS

/** La palabra (letras, dígitos y «_») que toca la columna [columna] de [linea]; vacía si no hay. */
fun palabraEn(linea: String, columna: Int): String {
    fun esPalabra(c: Char) = c.isLetterOrDigit() || c == '_'
    val c = columna.coerceIn(0, linea.length)
    var a = c
    var b = c
    while (a > 0 && esPalabra(linea[a - 1])) a--
    while (b < linea.length && esPalabra(linea[b])) b++
    return linea.substring(a, b)
}
