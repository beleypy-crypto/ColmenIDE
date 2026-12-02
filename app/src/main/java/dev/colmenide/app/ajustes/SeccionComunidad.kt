package dev.colmenide.app.ajustes

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.comunidad.ComprobadorVersiones
import dev.colmenide.app.comunidad.DatosInforme
import dev.colmenide.app.comunidad.ResultadoComprobacion
import dev.colmenide.app.comunidad.textoInforme
import dev.colmenide.app.comunidad.urlInforme
import kotlinx.coroutines.launch

/** «Buscar actualizaciones» y «Reportar un fallo», en Ajustes → Acerca de. */
@Composable
fun SeccionComunidad(versiones: ComprobadorVersiones?, alAbrirWeb: (String) -> Unit, datos: (() -> DatosInforme)?) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    var buscando by remember { mutableStateOf(false) }
    var resultado by remember { mutableStateOf<String?>(null) }
    var informe by remember { mutableStateOf<String?>(null) }
    val novedad = versiones?.novedad?.collectAsStateWithLifecycle()?.value

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (versiones != null) {
            OutlinedButton(
                onClick = {
                    buscando = true
                    alcance.launch {
                        resultado = when (versiones.comprobar(forzar = true)) {
                            ResultadoComprobacion.NOVEDAD -> null
                            ResultadoComprobacion.AL_DIA -> "Tienes la última versión."
                            ResultadoComprobacion.SIN_CONEXION -> "No se pudo consultar GitHub. Revisa la conexión."
                            ResultadoComprobacion.GITHUB_NO_RESPONDE -> "GitHub no respondió ahora (puede estar limitando consultas). Prueba más tarde."
                            ResultadoComprobacion.NO_TOCA -> null
                        }
                        buscando = false
                    }
                },
                enabled = !buscando,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(if (buscando) "Buscando…" else "Buscar actualizaciones") }
        }
        if (datos != null) {
            OutlinedButton(onClick = { informe = textoInforme(datos()) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text("Reportar un fallo")
            }
        }
    }
    novedad?.let { v ->
        Row(Modifier.fillMaxWidth()) {
            Text("Hay una versión nueva: ${v.version}", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { alAbrirWeb(v.apk ?: v.pagina) }) { Text("Descargar") }
        }
    }
    resultado?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }

    informe?.let { texto ->
        AlertDialog(
            onDismissRequest = { informe = null },
            title = { Text("Reportar un fallo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Se abrirá GitHub con este informe ya escrito; cuenta qué pasó y envíalo. Será público: revisa que no " +
                            "haya nada privado (las claves y los tokens conocidos se quitan solos, pero échale un vistazo).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                        Text(texto, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { informe = null; alAbrirWeb(urlInforme(texto)) }) { Text("Abrir GitHub") } },
            dismissButton = {
                TextButton(onClick = {
                    contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Informe de ColmenIDE", texto))
                    Toast.makeText(contexto, "Informe copiado.", Toast.LENGTH_SHORT).show()
                }) { Text("Copiar") }
            },
        )
    }
}
