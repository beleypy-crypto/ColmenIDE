package dev.colmenide.app.proyectos

import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.archivos.TipoEntrada
import dev.colmenide.app.puente.ErrorPuente

data class Proyecto(val nombre: String, val modificado: Long)

private const val MAX_CARACTERES = 80
private const val MAX_BYTES = 255

/**
 * Comprueba un nombre de proyecto, archivo o carpeta. Devuelve el motivo si no vale, o `null`.
 * Con [permitirOcultos] se aceptan nombres que empiezan por punto (p. ej. `.gitignore`).
 */
fun validarNombre(nombre: String, permitirOcultos: Boolean = false): String? = when {
    nombre.isBlank() -> "Escribe un nombre."
    nombre != nombre.trim() -> "Quita los espacios del principio o del final."
    nombre == "." || nombre == ".." -> "Ese nombre no está permitido."
    '/' in nombre -> "El nombre no puede llevar «/»."
    nombre.any { it.isISOControl() } -> "El nombre tiene caracteres no válidos."
    !permitirOcultos && nombre.startsWith(".") -> "El nombre no puede empezar por un punto."
    nombre.codePointCount(0, nombre.length) > MAX_CARACTERES -> "El nombre es demasiado largo (máximo $MAX_CARACTERES caracteres)."
    nombre.toByteArray(Charsets.UTF_8).size > MAX_BYTES -> "El nombre es demasiado largo."
    else -> null
}

/** Los proyectos son las carpetas de primer nivel de `~/proyectos` (sin las ocultas). */
class Proyectos(private val archivos: ArchivosRemotos) {

    suspend fun listar(): List<Proyecto> =
        archivos.listar("")
            .filter { it.tipo == TipoEntrada.CARPETA && !it.nombre.startsWith(".") }
            .map { Proyecto(it.nombre, it.modificado) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.nombre })

    suspend fun crear(nombre: String, plantilla: Plantilla) {
        comprobar(nombre)
        try {
            archivos.crear(nombre, carpeta = true)
        } catch (e: ErrorPuente) {
            throw if (e.codigo == "YA_EXISTE") ErrorPuente("YA_EXISTE", "Ya hay un proyecto con ese nombre.") else e
        }
        val contenido = plantilla.archivos(nombre)
        val carpetas = contenido.keys
            .flatMap { ruta -> ruta.split('/').dropLast(1).runningReduce { a, b -> "$a/$b" } }
            .distinct()
            .sortedBy { it.count { c -> c == '/' } }
        carpetas.forEach { archivos.crear(archivos.unir(nombre, it), carpeta = true) }
        contenido.forEach { (ruta, texto) -> archivos.escribir(archivos.unir(nombre, ruta), texto) }
    }

    suspend fun renombrar(viejo: String, nuevo: String) {
        comprobar(nuevo)
        try {
            archivos.renombrar(viejo, nuevo)
        } catch (e: ErrorPuente) {
            throw if (e.codigo == "YA_EXISTE") ErrorPuente("YA_EXISTE", "Ya hay un proyecto con ese nombre.") else e
        }
    }

    suspend fun borrar(nombre: String) = archivos.borrar(nombre)

    private fun comprobar(nombre: String) {
        validarNombre(nombre)?.let { throw ErrorPuente("NOMBRE_INVALIDO", it) }
    }
}
