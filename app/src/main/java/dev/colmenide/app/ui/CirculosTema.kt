package dev.colmenide.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Los colores de código de [tema], leídos de los assets fuera del hilo principal (null mientras tanto). */
@Composable
fun muestraDe(tema: TemaApp): MuestraTema? {
    val contexto = LocalContext.current
    val m by produceState(muestraEnCache(tema), tema.id) {
        value = withContext(Dispatchers.IO) {
            muestraDeTemaConCache(tema) { ruta -> runCatching { contexto.assets.open(ruta).bufferedReader().use { it.readText() } }.getOrNull() }
        }
    }
    return m
}

/**
 * Los temas como círculos que se tocan: cada círculo lleva el fondo del tema y sus colores de código.
 * Se ven [visibles] (el elegido siempre entre ellos) y «Ver todos» despliega el resto.
 */
@Composable
fun CirculosTema(temas: List<TemaApp>, elegido: String, alElegir: (String) -> Unit, visibles: Int = 8) {
    var todos by rememberSaveable { mutableStateOf(false) }
    val mostrados = remember(temas, elegido, todos, visibles) {
        if (todos || temas.size <= visibles) temas
        else {
            val primeros = temas.take(visibles)
            val elegidoTema = temas.firstOrNull { it.id == elegido }
            if (elegidoTema == null || elegidoTema in primeros) primeros else primeros.dropLast(1) + elegidoTema
        }
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        mostrados.chunked(4).forEach { fila ->
            Row(Modifier.fillMaxWidth()) {
                fila.forEach { t -> key(t.id) { Circulo(t, t.id == elegido, Modifier.weight(1f)) { alElegir(t.id) } } }
                repeat(4 - fila.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (temas.size > visibles) {
            TextButton(onClick = { todos = !todos }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (todos) "Ver menos ▴" else "Ver todos los temas (${temas.size}) ▾", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Circulo(tema: TemaApp, elegido: Boolean, modifier: Modifier, alTocar: () -> Unit) {
    val m = muestraDe(tema)
    val acento = MaterialTheme.colorScheme.primary
    Column(
        modifier
            .selectable(selected = elegido, role = Role.RadioButton, onClick = alTocar)
            // Una sola etiqueta para TalkBack («Tema Dracula, seleccionado»), sin repetir el nombre ni el ✓.
            .clearAndSetSemantics {
                contentDescription = "Tema ${tema.nombre}"
                role = Role.RadioButton
                selected = elegido
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(64.dp)
                    .border(if (elegido) 3.dp else 1.dp, if (elegido) acento else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .padding(if (elegido) 5.dp else 1.dp),
            ) {
                Canvas(Modifier.size(if (elegido) 54.dp else 62.dp)) {
                    val fondo = m?.let { Color(it.fondo) } ?: Color.Gray
                    drawCircle(fondo)
                    if (m != null) {
                        // Mitad derecha: el color destacado, las cadenas y las funciones del tema.
                        val tam = Size(size.width, size.height)
                        drawArc(Color(m.marca), -90f, 60f, useCenter = true, topLeft = Offset.Zero, size = tam)
                        drawArc(Color(m.cadena), -30f, 60f, useCenter = true, topLeft = Offset.Zero, size = tam)
                        drawArc(Color(m.funcion), 30f, 60f, useCenter = true, topLeft = Offset.Zero, size = tam)
                    }
                }
            }
            if (elegido) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(22.dp).background(acento, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("✓", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Black) }
            }
        }
        Text(
            tema.nombre.replace(" (alto contraste)", " AC"),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (elegido) FontWeight.Bold else FontWeight.Normal,
            color = if (elegido) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** Un trocito de código y una línea de terminal pintados con [tema]: así se ve antes de elegirlo. */
@Composable
fun VistaPreviaTema(tema: TemaApp, modifier: Modifier = Modifier) {
    val m = muestraDe(tema) ?: return Box(modifier.fillMaxWidth().height(190.dp))
    val acento = MaterialTheme.colorScheme.primary
    val c = { v: Int -> Color(v) }
    val codigo = buildAnnotatedString {
        fun t(texto: String, color: Int) = withStyle(SpanStyle(color = c(color))) { append(texto) }
        t("# Mi primer programa\n", m.comentario)
        t("def ", m.palabra); t("saludar", m.funcion); t("(nombre):\n", m.texto)
        t("    return ", m.palabra); t("f\"¡Hola, {nombre}!\"\n", m.cadena)
        t("\n", m.texto)
        t("for", m.palabra); t(" i ", m.texto); t("in ", m.palabra); t("range", m.funcion); t("(", m.texto); t("3", m.numero); t("):\n", m.texto)
        t("    ", m.texto); t("print", m.funcion); t("(saludar(", m.texto); t("\"colmena\"", m.cadena); t("))", m.texto)
    }
    Column(
        modifier.fillMaxWidth()
            .background(c(m.fondo), RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clearAndSetSemantics { contentDescription = "Vista previa del tema ${tema.nombre}" },
    ) {
        Row(Modifier.padding(start = 14.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column {
                Text("main.py", color = c(m.texto), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                Box(Modifier.padding(top = 4.dp).size(52.dp, 2.dp).background(acento))
            }
            Text("datos.py", color = c(m.comentario), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
        Text(codigo, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = c(m.funcion))) { append("$ ") }
                withStyle(SpanStyle(color = c(m.texto))) { append("python main.py\n¡Hola, colmena!") }
            },
            Modifier.fillMaxWidth().background(c(m.texto).copy(alpha = 0.07f), RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
        )
    }
}
