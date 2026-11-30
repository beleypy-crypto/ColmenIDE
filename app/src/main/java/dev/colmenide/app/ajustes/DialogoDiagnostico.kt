package dev.colmenide.app.ajustes

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.colmenide.app.lenguajes.Comprobacion
import dev.colmenide.app.lenguajes.informeDeDiagnostico
import dev.colmenide.app.puente.ErrorPuente
import dev.colmenide.app.ui.Colores

/** «Comprobar la instalación»: qué hay y qué falta para la ayuda de Python, con «Copiar informe». */
@Composable
fun DialogoDiagnostico(comprobar: suspend () -> List<Comprobacion>, versionApp: String, versionPuente: String?, alCerrar: () -> Unit) {
    var resultado by remember { mutableStateOf<List<Comprobacion>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val contexto = LocalContext.current
    LaunchedEffect(Unit) {
        try {
            resultado = comprobar()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: ErrorPuente) {
            error = if (e.codigo == "METODO_DESCONOCIDO") "El puente es de una versión anterior: reinstálalo desde Ajustes → Puente." else e.message ?: "No se pudo comprobar."
        } catch (e: Exception) {
            error = "No se pudo comprobar (respuesta inesperada del puente)."
        }
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Instalación de Python") },
        text = {
            Column {
                when {
                    error != null -> Text(error!!, color = Colores.error)
                    resultado == null -> {
                        Text("Comprobando en Termux…")
                        CircularProgressIndicator(Modifier.padding(16.dp))
                    }
                    else -> {
                        resultado!!.forEach { c ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Row {
                                    Text(if (c.ok) "✓ " else "✗ ", color = if (c.ok) Colores.exito else Colores.error)
                                    Text(c.nombre, style = MaterialTheme.typography.titleSmall)
                                }
                                Text(c.detalle, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            }
                        }
                        val faltan = resultado!!.filter { !it.ok }
                        Text(
                            if (faltan.isEmpty()) "Todo listo: las sugerencias y los errores de Python deberían funcionar."
                            else "Falta algo. Se puede instalar en Ajustes → Lenguajes → Python.",
                            modifier = Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row {
                resultado?.let { r ->
                    TextButton(onClick = {
                        val informe = informeDeDiagnostico(r, versionApp, versionPuente)
                        contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Informe de ColmenIDE", informe))
                        Toast.makeText(contexto, "Informe copiado.", Toast.LENGTH_SHORT).show()
                    }) { Text("Copiar informe") }
                }
                TextButton(onClick = alCerrar) { Text("Cerrar") }
            }
        },
    )
}
