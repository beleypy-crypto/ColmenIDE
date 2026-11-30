package dev.colmenide.app.agente

import android.content.Context
import dev.colmenide.app.editor.LenguajeArchivo
import dev.colmenide.app.editor.RegistroTextMate
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.time.Duration

/** Un trozo de una línea de código con su color (`null` = el color normal del texto). */
data class TrozoCodigo(val texto: String, val color: Int? = null, val negrita: Boolean = false, val cursiva: Boolean = false)

/** Un tramo de una línea con los alcances TextMate que le tocan (del más general al más concreto). */
data class Token(val inicio: Int, val fin: Int, val alcances: List<String>)

interface Tokenizador {
    /** Los tramos de cada línea, o `null` si no hay gramática para [lenguaje]. */
    fun lineas(codigo: String, lenguaje: String?): List<List<Token>>?
}

data class EstiloToken(val color: Int?, val negrita: Boolean, val cursiva: Boolean)

/**
 * Colores del código sacados de un tema TextMate (el mismo archivo que usa el editor), para que los
 * bloques de código del chat se vean igual que el resto del código. Se elige la regla más específica.
 */
class TemaCodigo private constructor(
    val primerPlano: Int,
    val fondo: Int?,
    private val reglas: List<Regla>,
) {
    private class Regla(val partes: List<String>, val estilo: EstiloToken)

    val cantidadReglas: Int get() = reglas.size

    /** El estilo para un tramo con estos alcances (el último es el más concreto), o `null` si ninguna regla aplica. */
    fun estiloPara(alcances: List<String>): EstiloToken? {
        var mejor: EstiloToken? = null
        var mejorPuntos = -1L
        for (r in reglas) {
            val puntos = puntuar(r.partes, alcances)
            if (puntos >= 0 && puntos >= mejorPuntos) { // en empate gana la regla posterior, como en VS Code
                mejorPuntos = puntos
                mejor = r.estilo
            }
        }
        return mejor
    }

    private fun coincide(selector: String, alcance: String) =
        alcance == selector || (alcance.startsWith(selector) && alcance[selector.length] == '.')

    /** -1 si no aplica; si no, más alto = más específico (primero el alcance más profundo, luego el selector más largo). */
    private fun puntuar(partes: List<String>, alcances: List<String>): Long {
        var i = alcances.size - 1
        val ultima = partes.last()
        while (i >= 0 && !coincide(ultima, alcances[i])) i--
        if (i < 0) return -1
        var restantes = partes.size - 2
        var j = i - 1
        while (restantes >= 0 && j >= 0) {
            if (coincide(partes[restantes], alcances[j])) restantes--
            j--
        }
        if (restantes >= 0) return -1
        return i * 1_000_000L + ultima.length * 100L + partes.size
    }

    companion object {
        private val json = Json { isLenient = true; ignoreUnknownKeys = true }
        private const val BLANCO = 0xFFD4D4D4.toInt()

        fun desdeJson(texto: String): TemaCodigo {
            val raiz = runCatching { json.parseToJsonElement(texto) as? JsonObject }.getOrNull()
                ?: return TemaCodigo(BLANCO, null, emptyList())
            val colores = raiz["colors"] as? JsonObject
            val primer = color(colores?.get("editor.foreground")) ?: BLANCO
            val fondo = color(colores?.get("editor.background"))
            val reglas = mutableListOf<Regla>()
            (raiz["tokenColors"] as? JsonArray)?.forEach { e ->
                val o = runCatching { e.jsonObject }.getOrNull() ?: return@forEach
                val ajustes = o["settings"] as? JsonObject ?: return@forEach
                val col = color(ajustes["foreground"])
                val estilo = (ajustes["fontStyle"] as? JsonPrimitive)?.contentOrNull.orEmpty().split(' ')
                val negrita = "bold" in estilo
                val cursiva = "italic" in estilo
                if (col == null && !negrita && !cursiva) return@forEach
                val selectores = when (val s = o["scope"]) {
                    is JsonPrimitive -> s.contentOrNull?.split(',').orEmpty()
                    is JsonArray -> s.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.flatMap { it.split(',') }
                    else -> emptyList()
                }
                selectores.map { it.trim() }.filter { it.isNotEmpty() }.forEach { sel ->
                    val partes = sel.substringBefore(" -").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    if (partes.isNotEmpty()) reglas += Regla(partes, EstiloToken(col, negrita, cursiva))
                }
            }
            return TemaCodigo(primer, fondo, reglas)
        }

        private fun color(e: Any?): Int? {
            val t = (e as? JsonPrimitive)?.contentOrNull?.trim() ?: return null
            if (!t.startsWith("#")) return null
            val h = t.drop(1)
            if (!h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
            return when (h.length) {
                3 -> ("FF" + h.map { "$it$it" }.joinToString("")).toLong(16).toInt()
                6 -> ("FF$h").toLong(16).toInt()
                8 -> (h.substring(6) + h.substring(0, 6)).toLong(16).toInt()
                else -> null
            }
        }
    }
}

private val ALIAS = mapOf(
    "python" to "py", "python3" to "py", "py" to "py", "py3" to "py",
    "javascript" to "js", "js" to "js", "node" to "js", "mjs" to "js",
    "jsx" to "jsx", "typescript" to "ts", "ts" to "ts", "tsx" to "tsx",
    "java" to "java", "c" to "c", "h" to "c",
    "cpp" to "cpp", "c++" to "cpp", "cc" to "cpp", "cxx" to "cpp", "hpp" to "cpp",
    "rust" to "rs", "rs" to "rs",
    "html" to "html", "css" to "css", "scss" to "scss",
    "json" to "json", "jsonc" to "jsonc",
    "markdown" to "md", "md" to "md",
    "bash" to "sh", "sh" to "sh", "shell" to "sh", "zsh" to "sh", "console" to "sh", "shellscript" to "sh",
    "toml" to "toml", "yaml" to "yaml", "yml" to "yml",
    "xml" to "xml", "svg" to "xml", "sql" to "sql", "ini" to "ini",
    "diff" to "diff", "patch" to "diff", "makefile" to "mk", "make" to "mk", "cmake" to "cmake", "dotenv" to "env",
)

/** El `scopeName` de la gramática para el nombre de lenguaje que pone el modelo tras ``` (o `null`). */
fun alcanceDeLenguaje(nombre: String?): String? {
    val n = nombre?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c == '+' || c == '#' || c == '-' || c == '_' } } ?: return null
    val ext = ALIAS[n] ?: return null
    return LenguajeArchivo.alcance("x.$ext")
}

