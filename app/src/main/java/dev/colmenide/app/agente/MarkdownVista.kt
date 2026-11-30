package dev.colmenide.app.agente

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pinta una respuesta en Markdown: títulos, listas, citas, tablas y bloques de código con los colores del
 * tema del editor y un botón para copiar. [tokenizador] y [tema] dan el color del código.
 */
@Composable
fun MarkdownVista(
    texto: String,
    tokenizador: Tokenizador,
    tema: TemaCodigo,
    modifier: Modifier = Modifier,
) {
    val bloques = remember(texto) { parsearMarkdown(texto) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        bloques.forEach { BloqueVista(it, tokenizador, tema) }
    }
}

@Composable
private fun BloqueVista(b: Bloque, tokenizador: Tokenizador, tema: TemaCodigo) {
    when (b) {
        is Bloque.Parrafo -> TextoInline(b.texto, MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp))
        is Bloque.Encabezado -> TextoInline(
            b.texto,
            when (b.nivel) {
                1 -> MaterialTheme.typography.titleLarge
                2 -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.titleSmall
            }.copy(fontWeight = FontWeight.Bold),
            Modifier.padding(top = 4.dp),
        )
        is Bloque.Codigo -> BloqueCodigo(b, tokenizador, tema)
        is Bloque.Lista -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            b.items.forEachIndexed { i, hijos ->
                Row {
                    Text(if (b.ordenada) "${b.inicio + i}." else "•", Modifier.width(24.dp), style = MaterialTheme.typography.bodyMedium)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        hijos.forEach { BloqueVista(it, tokenizador, tema) }
                    }
                }
            }
        }
        is Bloque.Cita -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
            Column(Modifier.padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                b.bloques.forEach { BloqueVista(it, tokenizador, tema) }
            }
        }
        is Bloque.Tabla -> Tabla(b)
        Bloque.Separador -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
    }
}

@Composable
private fun Tabla(t: Bloque.Tabla) {
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        val columnas = maxOf(t.cabecera.size, t.filas.maxOfOrNull { it.size } ?: 0)
        @Composable fun fila(celdas: List<List<Inline>>, negrita: Boolean) {
            Row {
                for (i in 0 until columnas) {
                    Box(Modifier.width(140.dp).padding(horizontal = 6.dp, vertical = 4.dp)) {
                        TextoInline(
                            celdas.getOrNull(i).orEmpty(),
                            MaterialTheme.typography.bodySmall.copy(fontWeight = if (negrita) FontWeight.Bold else FontWeight.Normal),
                        )
                    }
                }
            }
        }
        fila(t.cabecera, true)
        HorizontalDivider()
        t.filas.forEach { f ->
            fila(f, false)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** Texto en línea con negrita, cursiva, código y enlaces pulsables (solo http/https llegan aquí). */
@Composable
private fun TextoInline(partes: List<Inline>, estilo: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    val fondoCodigo = MaterialTheme.colorScheme.surfaceContainerHighest
    val colorEnlace = MaterialTheme.colorScheme.primary
    val texto = remember(partes, fondoCodigo, colorEnlace) {
        buildAnnotatedString {
            for (p in partes) {
                val spans = SpanStyle(
                    fontWeight = if (p.negrita) FontWeight.Bold else null,
                    fontStyle = if (p.cursiva) FontStyle.Italic else null,
                    textDecoration = when {
                        p.tachado -> TextDecoration.LineThrough
                        else -> null
                    },
                    fontFamily = if (p.codigo) FontFamily.Monospace else null,
                    background = if (p.codigo) fondoCodigo else Color.Unspecified,
                )
                if (p.enlace != null) {
                    withLink(LinkAnnotation.Url(p.enlace, TextLinkStyles(SpanStyle(color = colorEnlace, textDecoration = TextDecoration.Underline)))) {
                        withStyle(spans) { append(p.texto) }
                    }
                } else {
                    withStyle(spans) { append(p.texto) }
                }
            }
        }
    }
    Text(texto, modifier, style = estilo)
}

/** Un bloque de código con los colores del tema del editor, su lenguaje y un botón para copiarlo. */
@Composable
private fun BloqueCodigo(b: Bloque.Codigo, tokenizador: Tokenizador, tema: TemaCodigo) {
    val fondo = Color(tema.fondo ?: 0xFF1E1E1E.toInt())
    val normal = Color(tema.primerPlano)
    // Primero se ve el código sin color; el coloreado llega cuando está listo (así el chat no se atasca).
    val resaltado by produceState<List<List<TrozoCodigo>>?>(null, b.codigo, b.lenguaje, tema) {
        kotlinx.coroutines.delay(150) // mientras llega la respuesta el bloque cambia sin parar: solo se colorea cuando se calma
        value = withContext(Dispatchers.Default) { resaltarCodigo(b.codigo, b.lenguaje, tokenizador, tema) }
    }
    val texto = remember(resaltado, b.codigo, normal) {
        buildAnnotatedString {
            val lineas = resaltado ?: b.codigo.split("\n").map { listOf(TrozoCodigo(it)) }
            lineas.forEachIndexed { i, l ->
                if (i > 0) append('\n')
                l.forEach { t ->
                    val estilo = SpanStyle(
                        color = t.color?.let { Color(it) } ?: Color.Unspecified,
                        fontWeight = if (t.negrita) FontWeight.Bold else null,
                        fontStyle = if (t.cursiva) FontStyle.Italic else null,
                    )
                    withStyle(estilo) { append(t.texto) }
                }
            }
        }
    }
    val portapapeles = LocalClipboardManager.current
    var copiado by remember(b.codigo) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(fondo, RoundedCornerShape(10.dp))) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(b.lenguaje ?: "código", color = normal.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
            TextButton(
                onClick = {
                    portapapeles.setText(AnnotatedString(b.codigo))
                    copiado = true
                },
                modifier = Modifier.semantics { contentDescription = "Copiar el código" },
            ) { Text(if (copiado) "Copiado" else "Copiar", color = normal) }
        }
        Box(Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
            Text(texto, color = normal, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 18.sp, softWrap = false)
        }
    }
}
