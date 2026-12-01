package dev.colmenide.app.agente

import dev.colmenide.app.editor.simbolosSencillos
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** Una coincidencia de búsqueda ([linea] desde 1). */
data class Coincidencia(val ruta: String, val linea: Int, val texto: String)

/** Lo que encontró una búsqueda; [truncado] si el puente se cortó antes de mirarlo todo. */
data class BusquedaAgente(val coincidencias: List<Coincidencia>, val truncado: Boolean)

/** Lo que devuelve una herramienta: [texto] va al modelo; [paso] se enseña en el chat («Leyó main.py»). */
data class ResultadoHerramienta(val texto: String, val paso: String)

private const val MAX_LINEAS = 400
private const val MAX_CARACTERES = 40_000
private const val MAX_ENTRADAS = 200
private const val MAX_COINCIDENCIAS = 40
private const val MAX_LINEA = 2_000

private val JSON_ARGS = Json { ignoreUnknownKeys = true; isLenient = true }

private fun esquema(texto: String): JsonObject = Json.parseToJsonElement(texto).jsonObject

/**
 * Las herramientas de SOLO LECTURA del modo «Proyecto completo»: el modelo decide qué mirar, pero no puede
 * escribir nada (no existe ninguna herramienta que escriba). Las mismas exclusiones que al mencionar con @:
 * nunca se lee un secreto, un binario, una carpeta generada ni lo que ignora Git. Todo lo leído cuenta para
 * [presupuestoTokens]; al pasarse, se le dice al modelo que conteste con lo que ya tiene.
 */
