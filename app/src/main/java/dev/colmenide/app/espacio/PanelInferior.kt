package dev.colmenide.app.espacio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.colmenide.app.R
import dev.colmenide.app.lsp.Diagnostico
import dev.colmenide.app.lsp.Severidad
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.Icono

/** El contenido del menú ⋮ por grupos, con título; deshacer, rehacer y guardar como una fila de tres botones. */
@Composable
fun ContenidoMenuAgrupado(grupos: List<GrupoMenu>, alElegir: (AccionMenu) -> Unit) {
    grupos.forEachIndexed { i, g ->
        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
        Text(
            g.titulo.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 6.dp, bottom = 2.dp).semantics { heading() },
        )
        val fila = g.items.filter { it.enFila }
        if (fila.isNotEmpty()) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp).width(280.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                fila.forEach { item ->
                    Column(
                        Modifier.weight(1f).heightIn(min = 56.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                            .clickable(enabled = item.habilitado, role = Role.Button, onClickLabel = item.texto) { alElegir(item.accion) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val alfa = if (item.habilitado) 1f else 0.38f
                        Icono(item.icono, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = alfa), modifier = Modifier.size(20.dp))
                        Text(item.texto, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alfa))
                    }
                }
            }
        }
        g.items.filter { !it.enFila }.forEach { item ->
            DropdownMenuItem(
                text = { Text(item.texto) },
                leadingIcon = { Icono(item.icono, null) },
                trailingIcon = item.atajo?.let { a ->
                    { Text(a, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                },
                enabled = item.habilitado,
                onClick = { alElegir(item.accion) },
            )
        }
    }
}

/**
 * Las pestañas del panel de abajo: Terminal, Problemas, ColmenAgent y Git (que abre su pantalla), con
 * contadores. A la derecha, cuando el panel está abierto, agrandarlo y ocultarlo.
 */
@Composable
fun BarraPaneles(
    panel: Panel,
    actual: PestanaInferior,
    errores: Int,
    avisos: Int,
    informacion: Int,
    agenteAbierto: Boolean,
    alPulsar: (PestanaInferior) -> Unit,
    alGit: () -> Unit,
    alTamano: () -> Unit,
    alOcultar: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            val abierto = panel != Panel.OCULTO
            PestanaPanel(R.drawable.ic_terminal, "Terminal", null, null, abierto && actual == PestanaInferior.TERMINAL, Modifier.weight(1f)) { alPulsar(PestanaInferior.TERMINAL) }
            val total = errores + avisos + informacion
            PestanaPanel(
                R.drawable.ic_bug_report, "Problemas",
                total.takeIf { it > 0 }?.toString(), if (errores > 0) Colores.error else Colores.ambar,
                abierto && actual == PestanaInferior.PROBLEMAS, Modifier.weight(1f),
            ) { alPulsar(PestanaInferior.PROBLEMAS) }
            // En pantallas anchas el chat va a la derecha: la pestaña se marca mientras está abierto.
            PestanaPanel(
                R.drawable.ic_smart_toy, "ColmenAgent", null, null,
                agenteAbierto || (abierto && actual == PestanaInferior.AGENTE), Modifier.weight(1f),
            ) { alPulsar(PestanaInferior.AGENTE) }
            PestanaPanel(R.drawable.ic_fork_right, "Git", null, null, false, Modifier.weight(1f), navega = true, alPulsar = alGit)
            if (abierto) {
                BotonIcono(
                    if (panel == Panel.COMPLETO) R.drawable.ic_arrow_downward else R.drawable.ic_arrow_upward,
                    if (panel == Panel.COMPLETO) "Panel a media pantalla" else "Panel a pantalla completa",
                    onClick = alTamano,
                )
                BotonIcono(R.drawable.ic_keyboard_arrow_down, "Ocultar el panel", onClick = alOcultar)
            }
        }
    }
}

@Composable
private fun PestanaPanel(
    icono: Int, texto: String, contador: String?, colorContador: Color?, elegida: Boolean, modifier: Modifier,
    navega: Boolean = false, alPulsar: () -> Unit,
) {
    val color = if (elegida) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.heightIn(min = 52.dp)
            // Git abre su pantalla: es un botón, no una pestaña.
            .then(if (navega) Modifier.clickable(role = Role.Button, onClick = alPulsar) else Modifier.selectable(selected = elegida, role = Role.Tab, onClick = alPulsar))
            .semantics { contentDescription = texto + (contador?.let { ": $it" } ?: "") },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(width = 34.dp, height = 22.dp), contentAlignment = Alignment.Center) {
            Icono(icono, null, tint = color, modifier = Modifier.size(20.dp))
            if (contador != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).heightIn(min = 16.dp).background(colorContador ?: Colores.ambar, RoundedCornerShape(8.dp)).padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(if (contador.length > 2) "99+" else contador, fontSize = 9.sp, fontWeight = FontWeight.Black, color = Color.Black, maxLines = 1) }
            }
        }
        Text(texto, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Box(Modifier.width(36.dp).height(3.dp).background(if (elegida) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(2.dp)))
    }
}

/** Los problemas del archivo activo o de todo el proyecto, dentro del panel de abajo. */
@Composable
fun ListaProblemas(
    problemas: List<Diagnostico>,
    proyecto: String,
    delProyecto: Map<String, List<Diagnostico>>,
    alElegir: (Diagnostico) -> Unit,
    alElegirOtro: (String, Diagnostico) -> Unit,
    modifier: Modifier = Modifier,
) {
    var todo by remember { mutableStateOf(false) }
    val total = delProyecto.values.sumOf { it.size }
    @Composable
    fun fila(d: Diagnostico, alPulsar: () -> Unit) {
        Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = alPulsar).padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(
                "Línea ${d.linea + 1}: ${d.mensaje}",
                color = when (d.severidad) {
                    Severidad.ERROR -> Colores.error
                    Severidad.AVISO -> Colores.ambar
                    Severidad.INFO -> MaterialTheme.colorScheme.onSurface
                },
            )
            d.fuente?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !todo, onClick = { todo = false }, label = { Text("Este archivo (${problemas.size})") })
            FilterChip(selected = todo, onClick = { todo = true }, label = { Text("Todo el proyecto ($total)") })
        }
        when {
            !todo && problemas.isEmpty() -> Text("No hay problemas en este archivo.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            todo && total == 0 -> Text("No hay problemas en el proyecto.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            !todo -> LazyColumn { items(problemas) { d -> fila(d) { alElegir(d) } } }
            else -> LazyColumn {
                delProyecto.toSortedMap().forEach { (ruta, lista) ->
                    item(key = "archivo:$ruta") {
                        Text(
                            ruta.removePrefix("$proyecto/") + " (${lista.size})",
                            fontWeight = FontWeight.Bold,
                            color = Colores.miel,
                            modifier = Modifier.padding(start = 14.dp, top = 8.dp),
                        )
                    }
                    items(lista) { d -> fila(d) { alElegirOtro(ruta, d) } }
                }
            }
        }
    }
}
