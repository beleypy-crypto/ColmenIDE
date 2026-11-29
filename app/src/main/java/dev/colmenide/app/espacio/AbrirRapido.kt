package dev.colmenide.app.espacio

private fun empiezaPalabra(s: String, i: Int): Boolean =
    i == 0 || s[i - 1] in "/_-. " || (s[i].isUpperCase() && s[i - 1].isLowerCase())

/** Puntos de [q] (ya en minúsculas) dentro de [s]; `null` si no está como subsecuencia. */
private fun puntos(q: String, s: String): Int? {
    // Carácter a carácter: así mide lo mismo que [s] («İ».lowercase() tiene dos caracteres).
    val bajo = String(CharArray(s.length) { s[it].lowercaseChar() })
    val directo = bajo.indexOf(q)
    if (directo >= 0) return q.length * 6 + if (empiezaPalabra(s, directo)) 3 else 0
    var total = 0
    var anterior = -2
    var i = 0
    for (c in q) {
        while (i < bajo.length && bajo[i] != c) i++
        if (i == bajo.length) return null
        total += 1 + (if (i == anterior + 1) 5 else 0) + (if (empiezaPalabra(s, i)) 3 else 0)
        anterior = i
        i++
    }
    return total
}

/**
 * Cuánto se parece [ruta] a lo que se escribió en «Abrir archivo por nombre» (más = mejor), o
 * `null` si no casa. Las letras pueden ir sueltas, en orden y sin distinguir mayúsculas; puntúan
 * más si van seguidas, si empiezan una palabra y, sobre todo, si están en el nombre del archivo.
 */
fun puntuarRuta(consulta: String, ruta: String): Int? {
    val q = consulta.filterNot { it.isWhitespace() }.lowercase()
    if (q.isEmpty()) return 0
    val nombre = ruta.substringAfterLast('/')
    val enNombre = puntos(q, nombre)
    if (enNombre != null) {
        val base = nombre.substringBeforeLast('.').lowercase()
        val inicio = if (nombre.lowercase().startsWith(q)) 10 else 0
        val exacto = if (base == q || nombre.lowercase() == q) 15 else 0
        return enNombre + 20 + inicio + exacto
    }
    return puntos(q, ruta)
}

/** Las [maximo] rutas que mejor casan con [consulta] (sin consulta: las primeras, en su orden). */
fun filtrarRutas(consulta: String, rutas: List<String>, maximo: Int = 50): List<String> {
    if (consulta.isBlank()) return rutas.take(maximo)
    return rutas.mapNotNull { r -> puntuarRuta(consulta, r)?.let { r to it } }
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.length }.thenBy { it.first })
        .take(maximo)
        .map { it.first }
}
