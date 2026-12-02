package dev.colmenide.app.comunidad

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** La última versión publicada en GitHub: su número, su página y (si está) el APK. */
data class VersionPublicada(val version: String, val pagina: String, val apk: String?)

/** La API pública de GitHub (sin cuenta ni datos del usuario). */
const val URL_ULTIMA_VERSION = "https://api.github.com/repos/beleypy-crypto/ColmenIDE/releases/latest"
const val URL_VERSIONES = "https://github.com/beleypy-crypto/ColmenIDE/releases/latest"
private const val UN_DIA_MS = 24L * 60 * 60 * 1000

private val JSON = Json { ignoreUnknownKeys = true; isLenient = true }

private fun partes(v: String): List<Int> =
    v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        .split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

/** Compara «1.9.0» con «2.0.0» número a número (no alfabéticamente); «-beta» cuenta como anterior. */
fun compararVersiones(a: String, b: String): Int {
    val x = partes(a)
    val y = partes(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
        if (c != 0) return c
    }
    val previaA = '-' in a
    val previaB = '-' in b
    return when {
        previaA && !previaB -> -1
        !previaA && previaB -> 1
        else -> 0
    }
}

/** Lee la respuesta de `releases/latest`; `null` si no es válida o es un borrador o una prueba. */
fun leerVersionPublicada(json: String): VersionPublicada? {
    val o = runCatching { JSON.parseToJsonElement(json).jsonObject }.getOrNull() ?: return null
    if ((o["draft"] as? JsonPrimitive)?.booleanOrNull == true || (o["prerelease"] as? JsonPrimitive)?.booleanOrNull == true) return null
    val etiqueta = (o["tag_name"] as? JsonPrimitive)?.contentOrNull ?: return null
    val pagina = (o["html_url"] as? JsonPrimitive)?.contentOrNull ?: URL_VERSIONES
    val apk = (o["assets"] as? JsonArray)?.mapNotNull { it as? JsonObject }
        ?.firstOrNull { (it["name"] as? JsonPrimitive)?.contentOrNull?.endsWith(".apk") == true }
        ?.let { (it["browser_download_url"] as? JsonPrimitive)?.contentOrNull }
    return VersionPublicada(etiqueta.removePrefix("v"), pagina, apk)
}

/** Si [publicada] es más nueva que la instalada. */
fun hayNovedad(instalada: String, publicada: VersionPublicada?): Boolean =
    publicada != null && compararVersiones(publicada.version, instalada) > 0

/** Se pregunta a GitHub como mucho una vez al día (o si el reloj del teléfono fue hacia atrás). */
fun tocaComprobar(ultima: Long?, ahora: Long): Boolean = ultima == null || ahora < ultima || ahora - ultima >= UN_DIA_MS

/** Cómo fue una comprobación. */
enum class ResultadoComprobacion { NOVEDAD, AL_DIA, SIN_CONEXION, NO_TOCA }

/**
 * Pregunta a GitHub si hay una versión nueva (con [descargar], que devuelve el JSON o `null` sin conexión).
 * Por su cuenta solo pregunta una vez al día; «Ahora no» no vuelve a avisar de esa misma versión.
 * No envía ningún dato del usuario: es una consulta pública a la API de GitHub.
 */
class ComprobadorVersiones(
    private val almacen: dev.colmenide.app.Almacen,
    private val instalada: String,
    private val reloj: () -> Long = System::currentTimeMillis,
    private val descargar: suspend () -> String?,
) {
    private val _novedad = kotlinx.coroutines.flow.MutableStateFlow<VersionPublicada?>(null)
    /** La versión nueva de la que avisar, o `null`. */
    val novedad: kotlinx.coroutines.flow.StateFlow<VersionPublicada?> = _novedad

    suspend fun comprobar(forzar: Boolean = false): ResultadoComprobacion {
        val ahora = reloj()
        if (!forzar && !tocaComprobar(almacen.leer(CLAVE_ULTIMA)?.toLongOrNull(), ahora)) return ResultadoComprobacion.NO_TOCA
        val json = runCatching { descargar() }.getOrNull() ?: return ResultadoComprobacion.SIN_CONEXION
        almacen.escribir(CLAVE_ULTIMA, ahora.toString())
        val v = leerVersionPublicada(json)
        if (!hayNovedad(instalada, v)) {
            _novedad.value = null
            return ResultadoComprobacion.AL_DIA
        }
        // Buscando a mano se enseña aunque se hubiera dicho «Ahora no».
        _novedad.value = v.takeIf { forzar || it?.version != almacen.leer(CLAVE_DESCARTADA) }
        return ResultadoComprobacion.NOVEDAD
    }

    /** «Ahora no»: no se vuelve a avisar de esta versión (sí de la siguiente). */
    fun ahoraNo() {
        _novedad.value?.let { almacen.escribir(CLAVE_DESCARTADA, it.version) }
        _novedad.value = null
    }

    private companion object {
        const val CLAVE_ULTIMA = "actualizacion_ultima"
        const val CLAVE_DESCARTADA = "actualizacion_descartada"
    }
}
