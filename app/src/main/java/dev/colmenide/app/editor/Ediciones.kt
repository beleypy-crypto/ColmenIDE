package dev.colmenide.app.editor

import dev.colmenide.app.lsp.EdicionTexto
import dev.colmenide.app.lsp.Sugerencia
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.widget.CodeEditor

/** Índice del carácter (línea, columna) recortando lo que se salga del texto (más allá del final = el final). */
private fun indiceSeguro(texto: Content, linea: Int, columna: Int): Int {
    if (linea >= texto.lineCount) return texto.length
    val l = linea.coerceAtLeast(0)
    return texto.getCharIndex(l, columna.coerceIn(0, texto.getColumnCount(l)))
}

/**
 * Aplica [ediciones] (posiciones del texto tal como estaba) de la última a la primera, así que las
 * de arriba no desplazan a las de abajo. Todo en un bloque: «deshacer» lo revierte de una vez.
 */
fun aplicarEdiciones(texto: Content, ediciones: List<EdicionTexto>) {
    if (ediciones.isEmpty()) return
    val ordenadas = ediciones
        .map { e ->
            val a = indiceSeguro(texto, e.linea, e.columna)
            val b = indiceSeguro(texto, e.lineaFin, e.columnaFin).coerceAtLeast(a)
            Triple(a, b, e.texto)
        }
        // De la última a la primera; si dos empiezan en el mismo sitio, primero la que abarca más
        // (la palabra que se completa) y después la inserción (el import), que queda delante.
        .sortedWith(compareByDescending<Triple<Int, Int, String>> { it.first }.thenByDescending { it.second })
    texto.beginBatchEdit()
    try {
        ordenadas.forEach { (a, b, nuevo) -> texto.replace(a, b, nuevo) }
    } finally {
        texto.endBatchEdit()
    }
}

/**
 * Elige [s] en [editor]: sustituye lo escrito ([prefijo] letras antes del cursor) por la sugerencia,
 * aplica sus ediciones extra (p. ej. `from pathlib import Path`) y deja el cursor tras lo insertado.
 */
fun elegirSugerencia(editor: CodeEditor, s: Sugerencia, prefijo: Int) {
    val texto = editor.text
    val linea = editor.cursor.leftLine
    val columna = editor.cursor.leftColumn
    val desde = (columna - prefijo).coerceAtLeast(0)
    val inicio = texto.getCharIndex(linea, desde)
    var cursorFinal = inicio + s.insertar.length
    for (e in s.ediciones) {
        val a = indiceSeguro(texto, e.linea, e.columna)
        val b = indiceSeguro(texto, e.lineaFin, e.columnaFin).coerceAtLeast(a)
        if (b <= inicio) cursorFinal += e.texto.length - (b - a)
    }
    aplicarEdiciones(texto, s.ediciones + EdicionTexto(linea, desde, linea, columna, s.insertar))
    val posicion = texto.indexer.getCharPosition(cursorFinal.coerceIn(0, texto.length))
    editor.setSelection(posicion.line, posicion.column)
}

/** Aplica [ediciones] a un [texto] que no está en el editor (un archivo cerrado). Mismas reglas que [aplicarEdiciones]. */
fun aplicarEnTexto(texto: String, ediciones: List<EdicionTexto>): String {
    if (ediciones.isEmpty()) return texto
    val inicios = mutableListOf(0)
    texto.forEachIndexed { i, c -> if (c == '\n') inicios += i + 1 }
    fun indice(linea: Int, columna: Int): Int {
        if (linea >= inicios.size) return texto.length
        val l = linea.coerceAtLeast(0)
        val finLinea = if (l + 1 < inicios.size) inicios[l + 1] - 1 else texto.length
        // El «\r» de un salto de Windows no es una columna.
        val sinCr = if (finLinea > inicios[l] && texto[finLinea - 1] == '\r') finLinea - 1 else finLinea
        return (inicios[l] + columna.coerceAtLeast(0)).coerceAtMost(sinCr)
    }
    val resultado = StringBuilder(texto)
    ediciones
        .map { e ->
            val a = indice(e.linea, e.columna)
            Triple(a, indice(e.lineaFin, e.columnaFin).coerceAtLeast(a), e.texto)
        }
        .sortedWith(compareByDescending<Triple<Int, Int, String>> { it.first }.thenByDescending { it.second })
        .forEach { (a, b, t) -> resultado.replace(a, b, t) }
    return resultado.toString()
}
