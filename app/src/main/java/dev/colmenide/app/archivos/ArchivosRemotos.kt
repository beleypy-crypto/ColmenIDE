package dev.colmenide.app.archivos

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

enum class TipoEntrada { ARCHIVO, CARPETA, ENLACE }

/** Un elemento de una carpeta. `modificado` es `st_mtime_ns`. */
data class Entrada(val nombre: String, val tipo: TipoEntrada, val tamano: Long, val modificado: Long)

/** Contenido de un archivo; `texto == null` si no es UTF-8 válido (binario). */
data class ArchivoLeido(val texto: String?, val modificado: Long)

/** Lo que necesita el guardado de documentos (permite probarlo sin puente). */
interface ArchivosDeTexto {
    suspend fun leer(ruta: String): ArchivoLeido

    /** Escribe y devuelve el nuevo `modificado`. Con [modificadoEsperado], `CONFLICTO` si el disco cambió. */
    suspend fun escribir(ruta: String, texto: String, modificadoEsperado: Long? = null): Long
}

/** Archivos de los proyectos, a través del puente (`archivos.*`). Rutas relativas a `~/proyectos`. */
class ArchivosRemotos(private val canal: CanalPuente) : ArchivosDeTexto {

    suspend fun listar(ruta: String): List<Entrada> =
        canal.llamar("archivos.listar", buildJsonObject { put("ruta", ruta) })["entradas"]!!.jsonArray.map {
            val e = it.jsonObject
            Entrada(
                nombre = e.texto("nombre"),
                tipo = when (e.texto("tipo")) {
                    "carpeta" -> TipoEntrada.CARPETA
                    "enlace" -> TipoEntrada.ENLACE
                    else -> TipoEntrada.ARCHIVO
                },
                tamano = e.numero("tamano"),
                modificado = e.numero("modificado"),
            )
        }

    override suspend fun leer(ruta: String): ArchivoLeido {
        val r = canal.llamar("archivos.leer", buildJsonObject { put("ruta", ruta) })
        val texto = if (r["codificacion"]?.jsonPrimitive?.contentOrNull == "base64") null else r.texto("contenido")
        return ArchivoLeido(texto, r.numero("modificado"))
    }

    override suspend fun escribir(ruta: String, texto: String, modificadoEsperado: Long?): Long =
        canal.llamar(
            "archivos.escribir",
            buildJsonObject {
                put("ruta", ruta)
                put("contenido", texto)
                put("codificacion", "utf-8")
                if (modificadoEsperado != null) put("modificado_esperado", modificadoEsperado)
            },
        ).numero("modificado")

    suspend fun crear(ruta: String, carpeta: Boolean) {
        canal.llamar("archivos.crear", buildJsonObject {
            put("ruta", ruta)
            put("tipo", if (carpeta) "carpeta" else "archivo")
        })
    }

    suspend fun renombrar(desde: String, hasta: String) {
        canal.llamar("archivos.renombrar", buildJsonObject {
            put("desde", desde)
            put("hasta", hasta)
        })
    }

    /** Borra un archivo o una carpeta con todo su contenido. */
    suspend fun borrar(ruta: String) {
        canal.llamar("archivos.borrar", buildJsonObject { put("ruta", ruta) })
    }

    /** Empieza a vigilar [ruta] (con sus subcarpetas); los cambios llegan como evento `archivos.cambio`. */
    suspend fun vigilar(ruta: String, intervaloSegundos: Double = 1.0): String =
        canal.llamar("archivos.vigilar", buildJsonObject {
            put("ruta", ruta)
            put("intervalo", intervaloSegundos)
        }).texto("vigilancia_id")

    suspend fun dejarDeVigilar(id: String) {
        canal.llamar("archivos.dejar_de_vigilar", buildJsonObject { put("vigilancia_id", id) })
    }

    /** Une partes de una ruta con `/`, sin barras de más. */
    fun unir(vararg partes: String): String = partes.filter { it.isNotEmpty() }.joinToString("/")

    private fun JsonObject.texto(clave: String): String =
        this[clave]?.jsonPrimitive?.contentOrNull ?: throw ErrorPuente("INTERNO", "Respuesta del puente sin «$clave».")

    private fun JsonObject.numero(clave: String): Long = this[clave]?.jsonPrimitive?.longOrNull ?: 0
}
