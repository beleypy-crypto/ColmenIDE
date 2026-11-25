package dev.colmenide.app.editor

import android.os.Bundle
import dev.colmenide.app.lsp.Sugerencia
import dev.colmenide.app.lsp.TipoSugerencia
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.lang.completion.CompletionCancelledException
import io.github.rosemoe.sora.lang.completion.CompletionHelper
import io.github.rosemoe.sora.lang.completion.CompletionItem
import io.github.rosemoe.sora.lang.completion.CompletionItemKind
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.text.ContentReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async

private const val MAXIMO = 100

/**
 * Sugerencias que de verdad encajan con [prefijo]: primero las que empiezan por él, luego las que
 * lo contienen (sin distinguir mayúsculas), cada grupo en el orden del servidor. Como mucho [maximo].
 */
fun filtrar(lista: List<Sugerencia>, prefijo: String, maximo: Int = MAXIMO): List<Sugerencia> {
    val ordenadas = lista.sortedBy { it.orden }
    if (prefijo.isEmpty()) return ordenadas.take(maximo)
    val empiezan = ordenadas.filter { it.filtro.startsWith(prefijo, ignoreCase = true) }
    val contienen = ordenadas.filter { !it.filtro.startsWith(prefijo, ignoreCase = true) && it.filtro.contains(prefijo, ignoreCase = true) }
    return (empiezan + contienen).take(maximo)
}

private fun esIdentificador(c: Char) = c == '_' || Character.isLetterOrDigit(c)

private val CONTEXTO_IMPORT = Regex("""^\s*(from\s+[\w.]+\s+import\s+([\w\s]*,\s*)?|import\s+([\w.\s]*,\s*)?)$""")

/** Si [antes] (la línea hasta el cursor) es el sitio de un nombre tras `import ` o `from x import `. */
fun esContextoDeImport(antes: String): Boolean = CONTEXTO_IMPORT.matches(antes)

/** Una sugerencia en la lista de Sora: al elegirla también aplica su import (si lo trae). */
private class ItemSugerencia(private val s: Sugerencia, prefijo: Int, indice: Int) :
    CompletionItem(s.etiqueta, s.detalle?.trim() ?: DESCRIPCION[s.tipo].orEmpty()) {
    init {
        prefixLength = prefijo
        kind = tipoSora(s.tipo)
        sortText = "%04d".format(indice)
    }

    override fun performCompletion(editor: CodeEditor, text: Content, line: Int, column: Int) {
        elegirSugerencia(editor, s, prefixLength)
    }
}

private val DESCRIPCION = mapOf(
    TipoSugerencia.FUNCION to "función",
    TipoSugerencia.METODO to "método",
    TipoSugerencia.CLASE to "clase",
    TipoSugerencia.VARIABLE to "variable",
    TipoSugerencia.MODULO to "módulo",
    TipoSugerencia.PALABRA_CLAVE to "palabra clave",
    TipoSugerencia.PROPIEDAD to "propiedad",
    TipoSugerencia.OTRA to "",
)

private fun tipoSora(t: TipoSugerencia) = when (t) {
    TipoSugerencia.FUNCION -> CompletionItemKind.Function
    TipoSugerencia.METODO -> CompletionItemKind.Method
    TipoSugerencia.CLASE -> CompletionItemKind.Class
    TipoSugerencia.VARIABLE -> CompletionItemKind.Variable
    TipoSugerencia.MODULO -> CompletionItemKind.Module
    TipoSugerencia.PALABRA_CLAVE -> CompletionItemKind.Keyword
    TipoSugerencia.PROPIEDAD -> CompletionItemKind.Property
    TipoSugerencia.OTRA -> CompletionItemKind.Text
}

/**
 * El lenguaje de [base] (colores, sangría…) con sugerencias de Pyrefly: [pedir] da las de
 * (línea, columna) o `null` si no hay ayuda, y entonces se usan las de [base] (palabras del archivo).
 * Solo se pregunta con algo escrito, tras un punto o en el sitio de un nombre tras `import`.
 */
class LenguajeConAyuda(
    private val base: Language,
    private val alcance: CoroutineScope,
    /** Sugerencias en (línea, columna) del texto dado; `null` si no hay ayuda. */
    private val pedir: suspend (linea: Int, columna: Int, texto: String) -> List<Sugerencia>?,
) : Language by base {
    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle,
    ) {
        val prefijo = CompletionHelper.computePrefix(content, position, ::esIdentificador)
        val linea = content.getLine(position.line)
        val antes = position.column - prefijo.length - 1
        val trasPunto = antes >= 0 && linea[antes] == '.'
        val enImport = esContextoDeImport(linea.substring(0, position.column.coerceAtMost(linea.length)))
        if (prefijo.isEmpty() && !trasPunto && !enImport) return
        // Sora llama aquí desde su propio hilo: se espera la respuesta sin bloquear la app y se
        // abandona si el usuario sigue escribiendo (Sora cancela esta petición).
        val texto = content.reference.toString()
        val trabajo = alcance.async { pedir(position.line, position.column, texto) }
        try {
            while (trabajo.isActive) {
                publisher.checkCancelled()
                Thread.sleep(15)
            }
        } catch (e: CompletionCancelledException) {
            trabajo.cancel()
            throw e
        }
        val lista = runCatching { trabajo.getCompleted() }.getOrNull()
        if (lista == null) {
            // Sin servidor: las palabras del archivo (del lenguaje base) y las de Python de siempre.
            base.requireAutoComplete(content, position, publisher, extraArguments)
            val locales = filtrar(sugerenciasLocales(prefijo), prefijo)
            publisher.addItems(locales.mapIndexed { i, s -> ItemSugerencia(s, prefijo.length, 1000 + i) })
            return
        }
        val elegidas = filtrar(lista, prefijo)
        publisher.setComparator(compareBy<CompletionItem> { it.sortText })
        publisher.addItems(elegidas.mapIndexed { i, s -> ItemSugerencia(s, prefijo.length, i) })
    }
}
