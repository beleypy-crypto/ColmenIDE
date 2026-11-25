package dev.colmenide.app.teclas

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Barra de teclas extra, desplazable. Ctrl y Alt se ven encendidos mientras están activos. */
@Composable
fun BarraTeclas(
    modificadores: Modificadores,
    alPulsar: (Tecla) -> Unit,
    modifier: Modifier = Modifier,
    mostrarDeshacer: Boolean = true,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TECLAS_BARRA
                .filter { mostrarDeshacer || (it.tecla != Tecla.Deshacer && it.tecla != Tecla.Rehacer) }
                .forEach { t ->
                    val encendida = (t.tecla == Tecla.Ctrl && modificadores.ctrl) || (t.tecla == Tecla.Alt && modificadores.alt)
                    Box(
                        Modifier
                            .padding(1.dp)
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .background(if (encendida) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { alPulsar(t.tecla) }
                            .semantics { contentDescription = t.descripcion },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            t.etiqueta,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 17.sp,
                            color = if (encendida) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp),
                        )
                    }
                }
        }
    }
}
