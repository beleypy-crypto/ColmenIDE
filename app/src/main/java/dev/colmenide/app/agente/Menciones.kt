package dev.colmenide.app.agente

import dev.colmenide.app.espacio.puntuarRuta

/** Lo que el usuario está escribiendo tras una `@`: de [inicio] (la arroba) a [fin] (el cursor). */
data class TerminoMencion(val inicio: Int, val fin: Int, val consulta: String)

private fun separa(c: Char) = c.isWhitespace() || c == '(' || c == '[' || c == '"' || c == '\'' || c == '¿' || c == '¡'

/** El término `@…` en el que está el cursor (sin espacios entre la arroba y el cursor), o `null`. */
fun terminoActivo(texto: String, cursor: Int): TerminoMencion? {
    if (cursor < 0 || cursor > texto.length) return null
    var i = cursor
    while (i > 0 && !texto[i - 1].isWhitespace() && texto[i - 1] != '@') i--
    if (i == 0 || texto[i - 1] != '@') return null
    val arroba = i - 1
    if (arroba > 0 && !separa(texto[arroba - 1])) return null // «a@b.com» no es una mención
    return TerminoMencion(arroba, cursor, texto.substring(arroba + 1, cursor))
}

sealed interface Sugerencia {
    /** Lo que hay seleccionado (o el archivo entero) en el editor. */
    data object Seleccionado : Sugerencia
    data class Ruta(val ruta: String, val esCarpeta: Boolean) : Sugerencia
}

private const val ETIQUETA_SELECCIONADO = "Seleccionado"

/** Las carpetas que contienen a [archivos], con barra final (`src/`, `src/util/`). */
private fun carpetasDe(archivos: List<String>): List<String> {
    val set = linkedSetOf<String>()
    for (a in archivos) {
        var i = a.indexOf('/')
        while (i >= 0) {
            set += a.substring(0, i + 1)
            i = a.indexOf('/', i + 1)
        }
    }
    return set.sorted()
}

/**
 * Hasta [maximo] sugerencias para lo que se escribió tras la `@`. Con la consulta vacía salen primero los
 * archivos abiertos; con una barra final («src/») se lista lo que hay dentro de esa carpeta. No se sugieren
 * secretos, binarios ni carpetas de compilación.
 */
fun sugerencias(consulta: String, indice: List<String>, abiertos: List<String>, haySeleccionable: Boolean, maximo: Int = 8): List<Sugerencia> {
    val validos = indice.filter { Exclusiones.motivo(it, null) == null }
    val salida = mutableListOf<Sugerencia>()
    val q = consulta.trim()
    if (haySeleccionable && (q.isEmpty() || (q.length >= 2 && ETIQUETA_SELECCIONADO.lowercase().startsWith(q.lowercase())))) salida += Sugerencia.Seleccionado
    when {
        q.isEmpty() -> {
            val conjunto = validos.toHashSet()
            abiertos.filter { it in conjunto }.distinct().forEach { salida += Sugerencia.Ruta(it, false) }
            validos.forEach { if (Sugerencia.Ruta(it, false) !in salida) salida += Sugerencia.Ruta(it, false) }
        }
        q.endsWith("/") -> {
            val hijos = validos.filter { it.startsWith(q) }
            val directos = hijos.filter { '/' !in it.removePrefix(q) }.sorted().map { Sugerencia.Ruta(it, false) }
            val subcarpetas = carpetasDe(hijos).filter { it != q && it.startsWith(q) && '/' !in it.removePrefix(q).dropLast(1) }.map { Sugerencia.Ruta(it, true) }
            salida += directos + subcarpetas
        }
        else -> {
            val candidatos = validos.map { it to false } + carpetasDe(validos).map { it to true }
            candidatos.mapNotNull { (r, carpeta) -> puntuarRuta(q, r.trimEnd('/'))?.let { Triple(r, carpeta, it) } }
                .sortedWith(compareByDescending<Triple<String, Boolean, Int>> { it.third }.thenBy { it.first.length }.thenBy { it.first })
                .forEach { salida += Sugerencia.Ruta(it.first, it.second) }
        }
    }
    return salida.take(maximo)
}

