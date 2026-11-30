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

/** Un complemento del editor para un lenguaje (Pyright, Ruff…). */
data class Complemento(
    val id: String,
    val nombre: String,
    val descripcion: String,
    val instalado: Boolean,
    val version: String?,
    val aproximadoMb: Int,
)

/** El resultado de comprobar una pieza de la ayuda de Python (Node, uv, Pyright…). */
data class Comprobacion(val id: String, val nombre: String, val ok: Boolean, val detalle: String)

/** El informe de [comprobaciones] en texto, para copiarlo y pegarlo al contar un problema. */
fun informeDeDiagnostico(comprobaciones: List<Comprobacion>, versionApp: String, versionPuente: String?): String =
    (listOf("ColmenIDE $versionApp" + (versionPuente?.let { " · puente $it" } ?: "")) +
        comprobaciones.map { (if (it.ok) "✓ " else "✗ ") + "${it.nombre}: ${it.detalle}" }).joinToString("\n")

/** Un lenguaje del gestor (§6.5): sus paquetes de Termux, si está instalado y sus complementos. */
data class Lenguaje(
    val id: String,
    val nombre: String,
    val paquetes: List<String>,
    val instalado: Boolean,
    val version: String?,
    val tamanoKib: Long,
    val aproximadoMb: Int,
    val complementos: List<Complemento> = emptyList(),
) {
    /** Python no se puede quitar: el puente corre sobre él. */
    val quitable: Boolean get() = id != "python"
}

private val NOMBRES = mapOf(
    "python" to "Python",
    "javascript" to "JavaScript",
    "java" to "Java",
    "cpp" to "C++",
    "rust" to "Rust",
)
private val APROXIMADO_MB = mapOf("python" to 100, "javascript" to 80, "java" to 450, "cpp" to 350, "rust" to 600)
private val ORDEN = listOf("python", "javascript", "java", "cpp", "rust")

private data class InfoComplemento(val nombre: String, val descripcion: String, val aproximadoMb: Int)

private val COMPLEMENTOS = mapOf(
    "pyright" to InfoComplemento(
        "Pyright",
        "El estándar de Python (el mismo motor que VS Code): sugerencias con imports automáticos, tipos, " +
            "ayuda de parámetros, renombrar, buscar usos y revisar todo el proyecto. Se instala con uv y usa Node.",
        90,
    ),
    "ruff" to InfoComplemento("Ruff", "Errores de estilo, arreglos automáticos, formato y orden de imports.", 25),
    "pyrefly" to InfoComplemento("Pyrefly", "Alternativa ligera a Pyright para los tipos (no necesita Node).", 30),
)

/** Nombre para mostrar de un lenguaje o complemento. */
fun nombreDe(id: String): String = NOMBRES[id] ?: COMPLEMENTOS[id]?.nombre ?: id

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
                complementos = l["complementos"]?.jsonArray.orEmpty().map { c ->
                    val o = c.jsonObject
                    val cid = o["id"]!!.jsonPrimitive.content
                    val info = COMPLEMENTOS[cid]
                    Complemento(
                        id = cid,
                        nombre = info?.nombre ?: cid,
                        descripcion = info?.descripcion.orEmpty(),
                        instalado = o["instalado"]?.jsonPrimitive?.booleanOrNull == true,
                        version = o["version"]?.jsonPrimitive?.contentOrNull,
                        aproximadoMb = info?.aproximadoMb ?: 30,
                    )
                },
            )
        }.sortedBy { ORDEN.indexOf(it.id).let { i -> if (i < 0) ORDEN.size else i } }

    /** Instala con `pkg` y devuelve el id de la sesión con la salida. */
    suspend fun instalar(id: String): String = operar("paquetes.instalar", id)

    /** Quita con `pkg`; `REQUERIDO_POR_PUENTE` para Python. */
    suspend fun quitar(id: String): String = operar("paquetes.quitar", id)

    /** Comprueba Node, uv, Pyright, Ruff y Pyrefly en Termux (con la versión de cada uno o qué instalar). */
    suspend fun diagnostico(): List<Comprobacion> =
        canal.llamar("paquetes.diagnostico")["comprobaciones"]!!.jsonArray.map {
            val o = it.jsonObject
            Comprobacion(
                id = o["id"]!!.jsonPrimitive.content,
                nombre = o["nombre"]!!.jsonPrimitive.content,
                ok = o["ok"]?.jsonPrimitive?.booleanOrNull == true,
                detalle = o["detalle"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            )
        }

    /** Instala un complemento (Pyright con uv; Ruff y Pyrefly con `pkg`). */
    suspend fun instalarComplemento(id: String): String = operar("paquetes.instalar", id, "complemento")

    suspend fun quitarComplemento(id: String): String = operar("paquetes.quitar", id, "complemento")

    private suspend fun operar(metodo: String, id: String, clave: String = "lenguaje"): String =
        canal.llamar(metodo, buildJsonObject { put(clave, id) })["sesion_id"]!!.jsonPrimitive.content
}
