package dev.miapp.pruebaeditores

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

private val TECLAS: List<Pair<String, Tecla>> = buildList {
    add("Tab" to Tecla.Tab)
    add("←" to Tecla.Izquierda)
    add("→" to Tecla.Derecha)
    add("↑" to Tecla.Arriba)
    add("↓" to Tecla.Abajo)
    listOf("{", "}", "[", "]", "(", ")", "<", ">", ";", ":", "\"", "'", "=", "/", "\\", "|", "_", "-")
        .forEach { add(it to Tecla.Texto(it)) }
    add("Deshacer" to Tecla.Deshacer)
}

@Composable
fun BarraTeclas(alPulsar: (Tecla) -> Unit, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
        ) {
            TECLAS.forEach { (etiqueta, tecla) ->
                TextButton(
                    onClick = { alPulsar(tecla) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(etiqueta, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