/** Cambia el término por la sugerencia elegida y devuelve el texto nuevo y dónde queda el cursor. */
fun aplicarSugerencia(texto: String, termino: TerminoMencion, s: Sugerencia): Pair<String, Int> {
    val insertado = when (s) {
        Sugerencia.Seleccionado -> "@$ETIQUETA_SELECCIONADO "
        is Sugerencia.Ruta -> if (s.esCarpeta) "@${s.ruta}" else "@${s.ruta} " // la carpeta deja escribir para seguir bajando
    }
    val nuevo = texto.substring(0, termino.inicio) + insertado + texto.substring(termino.fin.coerceAtMost(texto.length))
    return nuevo to termino.inicio + insertado.length
}

sealed interface Mencion {
    data class Archivo(val ruta: String) : Mencion
    data class Carpeta(val ruta: String) : Mencion
    data object Seleccionado : Mencion
}

private const val PUNTUACION_FINAL = ".,;:?!)]}\"'»…"

/** La mención que [token] (sin la arroba) nombra y cuántos de sus caracteres usa; la puntuación del final no cuenta. */
private fun resolver(token: String, indice: Set<String>, carpetas: Set<String>): Pair<Mencion, Int>? {
    var t = token
    while (t.isNotEmpty()) {
        when {
            t.equals(ETIQUETA_SELECCIONADO, ignoreCase = true) -> return Mencion.Seleccionado to t.length
            t in indice -> return Mencion.Archivo(t) to t.length
            t.endsWith("/") && t in carpetas -> return Mencion.Carpeta(t) to t.length
            "$t/" in carpetas -> return Mencion.Carpeta("$t/") to t.length
        }
        if (t.last() in PUNTUACION_FINAL) t = t.dropLast(1) else break
    }
    return null
}

private fun tokens(texto: String): Sequence<Triple<Int, Int, String>> = sequence {
    var i = 0
    while (i < texto.length) {
        if (texto[i] == '@' && (i == 0 || separa(texto[i - 1]))) {
            var j = i + 1
            while (j < texto.length && !texto[j].isWhitespace()) j++
            if (j > i + 1) yield(Triple(i, j, texto.substring(i + 1, j)))
            i = j
        } else i++
    }
}

/** Los archivos, carpetas y «Seleccionado» que el mensaje menciona de verdad (existen en el proyecto), sin repetir. */
fun extraerMenciones(texto: String, indice: List<String>): List<Mencion> {
    val archivos = indice.toHashSet()
    val carpetas = carpetasDe(indice).toHashSet()
    return tokens(texto).mapNotNull { (_, _, t) -> resolver(t, archivos, carpetas)?.first }.distinct().toList()
}

/** Un trozo del mensaje: las menciones reales van aparte para pintarlas como chips azules. */
data class TrozoMensaje(val texto: String, val esMencion: Boolean)

fun trozosDeMensaje(texto: String, indice: List<String>): List<TrozoMensaje> {
    val archivos = indice.toHashSet()
    val carpetas = carpetasDe(indice).toHashSet()
    val salida = mutableListOf<TrozoMensaje>()
    var cursor = 0
    for ((ini, _, t) in tokens(texto)) {
        val (_, usados) = resolver(t, archivos, carpetas) ?: continue
        val fin = ini + 1 + usados
        if (ini > cursor) salida += TrozoMensaje(texto.substring(cursor, ini), false)
        salida += TrozoMensaje(texto.substring(ini, fin), true)
        cursor = fin
    }
    if (cursor < texto.length) salida += TrozoMensaje(texto.substring(cursor), false)
    return salida
}
