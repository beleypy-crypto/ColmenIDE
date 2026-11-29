package dev.colmenide.app.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.colmenide.app.R
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import io.github.rosemoe.sora.event.PublishSearchResultEvent
import io.github.rosemoe.sora.widget.EditorSearcher

/** Buscar y reemplazar en el editor activo (con Sora). */
@Composable
fun BarraBuscar(editor: EditorCodigo, alCerrar: () -> Unit) {
    var consulta by rememberSaveable { mutableStateOf("") }
    var reemplazo by rememberSaveable { mutableStateOf("") }
    var conReemplazo by rememberSaveable { mutableStateOf(false) }
    var distinguir by rememberSaveable { mutableStateOf(false) }
    var regex by rememberSaveable { mutableStateOf(false) }
    var total by remember { mutableIntStateOf(0) }
    var actual by remember { mutableIntStateOf(-1) }
    val error = validarBusqueda(consulta, regex)
    val buscador = editor.searcher
    val foco = remember { FocusRequester() }

    fun contar() {
        total = if (buscador.hasQuery()) buscador.matchedPositionCount else 0
        actual = if (buscador.hasQuery()) buscador.currentMatchedPositionIndex else -1
    }

    DisposableEffect(editor) {
        val recibo = editor.subscribeEvent(PublishSearchResultEvent::class.java) { _, _ -> contar() }
        onDispose {
            recibo.unsubscribe()
            buscador.stopSearch()
        }
    }
    LaunchedEffect(Unit) { foco.requestFocus() }
    LaunchedEffect(consulta, distinguir, regex) {
        if (consulta.isEmpty() || error != null) {
            buscador.stopSearch()
            contar()
        } else {
            val tipo = if (regex) EditorSearcher.SearchOptions.TYPE_REGULAR_EXPRESSION else EditorSearcher.SearchOptions.TYPE_NORMAL
            buscador.search(consulta, EditorSearcher.SearchOptions(tipo, !distinguir))
        }
    }

    fun siguiente() { if (buscador.hasQuery()) { buscador.gotoNext(); contar() } }
    fun anterior() { if (buscador.hasQuery()) { buscador.gotoPrevious(); contar() } }

    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = consulta,
                    onValueChange = { consulta = it },
                    placeholder = { Text("Buscar") },
                    singleLine = true,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onSearch = { siguiente() }),
                    modifier = Modifier.weight(1f).focusRequester(foco),
                )
                Interruptor("Aa", "Distinguir mayúsculas", distinguir) { distinguir = !distinguir }
                Interruptor(".*", "Expresión regular", regex) { regex = !regex }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        error != null -> error
                        consulta.isEmpty() -> ""
                        total == 0 -> "Sin resultados"
                        actual >= 0 -> "${actual + 1} de $total"
                        else -> "$total resultados"
                    },
                    color = if (error != null) Colores.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                BotonIcono(R.drawable.ic_arrow_upward, "Resultado anterior", enabled = total > 0) { anterior() }
                BotonIcono(R.drawable.ic_arrow_downward, "Resultado siguiente", enabled = total > 0) { siguiente() }
                BotonIcono(R.drawable.ic_find_replace, if (conReemplazo) "Ocultar reemplazar" else "Reemplazar") { conReemplazo = !conReemplazo }
                BotonIcono(R.drawable.ic_close, "Cerrar la búsqueda", onClick = alCerrar)
            }
            if (conReemplazo) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = reemplazo,
                        onValueChange = { reemplazo = it },
                        placeholder = { Text("Reemplazar por") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            if (buscador.hasQuery()) {
                                if (!buscador.isMatchedPositionSelected) buscador.gotoNext()
                                if (buscador.isMatchedPositionSelected) buscador.replaceCurrentMatch(reemplazo)
                                contar()
                            }
                        },
                        enabled = total > 0,
                    ) { Text("Uno") }
                    TextButton(onClick = { if (buscador.hasQuery()) buscador.replaceAll(reemplazo) { contar() } }, enabled = total > 0) {
                        Text("Todos")
                    }
                }
            }
        }
    }
}

@Composable
internal fun Interruptor(etiqueta: String, descripcion: String, activo: Boolean, alPulsar: () -> Unit) {
    TextButton(
        onClick = alPulsar,
        modifier = Modifier.padding(start = 2.dp)
            .background(if (activo) Colores.ambar.copy(alpha = 0.3f) else Color.Transparent, RoundedCornerShape(8.dp))
            .semantics { contentDescription = descripcion; stateDescription = if (activo) "Activado" else "Desactivado" },
    ) {
        Text(etiqueta, fontFamily = FontFamily.Monospace, color = if (activo) Colores.miel else MaterialTheme.colorScheme.onSurface)
    }
}
