package dev.colmenide.app.espacio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.colmenide.app.editor.Firma
import dev.colmenide.app.ui.Colores

/** La firma de la función que se está llamando, con el parámetro actual resaltado. */
@Composable
fun BarraFirma(firma: Firma) {
    val texto = buildAnnotatedString {
        var desde = 0
        firma.parametros.forEachIndexed { i, r ->
            // Un rango vacío o que vuelve atrás no se pinta (antes tiraba la app).
            if (r.isEmpty() || r.first < desde || r.last >= firma.etiqueta.length) return@forEachIndexed
            append(firma.etiqueta.substring(desde, r.first))
            if (i == firma.activo) {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Colores.miel)) { append(firma.etiqueta.substring(r.first, r.last + 1)) }
            } else {
                append(firma.etiqueta.substring(r.first, r.last + 1))
            }
            desde = r.last + 1
        }
        append(firma.etiqueta.substring(desde))
    }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            texto,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            maxLines = 1,
        )
    }
}

/** Proyecto › carpetas › archivo › clase › función (como las migas de VS Code). Tocar la última abre la lista de símbolos. */
@Composable
fun MigasDePan(migas: () -> List<String>, alTocarSimbolo: () -> Unit) {
    val migas = migas() // se lee aquí: solo esta barra se repinta al mover el cursor
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        migas.forEachIndexed { i, m ->
            if (i > 0) Text("›", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                m,
                style = MaterialTheme.typography.bodySmall,
                color = if (i == migas.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = if (i == migas.lastIndex) Modifier.clickable(onClickLabel = "Funciones y clases", onClick = alTocarSimbolo) else Modifier,
            )
        }
    }
}

/** Datos de la barra de estado. */
data class DatosEstado(
    val linea: Int,
    val columna: Int,
    val lenguaje: String,
    val errores: Int,
    val avisos: Int,
    val motor: String?,
)

/** Barra de estado de abajo: problemas, línea:columna, lenguaje y motor de Python. */
@Composable
fun BarraEstado(datos: () -> DatosEstado, alProblemas: () -> Unit) {
    val d = datos() // se lee aquí: solo esta barra se repinta al mover el cursor
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).heightIn(min = 24.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val color = MaterialTheme.colorScheme.onPrimary
        Text(
            "⊗ ${d.errores}  ⚠ ${d.avisos}",
            color = color,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.clickable(onClickLabel = "Ver los problemas", onClick = alProblemas).padding(vertical = 3.dp),
        )
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End)) {
            Text("Ln ${d.linea}, Col ${d.columna}", color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            d.motor?.let { Text(it.replaceFirstChar(Char::uppercase), color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
            Text(d.lenguaje, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            Text("UTF-8", color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}