class HerramientasProyecto(
    private val indice: List<String>,
    private val leer: suspend (String) -> String?,
    private val buscar: suspend (texto: String, ruta: String) -> BusquedaAgente?,
    private val git: ReglasGitignore?,
    private val presupuestoTokens: Int,
) {
    private val archivos = indice.toHashSet()

    var tokensUsados = 0
        private set

    private val _leidos = linkedSetOf<String>()

    /** Archivos que el modelo leyó (o de los que vio sus funciones). */
    val leidos: Set<String> get() = _leidos

    val definiciones: List<Herramienta> = listOf(
        Herramienta(
            "listar_carpeta",
            "Lista lo que hay en una carpeta del proyecto (subcarpetas con su número de archivos y archivos). Usa \"\" para la raíz.",
            esquema("""{"type":"object","properties":{"ruta":{"type":"string","description":"Carpeta relativa al proyecto; \"\" es la raíz"}},"required":["ruta"]}"""),
        ),
        Herramienta(
            "leer_archivo",
            "Lee un archivo de texto del proyecto con números de línea. Como mucho $MAX_LINEAS líneas por llamada: usa desde/hasta para leer por partes.",
            esquema("""{"type":"object","properties":{"ruta":{"type":"string"},"desde":{"type":"integer","description":"Primera línea (desde 1)"},"hasta":{"type":"integer","description":"Última línea, incluida"}},"required":["ruta"]}"""),
        ),
        Herramienta(
            "buscar_texto",
            "Busca un texto literal en los archivos del proyecto (o dentro de una carpeta) y da ruta:línea: texto.",
            esquema("""{"type":"object","properties":{"texto":{"type":"string"},"ruta":{"type":"string","description":"Carpeta donde buscar; vacío = todo el proyecto"}},"required":["texto"]}"""),
        ),
        Herramienta(
            "simbolos",
            "Lista las clases y funciones de un archivo con su línea, sin leerlo entero.",
            esquema("""{"type":"object","properties":{"ruta":{"type":"string"}},"required":["ruta"]}"""),
        ),
    )

    suspend fun ejecutar(llamada: LlamadaHerramienta): ResultadoHerramienta {
        val args = runCatching { JSON_ARGS.parseToJsonElement(llamada.argumentos.ifBlank { "{}" }).jsonObject }.getOrNull()
            ?: return ResultadoHerramienta("Argumentos no válidos: se esperaba un objeto JSON.", "Pidió algo con argumentos rotos")
        fun texto(clave: String) = (args[clave] as? JsonPrimitive)?.contentOrNull
        fun entero(clave: String) = (args[clave] as? JsonPrimitive)?.intOrNull
        val ruta = texto("ruta")
        if (ruta != null && !rutaValida(ruta)) {
            return ResultadoHerramienta("Ruta no válida: «$ruta». Usa rutas relativas al proyecto, con «/» y sin «..».", "Pidió una ruta no válida")
        }
        return when (llamada.nombre) {
            "listar_carpeta" -> listar(normalizar(texto("ruta").orEmpty()))
            "leer_archivo" -> texto("ruta")?.let { leerArchivo(normalizar(it), entero("desde"), entero("hasta")) }
                ?: ResultadoHerramienta("Argumentos no válidos: falta «ruta».", "Pidió leer sin decir qué")
            "buscar_texto" -> texto("texto")?.takeIf { it.isNotBlank() }?.let { buscarTexto(it, normalizar(texto("ruta").orEmpty())) }
                ?: ResultadoHerramienta("Argumentos no válidos: falta «texto».", "Pidió buscar sin decir qué")
            "simbolos" -> texto("ruta")?.let { simbolos(normalizar(it)) }
                ?: ResultadoHerramienta("Argumentos no válidos: falta «ruta».", "Pidió símbolos sin decir de qué")
            else -> ResultadoHerramienta("La herramienta «${llamada.nombre}» no existe. Solo hay: ${definiciones.joinToString { it.nombre }}.", "Pidió una herramienta que no existe")
        }
    }

    private fun normalizar(ruta: String) = ruta.trim().trim('/').removePrefix("./")

    /** Nada de salir del proyecto («..»), barras invertidas ni rutas absolutas de Windows. */
    private fun rutaValida(ruta: String) = '\\' !in ruta && ':' !in ruta && ruta.trim().split('/').none { it == ".." }

    private fun gastar(caracteres: Int): Boolean {
        val t = estimarTokens(caracteres)
        if (tokensUsados + t > presupuestoTokens) return false
        tokensUsados += t
        return true
    }

    private val limite = "Se alcanzó el límite de lectura de esta pregunta ($presupuestoTokens tokens). Contesta con lo que ya sabes."

    private fun listar(carpeta: String): ResultadoHerramienta {
        val prefijo = if (carpeta.isEmpty()) "" else "$carpeta/"
        val nombre = if (carpeta.isEmpty()) "la raíz del proyecto" else "$carpeta/"
        val dentro = indice.filter { it.startsWith(prefijo) && Exclusiones.motivo(it, null) != MotivoExclusion.CARPETA }
        if (dentro.isEmpty()) return ResultadoHerramienta("No existe la carpeta «$carpeta» (o está vacía).", "Buscó la carpeta $nombre")
        val sub = sortedMapOf<String, Int>()
        val sueltos = mutableListOf<String>()
        for (r in dentro) {
            val resto = r.removePrefix(prefijo)
            if ('/' in resto) sub.merge(resto.substringBefore('/'), 1, Int::plus) else sueltos += resto
        }
        val lineas = sub.map { (d, n) -> "$d/ ($n ${if (n == 1) "archivo" else "archivos"})" } +
            sueltos.sorted().map { f ->
                when (Exclusiones.motivo(prefijo + f, git)) {
                    MotivoExclusion.SECRETO -> "$f (secreto: no se puede leer)"
                    MotivoExclusion.BINARIO -> "$f (binario)"
                    MotivoExclusion.GITIGNORE -> "$f (ignorado por git)"
                    else -> f
                }
            }
        val salida = lineas.take(MAX_ENTRADAS).joinToString("\n") + if (lineas.size > MAX_ENTRADAS) "\n… y ${lineas.size - MAX_ENTRADAS} más" else ""
        if (!gastar(salida.length)) return ResultadoHerramienta(limite, "Llegó al límite de lectura")
        return ResultadoHerramienta(salida, "Listó $nombre")
    }

    /** `null` si se puede leer; si no, el motivo para el modelo. */
    private fun prohibido(ruta: String): String? {
        if (ruta !in archivos || ruta.split('/').any { it == ".." }) return "No existe el archivo «$ruta» en el proyecto."
        return Exclusiones.motivo(ruta, git)?.let { "No se puede leer «$ruta»: ${it.texto}." }
    }

    private suspend fun leerArchivo(ruta: String, desde: Int?, hasta: Int?): ResultadoHerramienta {
        prohibido(ruta)?.let { return ResultadoHerramienta(it, "No pudo leer $ruta") }
        val contenido = leer(ruta) ?: return ResultadoHerramienta("No se pudo leer «$ruta» (¿el puente no responde?).", "No pudo leer $ruta")
        val lineas = contenido.split("\n")
        val ini = (desde ?: 1).coerceIn(1, maxOf(1, lineas.size))
        var fin = (hasta ?: (ini + MAX_LINEAS - 1)).coerceIn(ini, lineas.size)
        if (fin - ini + 1 > MAX_LINEAS) fin = ini + MAX_LINEAS - 1
        val restante = (presupuestoTokens - tokensUsados) * 4 - 200 // margen para el aviso final
        val tope = minOf(MAX_CARACTERES, restante)
        val sb = StringBuilder()
        var ultima = ini - 1
        for (n in ini..fin) {
            val original = lineas[n - 1]
            val contenido = if (original.length > MAX_LINEA) original.take(MAX_LINEA) + " … (línea recortada: tenía ${original.length} caracteres)" else original
            val l = "$n| $contenido\n"
            if (sb.length + l.length > tope) break
            sb.append(l)
            ultima = n
        }
        if (ultima < ini) return ResultadoHerramienta(limite, "Llegó al límite de lectura")
        val porPresupuesto = tope < MAX_CARACTERES && ultima < fin
        if (ultima < lineas.size) sb.append("… (sigue: líneas ${ultima + 1}–${lineas.size}; pide más con desde=${ultima + 1})")
        if (porPresupuesto) sb.append("\n").append(limite)
        tokensUsados += estimarTokens(sb.length)
        _leidos += ruta
        val rango = if (desde != null || hasta != null || ultima < lineas.size) " (líneas $ini–$ultima)" else ""
        return ResultadoHerramienta(sb.toString(), "Leyó $ruta$rango")
    }

    private suspend fun buscarTexto(texto: String, carpeta: String): ResultadoHerramienta {
        val busqueda = buscar(texto, carpeta) ?: return ResultadoHerramienta("No se pudo buscar (¿el puente no responde?).", "No pudo buscar «$texto»")
        val validas = busqueda.coincidencias.filter { it.ruta in archivos && Exclusiones.motivo(it.ruta, git) == null }
        val lineas = validas.take(MAX_COINCIDENCIAS).map { "${it.ruta}:${it.linea}: ${it.texto.trim().take(200)}" }
        val corte = if (busqueda.truncado) "\n(La búsqueda se cortó antes de mirarlo todo: puede haber más. Busca dentro de una carpeta concreta.)" else ""
        val salida = (if (lineas.isEmpty()) "Sin resultados para «$texto»." else lineas.joinToString("\n") +
            if (validas.size > MAX_COINCIDENCIAS) "\n… y ${validas.size - MAX_COINCIDENCIAS} más (afina la búsqueda)" else "") + corte
        if (!gastar(salida.length)) return ResultadoHerramienta(limite, "Llegó al límite de lectura")
        val n = validas.size
        return ResultadoHerramienta(salida, "Buscó «$texto»: $n ${if (n == 1) "resultado" else "resultados"}")
    }

    private suspend fun simbolos(ruta: String): ResultadoHerramienta {
        prohibido(ruta)?.let { return ResultadoHerramienta(it, "No pudo ver $ruta") }
        val contenido = leer(ruta) ?: return ResultadoHerramienta("No se pudo leer «$ruta».", "No pudo ver $ruta")
        val lista = simbolosSencillos(contenido, ruta.substringAfterLast('.', ""))
        val salida = if (lista.isEmpty()) "No se encontraron clases ni funciones en «$ruta»." else
            lista.joinToString("\n") { s -> "  ".repeat(s.nivel) + "línea ${s.linea + 1}: ${s.tipo} ${s.nombre}" }
        if (!gastar(salida.length)) return ResultadoHerramienta(limite, "Llegó al límite de lectura")
        _leidos += ruta
        return ResultadoHerramienta(salida, "Vio las funciones y clases de $ruta")
    }
}

