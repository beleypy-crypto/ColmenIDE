package dev.colmenide.app.editor

import io.github.rosemoe.sora.text.Content

/** Con qué se comenta una línea en [ruta] (`#`, `//`, `--`), o `null` si no se sabe. */
fun prefijoComentario(ruta: String): String? {
    val nombre = ruta.substringAfterLast('/').lowercase()
    if (nombre in setOf("makefile", "dockerfile", ".gitignore", ".env", "cmakelists.txt")) return "#"
    return when (nombre.substringAfterLast('.', "")) {
        "py", "pyi", "sh", "bash", "zsh", "toml", "yaml", "yml", "rb", "r", "pl", "cfg", "conf", "cmake" -> "#"
        "js", "mjs", "cjs", "jsx", "ts", "tsx", "java", "kt", "kts", "c", "h", "cc", "cpp", "cxx", "hpp", "hh", "hxx",
        "rs", "go", "swift", "dart", "cs", "scala", "gradle", "jsonc" -> "//"
        "sql", "lua", "hs" -> "--"
        else -> null
    }
}

/**
 * Comenta las líneas (con el prefijo en la sangría más pequeña) o, si todas las que tienen algo
 * ya están comentadas, les quita el comentario. Las líneas vacías no se tocan.
 */
fun alternarComentario(lineas: List<String>, prefijo: String): List<String> {
    val utiles = lineas.filter { it.isNotBlank() }
    if (utiles.isEmpty()) return lineas
    if (utiles.all { it.trimStart().startsWith(prefijo) }) {
        return lineas.map { l ->
            if (l.isBlank()) return@map l
            val i = l.indexOf(prefijo)
            l.substring(0, i) + l.substring(i + prefijo.length).removePrefix(" ")
        }
    }
    val minima = utiles.minOf { it.length - it.trimStart().length }
    return lineas.map { l -> if (l.isBlank()) l else l.substring(0, minima) + prefijo + " " + l.substring(minima) }
}

/** [alternarComentario] sobre las líneas [desde]..[hasta] del texto, en un solo paso de deshacer. */
fun alternarComentario(texto: Content, desde: Int, hasta: Int, prefijo: String) {
    val fin = hasta.coerceAtMost(texto.lineCount - 1)
    if (desde > fin) return
    val lineas = (desde..fin).map { texto.getLineString(it) }
    val nuevas = alternarComentario(lineas, prefijo)
    if (nuevas == lineas) return
    texto.beginBatchEdit()
    texto.replace(desde, 0, fin, texto.getColumnCount(fin), nuevas.joinToString("\n"))
    texto.endBatchEdit()
}

/** Comenta o descomenta las líneas seleccionadas (o la del cursor) del editor. */
fun EditorCodigo.alternarComentario(prefijo: String) {
    val c = cursor
    // Si la selección acaba al principio de una línea, esa línea no cuenta (como en VS Code).
    val hasta = if (c.isSelected && c.rightColumn == 0 && c.rightLine > c.leftLine) c.rightLine - 1 else c.rightLine
    alternarComentario(text, c.leftLine, hasta, prefijo)
}
