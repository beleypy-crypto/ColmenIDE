package dev.colmenide.app.lenguajes

import dev.colmenide.app.puente.CanalPuente
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Un lenguaje del gestor (§6.5): sus paquetes de Termux y si está instalado. */
data class Lenguaje(
    val id: String,
    val nombre: String,
    val paquetes: List<String>,
    val instalado: Boolean,
    val version: String?,
    val tamanoKib: Long,
    val aproximadoMb: Int,
) {
    /** Python no se puede quitar: el puente corre sobre él. */
    val quitable: Boolean get() = id != "python"
}

private val NOMBRES = mapOf(
    "python" to "Python",
    "ayuda-python" to "Ayuda para Python",
    "javascript" to "JavaScript",
    "java" to "Java",
    "cpp" to "C++",
    "rust" to "Rust",
)
private val APROXIMADO_MB =
    mapOf("python" to 100, "ayuda-python" to 80, "javascript" to 80, "java" to 450, "cpp" to 350, "rust" to 600)
private val ORDEN = listOf("python", "ayuda-python", "javascript", "java", "cpp", "rust")

/** Qué aporta cada entrada que no es un lenguaje (se muestra en su tarjeta). */
val DESCRIPCIONES = mapOf(
    "ayuda-python" to "Sugerencias de código y paquetes (Pyrefly), errores, arreglos y formato (Ruff). No necesita Node.",
)

/** Lenguajes a través del puente (`paquetes.*`). */
class Lenguajes(private val canal: CanalPuente) {

    suspend fun catalogo(): List<Lenguaje> =
        canal.llamar("paquetes.catalogo")["lenguajes"]!!.jsonArray.map {
            val l = it.jsonObject
            val id = l["id"]!!.jsonPrimitive.content
            Lenguaje(
                id = id,
                nombre = NOMBRES[id] ?: id,
                paquetes = l["paquetes"]?.jsonArray?.mapNotNull { p -> p.jsonPrimitive.contentOrNull }.orEmpty(),
                instalado = l["instalado"]?.jsonPrimitive?.booleanOrNull == true,
                version = l["version"]?.jsonPrimitive?.contentOrNull,
                tamanoKib = l["tamano_kib"]?.jsonPrimitive?.longOrNull ?: 0,
                aproximadoMb = APROXIMADO_MB[id] ?: 100,
            )
        }.sortedBy { ORDEN.indexOf(it.id).let { i -> if (i < 0) ORDEN.size else i } }

    /** Instala con `pkg` y devuelve el id de la sesión con la salida. */
    suspend fun instalar(id: String): String = operar("paquetes.instalar", id)

    /** Quita con `pkg`; `REQUERIDO_POR_PUENTE` para Python. */
    suspend fun quitar(id: String): String = operar("paquetes.quitar", id)

    private suspend fun operar(metodo: String, id: String): String =
        canal.llamar(metodo, buildJsonObject { put("lenguaje", id) })["sesion_id"]!!.jsonPrimitive.content
}
