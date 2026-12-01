package dev.colmenide.app.configuracion

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.Ajustes
import dev.colmenide.app.ModoTema
import dev.colmenide.app.ui.CirculosTema
import dev.colmenide.app.ui.TEMAS
import dev.colmenide.app.ui.VistaPreviaTema
import dev.colmenide.app.ui.temaPorId

/** Oscuro / Claro / Automático como un control segmentado. */
@Composable
fun SelectorModoTema(modo: ModoTema, alElegir: (ModoTema) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(24.dp))
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(ModoTema.OSCURO to "Oscuro", ModoTema.CLARO to "Claro", ModoTema.SISTEMA to "Automático").forEach { (m, texto) ->
            val elegido = m == modo
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp)
                    .background(if (elegido) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(20.dp))
                    .selectable(selected = elegido, role = Role.RadioButton) { alElegir(m) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    texto,
                    color = if (elegido) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (elegido) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

/**
 * Elegir el tema: modo, vista previa y círculos. Cada toque cambia los ajustes, así que toda la app se repinta
 * al momento. En «Automático» se elige uno para la noche (oscuro) y otro para el día (claro).
 */
@Composable
fun EleccionTema(ajustes: Ajustes) {
    val modo by ajustes.tema.collectAsStateWithLifecycle()
    val oscuro by ajustes.temaOscuro.collectAsStateWithLifecycle()
    val claro by ajustes.temaClaro.collectAsStateWithLifecycle()
    val sistemaOscuro = isSystemInDarkTheme()
    val usaOscuro = when (modo) {
        ModoTema.OSCURO -> true
        ModoTema.CLARO -> false
        ModoTema.SISTEMA -> sistemaOscuro
    }
    val actual = temaPorId(if (usaOscuro) oscuro else claro) ?: TEMAS.first()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SelectorModoTema(modo, ajustes::cambiarTema)
        VistaPreviaTema(actual)
        if (modo != ModoTema.CLARO) {
            if (modo == ModoTema.SISTEMA) Text("De noche (tema oscuro)", fontWeight = FontWeight.Bold)
            CirculosTema(TEMAS.filter { it.oscuro }, oscuro, ajustes::cambiarTemaOscuro)
        }
        if (modo != ModoTema.OSCURO) {
            if (modo == ModoTema.SISTEMA) Text("De día (tema claro)", fontWeight = FontWeight.Bold)
            CirculosTema(TEMAS.filter { !it.oscuro }, claro, ajustes::cambiarTemaClaro)
        }
    }
}
