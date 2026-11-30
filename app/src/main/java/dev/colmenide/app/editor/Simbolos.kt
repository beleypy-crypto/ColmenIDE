package dev.colmenide.app.editor

/** Una función, clase, … del archivo, para la lista «Funciones y clases». [nivel] 0 = arriba del todo. */
data class Simbolo(val nombre: String, val tipo: String, val linea: Int, val columna: Int, val nivel: Int) {
    /** Última línea que ocupa (para las migas de pan); no cuenta en la igualdad. */
    var fin: Int = Int.MAX_VALUE
        private set

    fun conFin(ultima: Int): Simbolo = copy().also { it.fin = ultima }
}

/** Un patrón de una línea: el grupo [grupo] es el nombre; [contenedor] si dentro van métodos. */
private class Regla(patron: String, val tipo: String, val contenedor: Boolean = false, val grupo: Int = 1) {
    val regex = Regex(patron)
}

private val NO_SON_NOMBRES = setOf(
    "if", "for", "while", "switch", "catch", "return", "new", "else", "throw", "do", "sizeof", "function", "await", "typeof",
)

private val PYTHON = listOf(
    Regla("""^\s*class\s+(\w+)""", "clase", contenedor = true),
    Regla("""^\s*(?:async\s+)?def\s+(\w+)""", "función"),
)

private val JS = listOf(
    Regla("""^\s*(?:export\s+)?(?:default\s+)?(?:abstract\s+)?class\s+(\w+)""", "clase", contenedor = true),
    Regla("""^\s*(?:export\s+)?(?:default\s+)?(?:async\s+)?function\s*\*?\s*(\w+)""", "función"),
    Regla("""^\s*(?:export\s+)?(?:const|let|var)\s+(\w+)\s*=\s*(?:async\s*)?(?:\([^)]*\)|\w+)\s*=>""", "función"),
    Regla("""^\s*(?:interface|type)\s+(\w+)""", "tipo"),
    Regla("""^\s+(?:(?:public|private|protected|static|async|get|set|override|readonly)\s+)*\*?(\w+)\s*\([^)]*\)\s*(?::[^{]*)?\{\s*$""", "función"),
)

private val JAVA = listOf(
    Regla("""^\s*(?:(?:public|private|protected|static|final|abstract|sealed|non-sealed|strictfp)\s+)*(?:class|record)\s+(\w+)""", "clase", contenedor = true),
    Regla("""^\s*(?:(?:public|private|protected|static|abstract|sealed)\s+)*interface\s+(\w+)""", "interfaz", contenedor = true),
    Regla("""^\s*(?:(?:public|private|protected|static)\s+)*enum\s+(\w+)""", "enum", contenedor = true),
    Regla("""^\s*(?:(?:public|private|protected|static|final|abstract|synchronized|native|default)\s+)*(?:<[^>]+>\s+)?[\w<>\[\],.?]+\s+(\w+)\s*\([^;]*$""", "función"),
)

private val KOTLIN = listOf(
    Regla("""^\s*(?:(?:public|private|protected|internal|open|abstract|sealed|data|enum|inner|annotation|value)\s+)*class\s+(\w+)""", "clase", contenedor = true),
    Regla("""^\s*(?:(?:public|private|protected|internal|sealed|fun)\s+)*interface\s+(\w+)""", "interfaz", contenedor = true),
    Regla("""^\s*(?:(?:public|private|protected|internal|data|companion)\s+)*object\s+(\w+)""", "objeto", contenedor = true),
    Regla("""^\s*(?:(?:public|private|protected|internal|override|open|suspend|inline|operator|infix|tailrec|abstract|external)\s+)*fun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(""", "función"),
)

