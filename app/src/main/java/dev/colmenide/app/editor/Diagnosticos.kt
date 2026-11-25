package dev.colmenide.app.editor

import dev.colmenide.app.lsp.Diagnostico
import dev.colmenide.app.lsp.Severidad
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticDetail
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticRegion
import io.github.rosemoe.sora.text.Content

/**
 * Regiones de Sora para [lista]. Las posiciones se recortan al texto actual (un diagnóstico puede
 * llegar de una versión anterior) y cada región ocupa al menos un carácter, para que se vea.
 */
fun regiones(texto: Content, lista: List<Diagnostico>): List<DiagnosticRegion> {
    val largo = texto.length
    if (largo == 0) return emptyList()
    fun indice(linea: Int, columna: Int): Int {
        val l = linea.coerceIn(0, texto.lineCount - 1)
        val c = columna.coerceIn(0, texto.getColumnCount(l))
        return texto.getCharIndex(l, c).coerceIn(0, largo)
    }
    return lista.mapIndexed { i, d ->
        var inicio = indice(d.linea, d.columna)
        var fin = indice(d.lineaFin, d.columnaFin).coerceAtLeast(inicio)
        if (fin == inicio) {
            if (fin < largo) fin++ else inicio = (inicio - 1).coerceAtLeast(0)
        }
        val severidad = when (d.severidad) {
            Severidad.ERROR -> DiagnosticRegion.SEVERITY_ERROR
            Severidad.AVISO -> DiagnosticRegion.SEVERITY_WARNING
            Severidad.INFO -> DiagnosticRegion.SEVERITY_TYPO
        }
        DiagnosticRegion(inicio, fin, severidad, i.toLong(), DiagnosticDetail(d.mensaje, d.fuente.orEmpty(), null, null))
    }
}
