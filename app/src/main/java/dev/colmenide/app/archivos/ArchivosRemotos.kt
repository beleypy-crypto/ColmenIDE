package dev.colmenide.app.archivos

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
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

/** Cómo se busca en el proyecto (las mismas opciones que en la barra de buscar del editor). */
data class OpcionesBusqueda(val mayusculas: Boolean = false, val palabra: Boolean = false, val regex: Boolean = false)

/** Una coincidencia: [linea] desde 0; [columna] y [largo] en unidades de Sora (UTF-16). */
data class Resultado(val ruta: String, val linea: Int, val columna: Int, val largo: Int, val texto: String)

/** Coincidencias en orden de ruta; [truncado] si había más de las que se devolvieron. */
data class Busqueda(val resultados: List<Resultado>, val truncado: Boolean)

/** Archivos de una carpeta (rutas completas, en orden); [truncado] si había más. */
data class Indice(val archivos: List<String>, val truncado: Boolean)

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

    /** Busca [texto] en todos los archivos de texto de [ruta] (sin `.venv`, `node_modules`, …). */
    suspend fun buscar(ruta: String, texto: String, opciones: OpcionesBusqueda = OpcionesBusqueda(), limite: Int = 500): Busqueda {
        val r = canal.llamar("archivos.buscar", buildJsonObject {
            put("ruta", ruta)
            put("texto", texto)
            opciones.poner(this)
            put("limite", limite)
        })
        return Busqueda(
            r["resultados"]!!.jsonArray.map {
                val e = it.jsonObject
                Resultado(e.texto("ruta"), e.numero("linea").toInt(), e.numero("columna").toInt(), e.numero("largo").toInt(), e.texto("texto"))
            },
            r["truncado"]?.jsonPrimitive?.booleanOrNull ?: false,
        )
    }

    /** Todos los archivos de [ruta] (hasta [limite]), para abrirlos por su nombre. */
    suspend fun indice(ruta: String, limite: Int = 20000): Indice {
        val r = canal.llamar("archivos.indice", buildJsonObject {
            put("ruta", ruta)
            put("limite", limite)
        })
        return Indice(r["archivos"]!!.jsonArray.map { it.jsonPrimitive.content }, r["truncado"]?.jsonPrimitive?.booleanOrNull ?: false)
    }

    /** Cambia [texto] por [reemplazo] en todos los archivos de [ruta]; devuelve cuántos cambios hizo. */
    suspend fun reemplazar(ruta: String, texto: String, reemplazo: String, opciones: OpcionesBusqueda = OpcionesBusqueda()): Int =
        canal.llamar("archivos.reemplazar", buildJsonObject {
            put("ruta", ruta)
            put("texto", texto)
            put("reemplazo", reemplazo)
            opciones.poner(this)
        }).numero("total").toInt()

    private fun OpcionesBusqueda.poner(b: kotlinx.serialization.json.JsonObjectBuilder) {
        b.put("mayusculas", mayusculas)
        b.put("palabra", palabra)
        b.put("regex", regex)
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
