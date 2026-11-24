package dev.colmenide.app.espacio

/** Pestañas abiertas (rutas) y la activa. Inmutable. */
data class Pestanas(val abiertas: List<String> = emptyList(), val activa: String? = null) {

    fun abrir(ruta: String): Pestanas = copy(abiertas = if (ruta in abiertas) abiertas else abiertas + ruta, activa = ruta)

    fun activar(ruta: String): Pestanas = if (ruta in abiertas) copy(activa = ruta) else this

    fun cerrar(ruta: String): Pestanas {
        val i = abiertas.indexOf(ruta)
        if (i < 0) return this
        val quedan = abiertas - ruta
        val nueva = if (activa != ruta) activa else quedan.getOrNull(i) ?: quedan.getOrNull(i - 1)
        return Pestanas(quedan, nueva)
    }

    /** Sigue a un archivo o carpeta renombrados (también lo que hay dentro de la carpeta). */
    fun renombrar(desde: String, hasta: String): Pestanas {
        fun mover(r: String) = if (estaDentro(r, desde)) hasta + r.removePrefix(desde) else r
        return Pestanas(abiertas.map(::mover), activa?.let(::mover))
    }

    /** Cierra las pestañas de [ruta] y de todo lo que hay dentro. */
    fun quitarBajo(ruta: String): Pestanas =
        abiertas.filter { estaDentro(it, ruta) }.fold(this) { p, r -> p.cerrar(r) }
}
