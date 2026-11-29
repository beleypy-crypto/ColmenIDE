package dev.colmenide.app.terminal

/** Un sitio de un archivo que aparece en la salida de la terminal ([linea] y [columna] desde 1). */
data class UbicacionTexto(val ruta: String, val linea: Int, val columna: Int?)

private val PYTHON = Regex("""File "([^"]+)", line (\d+)""")
private val RUST = Regex("""-->\s*(\S+):(\d+):(\d+)""")
private val TYPESCRIPT = Regex("""([^\s()"'<>]+\.[A-Za-z][A-Za-z0-9]*)\((\d+),(\d+)\)""")
private val GENERICA = Regex("""([^\s:()"'<>]+\.[A-Za-z][A-Za-z0-9]*):(\d+)(?::(\d+))?""")

/**
 * Busca en una línea de la terminal un sitio de un archivo: tracebacks de Python
 * (`File "x.py", line 12`), `ruta:línea:columna` (ruff, gcc, pytest, javac, node), `--> ruta:l:c`
 * (rustc) y `ruta(l,c)` (tsc). `null` si no hay ninguno (las URL no cuentan).
 */
fun ubicacionEn(texto: String): UbicacionTexto? {
    PYTHON.find(texto)?.let { return UbicacionTexto(it.groupValues[1], it.groupValues[2].toInt(), null) }
    for (patron in listOf(RUST, TYPESCRIPT, GENERICA)) {
        for (m in patron.findAll(texto)) {
            val ruta = m.groupValues[1]
            val inicio = m.groups[1]!!.range.first
            // «http://host.com:80»: lo de antes de la ruta es «:», no es un archivo.
            if (ruta.startsWith("//") || (inicio > 0 && texto[inicio - 1] == ':')) continue
            val linea = m.groupValues[2].toIntOrNull() ?: continue
            val columna = m.groupValues.getOrNull(3)?.takeIf { it.isNotEmpty() }?.toIntOrNull()
            return UbicacionTexto(ruta, linea, columna)
        }
    }
    return null
}

/**
 * La ruta de [ruta] dentro de [proyecto] (relativa a `~/proyectos`, como `demo/src/a.py`), o
 * `null` si queda fuera. Las relativas se toman desde la carpeta del proyecto; las absolutas
 * solo valen si pasan por `/proyectos/<proyecto>/`.
 */
fun rutaEnProyecto(ruta: String, proyecto: String): String? {
    val resto = if (ruta.startsWith("/")) {
        val marca = "/proyectos/$proyecto/"
        val i = ruta.indexOf(marca)
        if (i < 0) return null
        ruta.substring(i + marca.length)
    } else {
        ruta
    }
    val partes = ArrayDeque<String>()
    for (p in resto.split('/')) {
        when (p) {
            "", "." -> Unit
            ".." -> if (partes.isEmpty()) return null else partes.removeLast()
            else -> partes.addLast(p)
        }
    }
    if (partes.isEmpty()) return null
    return "$proyecto/" + partes.joinToString("/")
}

/**
 * El archivo del [indice] al que se refiere [candidata]: el mismo, o si no existe (la terminal
 * estaba en una subcarpeta), el único cuya ruta termina igual. `null` si no hay o hay varios.
 */
fun elegirArchivo(candidata: String, indice: List<String>): String? {
    if (candidata in indice) return candidata
    val final = "/" + candidata.substringAfter('/')
    return indice.filter { it.endsWith(final) }.singleOrNull()
}

/** Fila del emulador bajo un toque a [y] píxeles (filas de [alto] px; [filaSuperior] ≤ 0 en el historial). */
fun filaTocada(y: Float, alto: Int, filaSuperior: Int): Int? = if (alto <= 0) null else (y / alto).toInt() + filaSuperior
