package dev.colmenide.app.git

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Un archivo cambiado según `git status --porcelain=v2` (`.` = sin cambios en esa columna). */
data class CambioGit(
    val ruta: String,
    val original: String?,
    val indice: Char,
    val arbol: Char,
    val conflicto: Boolean,
    val sinSeguimiento: Boolean,
) {
    /** Hay algo preparado (en el índice) para el próximo commit. */
    val preparado: Boolean get() = !sinSeguimiento && !conflicto && indice != '.'

    /** Hay algo sin preparar: cambios en el archivo, archivo nuevo o conflicto. */
    val pendiente: Boolean get() = sinSeguimiento || conflicto || arbol != '.'

    fun descripcion(): String = when {
        conflicto -> "en conflicto"
        sinSeguimiento -> "sin seguimiento"
        else -> when (if (indice != '.') indice else arbol) {
            'A' -> "nuevo"
            'D' -> "borrado"
            'R' -> "renombrado"
            'C' -> "copiado"
            else -> "modificado"
        }
    }
}

data class EstadoGit(
    val rama: String?,
    val commit: String?,
    val upstream: String?,
    val adelante: Int,
    val atras: Int,
    val cambios: List<CambioGit>,
    /** Hay una fusión (pull con conflictos) que se termina con un commit. */
    val fusionEnCurso: Boolean = false,
    /** Dirección del servidor `origin`, si tiene. */
    val origen: String? = null,
)

data class Rama(val nombre: String, val actual: Boolean)

/** Usuario y token personal para HTTPS en [host]. Nunca se muestra ni se guarda sin cifrar. */
data class Credenciales(val usuario: String, val token: String, val host: String = "github.com") {
    override fun toString() = "Credenciales(usuario=$usuario, host=$host, token=***)"
}

/** Git del proyecto a través del puente (`git.*`). [repo] es la carpeta del proyecto. */
class GitRemoto(private val canal: CanalPuente) {

    /** Estado del repositorio, o `null` si el proyecto no usa Git. */
    suspend fun estado(repo: String): EstadoGit? {
        val r = try {
            canal.llamar("git.estado", buildJsonObject { put("repo", repo) })
        } catch (e: ErrorPuente) {
            if (e.codigo == "NO_ES_REPO") return null
            throw e
        }
        return EstadoGit(
            rama = r.texto("rama"),
            commit = r.texto("commit"),
            upstream = r.texto("upstream"),
            adelante = r["adelante"]?.jsonPrimitive?.intOrNull ?: 0,
            atras = r["atras"]?.jsonPrimitive?.intOrNull ?: 0,
            cambios = r["cambios"]?.jsonArray.orEmpty().map {
                val c = it.jsonObject
                CambioGit(
                    ruta = c.texto("ruta").orEmpty(),
                    original = c.texto("original"),
                    indice = c.texto("indice")?.firstOrNull() ?: '.',
                    arbol = c.texto("arbol")?.firstOrNull() ?: '.',
                    conflicto = c["conflicto"]?.jsonPrimitive?.booleanOrNull == true,
                    sinSeguimiento = c["sin_seguimiento"]?.jsonPrimitive?.booleanOrNull == true,
                )
            },
            fusionEnCurso = r["fusion_en_curso"]?.jsonPrimitive?.booleanOrNull == true,
            origen = r.texto("origen"),
        )
    }

    suspend fun diff(repo: String, ruta: String, preparado: Boolean): String =
        canal.llamar("git.diff", buildJsonObject {
            put("repo", repo)
            put("ruta", ruta)
            put("preparado", preparado)
        }).texto("texto").orEmpty()

    suspend fun preparar(repo: String, rutas: List<String>) = conRutas("git.preparar", repo, rutas)

    suspend fun quitar(repo: String, rutas: List<String>) = conRutas("git.quitar", repo, rutas)

    /** Hace commit de lo preparado y devuelve el hash. `SIN_IDENTIDAD` si git no sabe quién eres. */
    suspend fun commit(repo: String, mensaje: String): String =
        canal.llamar("git.commit", buildJsonObject {
            put("repo", repo)
            put("mensaje", mensaje)
        }).texto("hash").orEmpty()

    suspend fun configurarIdentidad(nombre: String, correo: String) {
        canal.llamar("git.configurar_identidad", buildJsonObject {
            put("nombre", nombre)
            put("correo", correo)
        })
    }

    suspend fun ramas(repo: String): List<Rama> =
        canal.llamar("git.ramas", buildJsonObject { put("repo", repo) })["ramas"]?.jsonArray.orEmpty().map {
            val r = it.jsonObject
            Rama(r.texto("nombre").orEmpty(), r["actual"]?.jsonPrimitive?.booleanOrNull == true)
        }

    suspend fun cambiarRama(repo: String, nombre: String, crear: Boolean) {
        canal.llamar("git.cambiar_rama", buildJsonObject {
            put("repo", repo)
            put("nombre", nombre)
            put("crear", crear)
        })
    }

    suspend fun iniciar(repo: String) {
        canal.llamar("git.iniciar", buildJsonObject { put("repo", repo) })
    }

    /** Clona en [destino] (relativo a `~/proyectos`). Devuelve el id de la sesión con el progreso. */
    suspend fun clonar(url: String, destino: String, credenciales: Credenciales?): String =
        canal.llamar("git.clonar", buildJsonObject {
            put("url", url)
            put("destino", destino)
            credenciales(credenciales)
        }).texto("sesion_id").orEmpty()

    suspend fun push(repo: String, credenciales: Credenciales?): String = remoto("git.push", repo, credenciales)

    suspend fun pull(repo: String, credenciales: Credenciales?): String = remoto("git.pull", repo, credenciales)

    private suspend fun remoto(metodo: String, repo: String, credenciales: Credenciales?): String =
        canal.llamar(metodo, buildJsonObject {
            put("repo", repo)
            credenciales(credenciales)
        }).texto("sesion_id").orEmpty()

    private suspend fun conRutas(metodo: String, repo: String, rutas: List<String>) {
        canal.llamar(metodo, buildJsonObject {
            put("repo", repo)
            put("rutas", JsonArray(rutas.map(::JsonPrimitive)))
        })
    }

    private fun JsonObjectBuilder.credenciales(c: Credenciales?) {
        if (c == null) return
        put("credenciales", buildJsonObject {
            put("usuario", c.usuario)
            put("token", c.token)
        })
    }

    private fun JsonObject.texto(clave: String): String? = this[clave]?.jsonPrimitive?.contentOrNull
}
