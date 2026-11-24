package dev.colmenide.app.editor

/** Qué gramática TextMate (scopeName) corresponde a cada archivo. */
object LenguajeArchivo {
    private val porNombre = mapOf(
        "makefile" to "source.makefile",
        "gnumakefile" to "source.makefile",
        "cmakelists.txt" to "source.cmake",
        ".env" to "source.dotenv",
    )

    private val porExtension: Map<String, String> = buildMap {
        fun poner(alcance: String, vararg extensiones: String) = extensiones.forEach { put(it, alcance) }
        poner("source.python", "py", "pyw")
        poner("source.js", "js", "mjs", "cjs")
        poner("source.js.jsx", "jsx")
        poner("source.ts", "ts", "mts", "cts")
        poner("source.tsx", "tsx")
        poner("source.java", "java")
        poner("source.c", "c", "h")
        poner("source.cpp", "cpp", "cc", "cxx", "hpp", "hh", "hxx")
        poner("source.rust", "rs")
        poner("text.html.basic", "html", "htm")
        poner("source.css", "css")
        poner("source.css.scss", "scss")
        poner("source.json", "json")
        poner("source.json.comments", "jsonc")
        poner("text.html.markdown", "md", "markdown")
        poner("source.shell", "sh", "bash", "zsh")
        poner("source.toml", "toml")
        poner("source.yaml", "yml", "yaml")
        poner("text.xml", "xml", "svg")
        poner("source.makefile", "mk")
        poner("source.cmake", "cmake")
        poner("source.dotenv", "env")
        poner("source.sql", "sql")
        poner("source.ini", "ini", "cfg")
        poner("source.diff", "diff", "patch")
    }

    /** Todos los alcances que puede devolver [alcance]. */
    val alcances: Set<String> = (porNombre.values + porExtension.values).toSet()

    /** `scopeName` para el archivo (acepta una ruta), o `null` si es texto sin resaltado. */
    fun alcance(nombreArchivo: String): String? {
        val nombre = nombreArchivo.substringAfterLast('/').lowercase()
        porNombre[nombre]?.let { return it }
        if (!nombre.contains('.') || nombre.lastIndexOf('.') == 0) return null
        return porExtension[nombre.substringAfterLast('.')]
    }
}
