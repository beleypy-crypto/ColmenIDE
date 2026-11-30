package dev.colmenide.app.puente

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.R
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores

@Composable
fun PantallaPuente(vm: PuenteViewModel, alRepetirConfiguracion: () -> Unit, alAtras: (() -> Unit)? = null) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val estado by vm.estado.collectAsStateWithLifecycle()
    val conexion by vm.conexion.collectAsStateWithLifecycle()
    val registro by vm.registro.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    var verRegistro by rememberSaveable { mutableStateOf(false) }

    val (color, titulo, detalle) = when {
        estado is EstadoPuente.Listo && conexion == EstadoConexion.Conectado ->
            Triple(Colores.exito, "Conectado", "Puente ${(estado as EstadoPuente.Listo).version}")
        estado is EstadoPuente.Listo ->
            Triple(Colores.error, "Se perdió la conexión", "Pulsa «Reconectar».")
        estado is EstadoPuente.Trabajando -> Triple(Colores.ambar, "Trabajando…", (estado as EstadoPuente.Trabajando).paso)
        estado is EstadoPuente.Fallo -> (estado as EstadoPuente.Fallo).let { Triple(Colores.error, it.mensaje, it.pista) }
        else -> Triple(Colores.ambar, "Sin comprobar", "Pulsa «Reconectar».")
    }

    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (alAtras != null) BotonIcono(R.drawable.ic_arrow_back, "Volver", onClick = alAtras)
            Text("Puente", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Colores.miel)
        }

        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (estado is EstadoPuente.Trabajando || ui.ocupado) CircularProgressIndicator(Modifier.size(22.dp))
            else Text("●", color = color, fontSize = 22.sp)
            Column {
                Text(titulo, fontWeight = FontWeight.Bold, color = color)
                Text(detalle, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Button(onClick = vm::probar, enabled = !ui.probando && !ui.ocupado, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text(if (ui.probando) "Probando…" else "Probar")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = vm::reconectar, enabled = !ui.ocupado, modifier = Modifier.weight(1f)) { Text("Reconectar") }
            OutlinedButton(onClick = vm::reinstalar, enabled = !ui.ocupado, modifier = Modifier.weight(1f)) { Text("Reinstalar el puente") }
        }
        OutlinedButton(
            onClick = {
                vm.copiarRegistro { texto ->
                    contexto.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("Registro de ColmenIDE", texto))
                    Toast.makeText(contexto, "Registro copiado. Pégalo en el chat para enviarlo.", Toast.LENGTH_LONG).show()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Copiar registro") }

        // Si el puente se cae y se reconecta a cada rato, casi siempre es el teléfono aparcando (congelando) Termux.
        Text("¿El puente se corta a cada rato?", fontWeight = FontWeight.Bold)
        Text(
            "Android congela las apps que considera aparcadas (a los ~10 s) y con ellas el puente. Prueba, en este orden: " +
                "1) Opciones de desarrollador → «Suspender ejecución de apps en caché»: desactívala. " +
                "2) Opciones de desarrollador → «Desactivar restricciones de procesos secundarios»: actívala. " +
                "3) Termux y ColmenIDE en «Sin restricciones» de batería y fijadas en recientes. " +
                "Después pulsa «Reconectar».",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { abrirAjuste(contexto, android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, null) },
                modifier = Modifier.weight(1f),
            ) { Text("Opciones de desarrollador") }
            OutlinedButton(
                onClick = { abrirAjuste(contexto, android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, null) },
                modifier = Modifier.weight(1f),
            ) { Text("Ahorro de batería") }
        }
        OutlinedButton(
            onClick = { abrirAjuste(contexto, android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "com.termux") },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Ajustes de Termux") }
        val enSesion by vm.puenteEnSesion.collectAsStateWithLifecycle()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Arrancar el puente como sesión de Termux (experimental)", fontWeight = FontWeight.Bold)
                Text(
                    "Prueba esto si aun así se corta: algunos teléfonos tratan mejor a una sesión que a una tarea en segundo plano. " +
                        "Se aplica la próxima vez que arranque el puente (con «Reinstalar el puente» arranca ya).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.Switch(checked = enSesion, onCheckedChange = vm::cambiarPuenteEnSesion)
        }

        ui.pasos.forEach { paso ->
            val (icono, colorPaso) = when (paso.resultado) {
                ResultadoPaso.OK -> "✅" to Colores.exito
                ResultadoPaso.FALLO -> "❌" to Colores.error
                ResultadoPaso.NO_EJECUTADO -> "⏸" to MaterialTheme.colorScheme.onSurfaceVariant
                ResultadoPaso.INFO -> "ℹ️" to Colores.miel
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(icono, fontSize = 20.sp)
                Column {
                    Text(paso.nombre, fontWeight = FontWeight.Bold, color = colorPaso)
                    Text(paso.detalle, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        TextButton(onClick = { verRegistro = !verRegistro }) { Text(if (verRegistro) "Ocultar registro" else "Ver registro") }
        if (verRegistro) {
            Text(
                registro.takeLast(80).joinToString("\n").ifBlank { "(vacío)" },
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(8.dp)).padding(10.dp),
            )
        }
        TextButton(onClick = alRepetirConfiguracion) { Text("Repetir la configuración") }
    }
}

/** Abre una pantalla de ajustes de Android (con [paquete] si es la de una app); si el teléfono no la tiene, avisa. */
private fun abrirAjuste(contexto: android.content.Context, accion: String, paquete: String?) {
    val intent = android.content.Intent(accion).apply {
        if (paquete != null) data = android.net.Uri.fromParts("package", paquete, null)
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        contexto.startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        Toast.makeText(contexto, "Tu teléfono no tiene esa pantalla. Búscala en Ajustes (para las Opciones de desarrollador: toca 7 veces «Número de compilación» en Acerca del teléfono).", Toast.LENGTH_LONG).show()
    }
}
