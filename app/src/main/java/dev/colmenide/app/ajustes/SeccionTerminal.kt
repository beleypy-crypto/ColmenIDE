package dev.colmenide.app.ajustes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.Ajustes
import dev.colmenide.app.EstiloCursor
import dev.colmenide.app.FuenteCodigo
import dev.colmenide.app.terminal.MotorTerminal
import dev.colmenide.app.ui.Fuentes

/** Letra, tamaño y cursor de la terminal, con una vista previa que usa los colores del tema. */
@Composable
fun SeccionTerminal(ajustes: Ajustes) {
    val t by ajustes.terminal.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val familia = remember(t.fuente) { FontFamily(Fuentes.tipografia(contexto, t.fuente, ligaduras = false)) }

    VistaPreviaTerminal(familia, t.tamano, t.cursor)

    Text("Letra", fontWeight = FontWeight.Bold)
    Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FuenteCodigo.entries.forEach { f ->
            val elegida = f == t.fuente
            val fam = remember(f) { FontFamily(Fuentes.tipografia(contexto, f, ligaduras = false)) }
            Column(
                Modifier.heightIn(min = 48.dp)
                    .border(if (elegida) 2.dp else 1.dp, if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .selectable(selected = elegida, role = Role.RadioButton) { ajustes.cambiarTerminal(t.copy(fuente = f)) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("ls -la", fontFamily = fam, fontSize = 16.sp)
                Text(f.nombre, style = MaterialTheme.typography.labelSmall, fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }

    Text("Tamaño: ${"%.1f".format(t.tamano).removeSuffix(",0").removeSuffix(".0")} (también puedes pellizcar la terminal)")
    Slider(
        value = t.tamano,
        onValueChange = { ajustes.cambiarTerminal(t.copy(tamano = it)) },
        valueRange = Ajustes.MINIMO_TERMINAL..Ajustes.MAXIMO,
        steps = ((Ajustes.MAXIMO - Ajustes.MINIMO_TERMINAL) * 2).toInt() - 1,
    )

    Text("Cursor", fontWeight = FontWeight.Bold)
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(24.dp)).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EstiloCursor.entries.forEach { c ->
            val elegido = c == t.cursor
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .background(if (elegido) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(20.dp))
                    .selectable(selected = elegido, role = Role.RadioButton) { ajustes.cambiarTerminal(t.copy(cursor = c)) },
                contentAlignment = Alignment.Center,
            ) {
                val simbolo = when (c) { EstiloCursor.BLOQUE -> "▮"; EstiloCursor.BARRA -> "▏"; EstiloCursor.SUBRAYADO -> "▁" }
                Text(
                    "$simbolo ${c.nombre}",
                    color = if (elegido) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (elegido) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = t.parpadeo, role = Role.Switch) { ajustes.cambiarTerminal(t.copy(parpadeo = it)) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Cursor que parpadea", Modifier.weight(1f))
        Switch(checked = t.parpadeo, onCheckedChange = null)
    }
}

/** Unas líneas de terminal con la letra, el tamaño y el cursor elegidos, en los colores del tema. */
@Composable
private fun VistaPreviaTerminal(familia: FontFamily, tamano: Float, cursor: EstiloCursor) {
    val fondo = Color(MotorTerminal.colorFondo)
    val texto = Color(MotorTerminal.colorTexto)
    val acento = MaterialTheme.colorScheme.primary
    val verde = dev.colmenide.app.ui.Colores.exito
    Column(
        Modifier.fillMaxWidth()
            .background(fondo, RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Vista previa de la terminal" },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val estilo = androidx.compose.ui.text.TextStyle(fontFamily = familia, fontSize = tamano.sp, color = texto)
        Text(buildAnnotatedString { withStyle(SpanStyle(color = verde)) { append("~/pruebas $ ") }; append("python main.py") }, style = estilo, maxLines = 1)
        Text("Dime el nombre: Ana", style = estilo, maxLines = 1)
        Text("¡Hola, Ana! -> 42 != 0 (sin ligaduras)", style = estilo, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(buildAnnotatedString { withStyle(SpanStyle(color = verde)) { append("~/pruebas $ ") } }, style = estilo, maxLines = 1)
            val alto = (tamano * 1.25f).dp
            when (cursor) {
                EstiloCursor.BLOQUE -> Box(Modifier.width((tamano * 0.6f).dp).heightIn(min = alto).background(acento))
                EstiloCursor.BARRA -> Box(Modifier.width(2.dp).heightIn(min = alto).background(acento))
                EstiloCursor.SUBRAYADO -> Column {
                    Spacer(Modifier.heightIn(min = alto - 2.dp))
                    Box(Modifier.width((tamano * 0.6f).dp).heightIn(min = 2.dp).background(acento))
                }
            }
        }
    }
}