private const val MAX_LINEAS = 3000
private const val MAX_LARGO_LINEA = 3000

private val SIN_ESTILO = null

/**
 * Parte [codigo] en líneas de trozos con color. Sin gramática (o si algo falla) devuelve el texto plano por líneas.
 * El texto que sale siempre es exactamente el que entró.
 */
fun resaltarCodigo(codigo: String, lenguaje: String?, tokenizador: Tokenizador, tema: TemaCodigo): List<List<TrozoCodigo>> {
    val lineas = codigo.split("\n")
    val tokens = runCatching { tokenizador.lineas(codigo, lenguaje) }.getOrNull()
    return lineas.mapIndexed { n, linea ->
        val tk = tokens?.getOrNull(n)
        if (tk == null || linea.isEmpty()) return@mapIndexed if (linea.isEmpty()) emptyList() else listOf(TrozoCodigo(linea))
        val trozos = mutableListOf<TrozoCodigo>()
        var cursor = 0
        for (t in tk) {
            val ini = t.inicio.coerceIn(cursor, linea.length)
            val fin = t.fin.coerceIn(ini, linea.length)
            if (ini > cursor) trozos += TrozoCodigo(linea.substring(cursor, ini))
            if (fin > ini) {
                val e = tema.estiloPara(t.alcances) ?: SIN_ESTILO
                trozos += TrozoCodigo(linea.substring(ini, fin), e?.color, e?.negrita ?: false, e?.cursiva ?: false)
            }
            cursor = maxOf(cursor, fin)
        }
        if (cursor < linea.length) trozos += TrozoCodigo(linea.substring(cursor))
        unir(trozos)
    }
}

/** Junta los trozos seguidos que tienen el mismo estilo (menos trozos que pintar). */
private fun unir(trozos: List<TrozoCodigo>): List<TrozoCodigo> {
    val salida = mutableListOf<TrozoCodigo>()
    for (t in trozos) {
        val u = salida.lastOrNull()
        if (u != null && u.color == t.color && u.negrita == t.negrita && u.cursiva == t.cursiva) salida[salida.lastIndex] = u.copy(texto = u.texto + t.texto)
        else salida += t
    }
    return salida
}

/** Tokeniza con las gramáticas TextMate que ya usa el editor (Sora/tm4e). */
class TokenizadorTextMate(private val contexto: Context) : Tokenizador {
    // Una sola tokenización a la vez: así no se acumulan en el grupo de hilos cuando llegan trozos rápido.
    @Synchronized
    override fun lineas(codigo: String, lenguaje: String?): List<List<Token>>? {
        val alcance = alcanceDeLenguaje(lenguaje) ?: return null
        RegistroTextMate.asegurar(contexto)
        val gramatica = runCatching { GrammarRegistry.getInstance().findGrammar(alcance) }.getOrNull() ?: return null
        var pila: org.eclipse.tm4e.core.grammar.IStateStack? = null
        val salida = mutableListOf<List<Token>>()
        val lineas = codigo.split("\n")
        for ((n, linea) in lineas.withIndex()) {
            if (n >= MAX_LINEAS || linea.length > MAX_LARGO_LINEA) {
                salida += emptyList<Token>()
                continue
            }
            val r = runCatching { gramatica.tokenizeLine(linea, pila, Duration.ofMillis(200)) }.getOrNull()
            if (r == null) {
                salida += emptyList<Token>()
                continue
            }
            pila = r.ruleStack
            salida += r.tokens.map { Token(it.startIndex, it.endIndex, it.scopes) }
        }
        return salida
    }
}

/** Los temas de código ya leídos de los assets (son archivos de unos 20 KB; se leen una vez). */
object TemasCodigo {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, TemaCodigo>()

    fun de(contexto: Context, id: String): TemaCodigo = cache.getOrPut(id) {
        runCatching {
            contexto.applicationContext.assets.open("textmate/themes/$id.json").use { TemaCodigo.desdeJson(it.readBytes().toString(Charsets.UTF_8)) }
        }.getOrElse { TemaCodigo.desdeJson("{}") }
    }
}
