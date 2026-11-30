package dev.colmenide.app.agente

import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Document
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/** Un trozo de texto con su estilo (el texto en línea de un párrafo, título o celda). */
data class Inline(
    val texto: String,
    val negrita: Boolean = false,
    val cursiva: Boolean = false,
    val codigo: Boolean = false,
    val tachado: Boolean = false,
    val enlace: String? = null,
)

sealed interface Bloque {
    data class Parrafo(val texto: List<Inline>) : Bloque
    data class Encabezado(val nivel: Int, val texto: List<Inline>) : Bloque
    data class Codigo(val lenguaje: String?, val codigo: String) : Bloque
    data class Lista(val ordenada: Boolean, val inicio: Int, val items: List<List<Bloque>>) : Bloque
    data class Cita(val bloques: List<Bloque>) : Bloque
    data class Tabla(val cabecera: List<List<Inline>>, val filas: List<List<List<Inline>>>) : Bloque
    data object Separador : Bloque
}

private val parser: Parser = Parser.builder()
    .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
    .build()

/**
 * Convierte el Markdown de una respuesta en bloques que la interfaz sabe pintar.
 * Es tolerante con el texto a medias (streaming): un bloque de código sin cerrar sigue siendo código.
 * El HTML no se interpreta: se muestra como texto. Solo los enlaces http(s) son pulsables.
 */
fun parsearMarkdown(texto: String): List<Bloque> {
    if (texto.isBlank()) return emptyList()
    val doc = runCatching { parser.parse(desescaparLineasLargas(texto)) }.getOrNull() ?: return listOf(Bloque.Parrafo(listOf(Inline(texto))))
    return bloques(doc)
}

private val ESCAPE = Regex("""\\(["'nt\\])""")

/**
 * Algunos modelos (sobre todo los gratuitos) escriben el código «escapado» y todo en una línea: barras
 * invertidas literales (`\n`, `\"`) en vez de saltos de línea. Eso se ve como un churro y además el cierre
 * del bloque queda al final de esa línea y no cierra. Si una línea es larga, trae varios `\n` y se parece a
 * un texto escapado (comillas escapadas, `\n\n` o `\n` seguido de sangría), se desescapa; lo demás no se toca.
 */
internal fun desescaparLineasLargas(texto: String): String {
    if (!texto.contains("\\n")) return texto
    return texto.lineSequence().joinToString("\n") { linea ->
        val saltos = linea.windowed(2).count { it == "\\n" }
        val parece = linea.length >= 100 && saltos >= 4 &&
            (linea.contains("\\\"") || linea.contains("\\n\\n") || linea.contains("\\n    ") || linea.contains("\\n\\t"))
        if (!parece) linea
        else ESCAPE.replace(linea) { m ->
            when (m.groupValues[1]) {
                "n" -> "\n"
                "t" -> "\t"
                else -> m.groupValues[1]
            }
        }
    }
}

private fun bloques(padre: Node): List<Bloque> {
    val salida = mutableListOf<Bloque>()
    var n = padre.firstChild
    while (n != null) {
        bloque(n)?.let { salida += it }
        n = n.next
    }
    return salida
}

private fun bloque(n: Node): Bloque? = when (n) {
    is Paragraph -> Bloque.Parrafo(inlines(n))
    is Heading -> Bloque.Encabezado(n.level.coerceIn(1, 6), inlines(n))
    is FencedCodeBlock -> Bloque.Codigo(n.info?.trim()?.substringBefore(' ')?.ifEmpty { null }, n.literal.orEmpty().trimEnd('\n'))
    is IndentedCodeBlock -> Bloque.Codigo(null, n.literal.orEmpty().trimEnd('\n'))
    is BulletList -> Bloque.Lista(false, 1, items(n))
    is OrderedList -> Bloque.Lista(true, n.markerStartNumber ?: n.startNumber ?: 1, items(n))
    is BlockQuote -> Bloque.Cita(bloques(n))
    is ThematicBreak -> Bloque.Separador
    is HtmlBlock -> Bloque.Parrafo(listOf(Inline(n.literal.orEmpty().trim())))
    is TableBlock -> tabla(n)
    else -> null
}

private fun items(lista: Node): List<List<Bloque>> {
    val salida = mutableListOf<List<Bloque>>()
    var n = lista.firstChild
    while (n != null) {
        if (n is ListItem) salida += bloques(n)
        n = n.next
    }
    return salida
}

private fun tabla(t: TableBlock): Bloque {
    var cabecera = emptyList<List<Inline>>()
    val filas = mutableListOf<List<List<Inline>>>()
    var parte = t.firstChild
    while (parte != null) {
        var fila = parte.firstChild
        while (fila != null) {
            if (fila is TableRow) {
                val celdas = mutableListOf<List<Inline>>()
                var c = fila.firstChild
                while (c != null) {
                    if (c is TableCell) celdas += inlines(c)
                    c = c.next
                }
                if (parte is TableHead) cabecera = celdas else if (parte is TableBody) filas += celdas
            }
            fila = fila.next
        }
        parte = parte.next
    }
    return Bloque.Tabla(cabecera, filas)
}

private data class Estilo(val negrita: Boolean = false, val cursiva: Boolean = false, val tachado: Boolean = false, val enlace: String? = null)

private fun inlines(padre: Node): List<Inline> {
    val salida = mutableListOf<Inline>()
    recorrer(padre, Estilo(), salida)
    return salida
}

private fun recorrer(padre: Node, e: Estilo, salida: MutableList<Inline>) {
    fun agregar(texto: String, codigo: Boolean = false) {
        if (texto.isEmpty()) return
        salida += Inline(texto, e.negrita, e.cursiva, codigo, e.tachado, e.enlace)
    }
    var n = padre.firstChild
    while (n != null) {
        when (n) {
            is Text -> agregar(n.literal)
            is Code -> agregar(n.literal, codigo = true)
            is SoftLineBreak -> agregar(" ")
            is HardLineBreak -> agregar("\n")
            is HtmlInline -> agregar(n.literal)
            is StrongEmphasis -> recorrer(n, e.copy(negrita = true), salida)
            is Emphasis -> recorrer(n, e.copy(cursiva = true), salida)
            is Strikethrough -> recorrer(n, e.copy(tachado = true), salida)
            is Link -> {
                val destino = n.destination?.trim().orEmpty()
                val seguro = destino.startsWith("https://", ignoreCase = true) || destino.startsWith("http://", ignoreCase = true)
                recorrer(n, if (seguro) e.copy(enlace = destino) else e, salida)
            }
            is Image -> recorrer(n, e, salida) // las imágenes no se descargan: se ve su texto alternativo
            else -> recorrer(n, e, salida)
        }
        n = n.next
    }
}