private val C = listOf(
    Regla("""^\s*(?:typedef\s+)?(?:struct|union)\s+(\w+)\s*(?:\{|$)""", "estructura", contenedor = true),
    Regla("""^\s*(?:template\s*<[^>]*>\s*)?class\s+(\w+)""", "clase", contenedor = true),
    Regla("""^\s*enum\s+(?:class\s+)?(\w+)""", "enum"),
    // Tipo y nombre con clases que no se solapan («*» y «&» solo como separador): con clases
    // solapadas, el motor de Android (ICU) tardaba segundos en una línea de asteriscos.
    Regla("""^\s*(?:[\w:<>]+[\s*&]+)+([\w:~]+)\s*\([^;]*$""", "función"),
)

private val RUST = listOf(
    Regla("""^\s*(?:pub(?:\([^)]*\))?\s+)?struct\s+(\w+)""", "estructura"),
    Regla("""^\s*(?:pub(?:\([^)]*\))?\s+)?enum\s+(\w+)""", "enum"),
    Regla("""^\s*(?:pub(?:\([^)]*\))?\s+)?trait\s+(\w+)""", "interfaz", contenedor = true),
    Regla("""^\s*(?:unsafe\s+)?impl(?:<[^>]*>)?\s+(?:[\w:<>]+\s+for\s+)?([\w:]+)""", "impl", contenedor = true),
    Regla("""^\s*(?:pub(?:\([^)]*\))?\s+)?(?:const\s+)?(?:async\s+)?(?:unsafe\s+)?(?:extern\s+"[^"]*"\s+)?fn\s+(\w+)""", "función"),
    Regla("""^\s*(?:pub(?:\([^)]*\))?\s+)?mod\s+(\w+)""", "módulo", contenedor = true),
)

private const val LARGO_MAXIMO = 500

private fun reglas(extension: String): List<Regla> = when (extension.lowercase()) {
    "py", "pyi" -> PYTHON
    "js", "mjs", "cjs", "jsx", "ts", "tsx" -> JS
    "java" -> JAVA
    "kt", "kts" -> KOTLIN
    "c", "h", "cc", "cpp", "cxx", "hpp", "hh", "hxx" -> C
    "rs" -> RUST
    else -> emptyList()
}

/**
 * Funciones y clases de [texto] buscadas línea a línea (sin servidor de lenguaje). El nivel sale
 * de la sangría; una función dentro de una clase (o `impl`) es un «método».
 */
fun simbolosSencillos(texto: String, extension: String): List<Simbolo> {
    val reglas = reglas(extension)
    if (reglas.isEmpty()) return emptyList()
    data class Abierto(val sangria: Int, val contenedor: Boolean)
    val abiertos = ArrayDeque<Abierto>()
    val resultado = mutableListOf<Simbolo>()
    texto.split('\n').forEachIndexed { numero, linea ->
        // Las líneas enormes (código minificado, datos) no declaran nada que buscar y son caras.
        if (linea.length > LARGO_MAXIMO) return@forEachIndexed
        for (regla in reglas) {
            val m = regla.regex.find(linea) ?: continue
            val grupo = m.groups[regla.grupo] ?: continue
            if (grupo.value in NO_SON_NOMBRES) continue
            val sangria = linea.length - linea.trimStart().length
            while (abiertos.isNotEmpty() && abiertos.last().sangria >= sangria) abiertos.removeLast()
            val tipo = if (regla.tipo == "función" && abiertos.lastOrNull()?.contenedor == true) "método" else regla.tipo
            resultado += Simbolo(grupo.value, tipo, numero, grupo.range.first, abiertos.size)
            abiertos.addLast(Abierto(sangria, regla.contenedor))
            break
        }
    }
    // Cada símbolo acaba donde empieza el siguiente de su nivel o de uno más alto.
    val ultima = texto.count { it == '\n' }
    return resultado.mapIndexed { i, s ->
        val siguiente = resultado.drop(i + 1).firstOrNull { it.nivel <= s.nivel }
        val fin = (siguiente?.linea ?: (ultima + 1)) - 1
        // Sin las líneas vacías del final.
        val lineas = texto.split('\n')
        var f = fin.coerceAtMost(lineas.size - 1)
        while (f > s.linea && lineas[f].isBlank()) f--
        s.conFin(f)
    }
}
