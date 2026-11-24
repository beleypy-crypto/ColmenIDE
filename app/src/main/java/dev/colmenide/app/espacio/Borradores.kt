package dev.colmenide.app.espacio

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** Cambios sin guardar de un archivo. [base] es el `modificado` del disco en el que se basan. */
@Serializable
data class Borrador(val ruta: String, val base: Long? = null, val texto: String)

/**
 * Borradores en la memoria privada de la app: sobreviven a que Android cierre la app
 * o a que el puente no responda. Un archivo JSON por ruta.
 */
class Borradores(private val carpeta: File) {
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun guardar(borrador: Borrador) {
        carpeta.mkdirs()
        val destino = archivo(borrador.ruta)
        val temporal = File(carpeta, destino.name + ".tmp")
        temporal.writeText(json.encodeToString(Borrador.serializer(), borrador))
        if (!temporal.renameTo(destino)) {
            destino.delete()
            temporal.renameTo(destino)
        }
    }

    @Synchronized
    fun leer(ruta: String): Borrador? {
        val f = archivo(ruta)
        if (!f.isFile) return null
        return runCatching { json.decodeFromString(Borrador.serializer(), f.readText()) }
            .getOrNull()
            ?.takeIf { it.ruta == ruta }
    }

    @Synchronized
    fun borrar(ruta: String) {
        archivo(ruta).delete()
    }

    @Synchronized
    fun mover(desde: String, hasta: String) {
        val b = leer(desde) ?: return
        guardar(b.copy(ruta = hasta))
        borrar(desde)
    }

    /** Borradores de [ruta] y de todo lo que hay dentro (archivo o carpeta). */
    @Synchronized
    fun listarBajo(ruta: String): List<Borrador> =
        carpeta.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            runCatching { json.decodeFromString(Borrador.serializer(), f.readText()) }.getOrNull()
        }.filter { estaDentro(it.ruta, ruta) }

    /** Sigue a una carpeta o archivo renombrado (también los borradores de archivos cerrados). */
    @Synchronized
    fun moverBajo(desde: String, hasta: String) {
        listarBajo(desde).forEach { mover(it.ruta, hasta + it.ruta.removePrefix(desde)) }
    }

    @Synchronized
    fun borrarBajo(ruta: String) {
        listarBajo(ruta).forEach { borrar(it.ruta) }
    }

    private fun archivo(ruta: String): File {
        val resumen = MessageDigest.getInstance("SHA-256").digest(ruta.toByteArray(Charsets.UTF_8))
        return File(carpeta, resumen.joinToString("") { "%02x".format(it) } + ".json")
    }
}
