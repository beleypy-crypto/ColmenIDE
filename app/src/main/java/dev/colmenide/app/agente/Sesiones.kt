package dev.colmenide.app.agente

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Un mensaje de la conversación. [rol] es `user` o `assistant`; [menciones] son las rutas que se adjuntaron. */
@Serializable
data class MensajeChat(
    val rol: String,
    val texto: String,
    val menciones: List<String> = emptyList(),
    val archivosLeidos: Int? = null,
    val error: Boolean = false,
    /** Lo que hizo ColmenAgent con sus herramientas antes de contestar («Leyó main.py»). */
    val pasos: List<String> = emptyList(),
)

@Serializable
data class SesionChat(
    val id: String,
    val titulo: String,
    val creada: Long,
    val actualizada: Long,
    val mensajes: List<MensajeChat> = emptyList(),
)

const val TITULO_NUEVA = "Nueva conversación"

/** El título de una sesión: la primera línea de la primera pregunta, recortada. */
fun tituloDe(pregunta: String): String {
    val linea = pregunta.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return TITULO_NUEVA
    return if (linea.length <= 40) linea else linea.take(40).trimEnd() + "…"
}

/**
 * Conversaciones guardadas por proyecto en la memoria privada de la app: una carpeta por proyecto
 * y un archivo JSON por sesión. Un archivo estropeado se ignora, no rompe la lista.
 */
class SesionesChat(private val carpeta: File) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun dirDe(proyecto: String): File {
        val h = MessageDigest.getInstance("SHA-256").digest(proyecto.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
        return File(carpeta, h)
    }

    private fun idValido(id: String) = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    private fun archivo(proyecto: String, id: String): File? = if (idValido(id)) File(dirDe(proyecto), "$id.json") else null

    fun nueva(proyecto: String, ahora: Long = System.currentTimeMillis()): SesionChat =
        SesionChat(id = "s" + ahora + "-" + UUID.randomUUID().toString().take(8), titulo = TITULO_NUEVA, creada = ahora, actualizada = ahora)

    @Synchronized
    fun guardar(proyecto: String, sesion: SesionChat) {
        val destino = archivo(proyecto, sesion.id) ?: return
        destino.parentFile?.mkdirs()
        val temporal = File(destino.parentFile, destino.name + ".tmp")
        temporal.writeText(json.encodeToString(SesionChat.serializer(), sesion))
        if (!temporal.renameTo(destino)) {
            destino.delete()
            temporal.renameTo(destino)
        }
    }

    @Synchronized
    fun leer(proyecto: String, id: String): SesionChat? {
        val f = archivo(proyecto, id)?.takeIf { it.isFile } ?: return null
        return runCatching { json.decodeFromString(SesionChat.serializer(), f.readText()) }.getOrNull()?.takeIf { it.id == id }
    }

    /** Las sesiones del proyecto, la más reciente primero. */
    @Synchronized
    fun listar(proyecto: String): List<SesionChat> =
        dirDe(proyecto).listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            runCatching { json.decodeFromString(SesionChat.serializer(), f.readText()) }.getOrNull()
        }.sortedByDescending { it.actualizada }

    @Synchronized
    fun borrar(proyecto: String, id: String) {
        archivo(proyecto, id)?.delete()
    }

    @Synchronized
    fun renombrar(proyecto: String, id: String, titulo: String) {
        val s = leer(proyecto, id) ?: return
        guardar(proyecto, s.copy(titulo = titulo.trim().ifEmpty { TITULO_NUEVA }))
    }

    /** Las sesiones siguen al proyecto cuando se renombra o se mueve. */
    @Synchronized
    fun moverProyecto(desde: String, hasta: String) {
        val origen = dirDe(desde)
        val destino = dirDe(hasta)
        if (!origen.isDirectory || destino.exists()) return
        origen.renameTo(destino)
    }

    @Synchronized
    fun borrarProyecto(proyecto: String) {
        dirDe(proyecto).deleteRecursively()
    }
}
