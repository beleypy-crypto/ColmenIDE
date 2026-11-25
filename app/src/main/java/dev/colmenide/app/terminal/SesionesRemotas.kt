package dev.colmenide.app.terminal

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.Evento
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64

enum class TipoSesion { TERMINAL, PROCESO }

data class InfoSesion(
    val id: String,
    val tipo: TipoSesion,
    val comando: String?,
    val cwd: String,
    val viva: Boolean,
    val codigoSalida: Int?,
    val urls: List<String>,
)

/** Lo que devuelve `sesiones.adjuntar`: la salida guardada por el puente y el estado. */
class Adjunto(val historial: ByteArray, val viva: Boolean, val codigoSalida: Int?, val urls: List<String>)

sealed interface EventoSesion {
    val id: String

    class Salida(override val id: String, val datos: ByteArray) : EventoSesion
    data class Terminada(override val id: String, val codigo: Int) : EventoSesion
    data class Url(override val id: String, val url: String) : EventoSesion
    /** Se perdió salida: hay que volver a llamar a `adjuntar`. */
    data class Desincronizada(override val id: String) : EventoSesion
}

/** Terminales y procesos del puente (`sesiones.*`). Las sesiones viven en Termux, no en la app. */
class SesionesRemotas(private val canal: CanalPuente) {

    val eventos: Flow<EventoSesion> = canal.eventos.mapNotNull(::traducir)

    /** [activarVenv]: en una terminal, activa el `.venv` de [cwd] si existe. */
    suspend fun abrir(
        tipo: TipoSesion,
        cwd: String,
        comando: String? = null,
        columnas: Int = 80,
        filas: Int = 24,
        activarVenv: Boolean = false,
    ): String =
        canal.llamar("sesiones.abrir", buildJsonObject {
            put("tipo", if (tipo == TipoSesion.TERMINAL) "terminal" else "proceso")
            put("cwd", cwd)
            if (comando != null) put("comando", comando)
            if (activarVenv) put("activar_venv", true)
            put("columnas", columnas.coerceIn(1, 10000))
            put("filas", filas.coerceIn(1, 10000))
        }).texto("sesion_id")

    suspend fun adjuntar(id: String): Adjunto {
        val r = canal.llamar("sesiones.adjuntar", buildJsonObject { put("sesion_id", id) })
        return Adjunto(
            historial = Base64.getDecoder().decode(r.texto("historial_b64")),
            viva = r["viva"]?.jsonPrimitive?.booleanOrNull ?: false,
            codigoSalida = r["codigo_salida"]?.jsonPrimitive?.intOrNull,
            urls = r["urls"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
        )
    }

    suspend fun escribir(id: String, datos: ByteArray) {
        canal.llamar("sesiones.escribir", buildJsonObject {
            put("sesion_id", id)
            put("datos_b64", Base64.getEncoder().encodeToString(datos))
        })
    }

    suspend fun redimensionar(id: String, columnas: Int, filas: Int) {
        canal.llamar("sesiones.redimensionar", buildJsonObject {
            put("sesion_id", id)
            put("columnas", columnas.coerceIn(1, 10000))
            put("filas", filas.coerceIn(1, 10000))
        })
    }

    /** [senal] es `INT`, `TERM` o `KILL`. */
    suspend fun senal(id: String, senal: String) {
        canal.llamar("sesiones.senal", buildJsonObject {
            put("sesion_id", id)
            put("senal", senal)
        })
    }

    suspend fun cerrar(id: String) {
        canal.llamar("sesiones.cerrar", buildJsonObject { put("sesion_id", id) })
    }

    suspend fun listar(): List<InfoSesion> =
        canal.llamar("sesiones.listar")["sesiones"]!!.jsonArray.map {
            val s = it.jsonObject
            InfoSesion(
                id = s.texto("sesion_id"),
                tipo = if (s.texto("tipo") == "terminal") TipoSesion.TERMINAL else TipoSesion.PROCESO,
                comando = s["comando"]?.jsonPrimitive?.contentOrNull,
                cwd = s["cwd"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                viva = s["viva"]?.jsonPrimitive?.booleanOrNull ?: false,
                codigoSalida = s["codigo_salida"]?.jsonPrimitive?.intOrNull,
                urls = s["urls"]?.jsonArray?.mapNotNull { u -> u.jsonPrimitive.contentOrNull }.orEmpty(),
            )
        }

    private fun traducir(e: Evento): EventoSesion? {
        if (!e.nombre.startsWith("sesion.")) return null
        val id = e.params["sesion_id"]?.jsonPrimitive?.contentOrNull ?: return null
        return when (e.nombre) {
            "sesion.salida" -> e.params["datos_b64"]?.jsonPrimitive?.contentOrNull
                ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
                ?.let { EventoSesion.Salida(id, it) }
            "sesion.terminada" -> EventoSesion.Terminada(id, e.params["codigo_salida"]?.jsonPrimitive?.intOrNull ?: -1)
            "sesion.url" -> e.params["url"]?.jsonPrimitive?.contentOrNull?.let { EventoSesion.Url(id, it) }
            "sesion.desincronizada" -> EventoSesion.Desincronizada(id)
            else -> null
        }
    }

    private fun JsonObject.texto(clave: String): String = this[clave]!!.jsonPrimitive.content
}