private val ARCHIVOS_CLAVE = listOf("README.md", "README.rst", "README.txt", "README", "pyproject.toml", "package.json", "requirements.txt", "Cargo.toml", "CMakeLists.txt")

/**
 * Un mapa corto del proyecto para empezar: carpetas con cuántos archivos tienen, los archivos de la raíz y
 * el principio del README y de la configuración. Sin secretos ni carpetas generadas.
 */
suspend fun mapaProyecto(indice: List<String>, leer: suspend (String) -> String?): String {
    val visibles = indice.filter { Exclusiones.motivo(it, null) == null || Exclusiones.motivo(it, null) == MotivoExclusion.BINARIO }
    val sb = StringBuilder("Proyecto con ${visibles.size} archivos.\n")
    val raiz = visibles.filter { '/' !in it }.sorted()
    val carpetas = sortedMapOf<String, Int>()
    visibles.filter { '/' in it }.forEach { r ->
        val partes = r.split('/')
        carpetas.merge(partes[0] + "/", 1, Int::plus)
        if (partes.size > 2) carpetas.merge(partes[0] + "/" + partes[1] + "/", 1, Int::plus)
    }
    carpetas.entries.take(80).forEach { (c, n) -> sb.append(if (c.count { it == '/' } > 1) "  " else "").append("$c ($n)\n") }
    raiz.take(60).forEach { sb.append(it).append('\n') }
    for (nombre in ARCHIVOS_CLAVE) {
        if (nombre !in raiz) continue
        val texto = runCatching { leer(nombre) }.getOrNull() ?: continue
        sb.append("\n--- $nombre (principio) ---\n").append(texto.lines().take(40).joinToString("\n").take(3_000)).append('\n')
    }
    return sb.toString()
}
