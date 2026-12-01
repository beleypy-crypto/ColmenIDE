package dev.colmenide.app.configuracion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.puente.EstadoPuente
import dev.colmenide.app.termux.TermuxAndroid
import dev.colmenide.app.ui.Colores

private const val COMANDO_APPS_EXTERNAS =
    "mkdir -p ~/.termux && echo \"allow-external-apps = true\" >> ~/.termux/termux.properties && termux-reload-settings"

private fun Context.abrir(intent: Intent) {
    runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(this, "No se pudo abrir: ${it.message}", Toast.LENGTH_LONG).show() }
}

private fun Context.abrirTermux() {
    val intent = packageManager.getLaunchIntentForPackage(TermuxAndroid.PAQUETE)
    if (intent != null) abrir(intent) else Toast.makeText(this, "Termux no está instalado.", Toast.LENGTH_LONG).show()
}

private fun Context.copiar(texto: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("ColmenIDE", texto))
    Toast.makeText(this, "Copiado", Toast.LENGTH_SHORT).show()
}

@Composable
fun PantallaConfiguracion(vm: ConfiguracionViewModel, lenguajes: @Composable () -> Unit = {}) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val estadoPuente by vm.estadoPuente.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.recomprobar() }
    LifecycleResumeEffect(Unit) {
        vm.recomprobar()
        onPauseOrDispose { }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Configuración de ColmenIDE", style = MaterialTheme.typography.titleMedium, color = Colores.miel)
        Text("Paso ${ui.paso.numero} de ${Paso.TOTAL}", style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(
            progress = { (ui.paso.numero - 1) / Paso.TOTAL.toFloat() },
            modifier = Modifier.fillMaxWidth(),
        )

        when (ui.paso) {
            Paso.INSTALAR_TERMUX -> Paso(
                titulo = "Instala Termux",
                texto = "ColmenIDE usa Termux para ejecutar Python, Git y los demás lenguajes. " +
                    "Instálalo desde F-Droid. La versión de Play Store no sirve.",
            ) {
                Principal("Abrir F-Droid") { contexto.abrir(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/com.termux/"))) }
                Secundario("Ya lo instalé") { vm.recomprobar() }
            }

            Paso.ABRIR_TERMUX -> Paso(
                titulo = "Abre Termux una vez",
                texto = "La primera vez Termux tarda un poco en prepararse. Ábrelo, espera a que aparezca el símbolo $ " +
                    "y luego vuelve a ColmenIDE.",
            ) {
                Principal("Abrir Termux") { contexto.abrirTermux() }
                Secundario("Hecho") { vm.marcarHecho(Paso.ABRIR_TERMUX) }
            }

            Paso.PERMITIR_APPS_EXTERNAS -> Paso(
                titulo = "Permite que ColmenIDE use Termux",
                texto = "Copia este comando, pégalo en Termux (mantén pulsado y elige Pegar) y pulsa Enter:",
            ) {
                Text(
                    COMANDO_APPS_EXTERNAS,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(12.dp),
                )
                Principal("Copiar el comando") { contexto.copiar(COMANDO_APPS_EXTERNAS) }
                Secundario("Abrir Termux") { contexto.abrirTermux() }
                Secundario("Hecho") { vm.marcarHecho(Paso.PERMITIR_APPS_EXTERNAS) }
            }

            Paso.PERMISO_COMANDOS -> Paso(
                titulo = "Da permiso a ColmenIDE",
                texto = "ColmenIDE necesita el permiso «Ejecutar comandos en el entorno de Termux» para instalar y " +
                    "arrancar el puente. Si no aparece la ventana, ábrelo en los ajustes de la app: Permisos → " +
                    "Permisos adicionales.",
            ) {
                Principal("Dar permiso") { permiso.launch(TermuxAndroid.PERMISO) }
                Secundario("Abrir ajustes de ColmenIDE") {
                    contexto.abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", contexto.packageName, null)))
                }
            }

            Paso.PROCESOS_SECUNDARIOS -> Paso(
                titulo = "Que Android no corte las compilaciones",
                texto = "1. Si no ves «Opciones de desarrollador» en Ajustes: Ajustes → Acerca del teléfono → " +
                    "Información de software → toca 7 veces «Número de compilación».\n" +
                    "2. En Opciones de desarrollador, activa «Desactivar restricciones de procesos secundarios».",
            ) {
                Principal("Abrir opciones de desarrollador") {
                    contexto.abrir(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                }
                Secundario("Hecho") { vm.marcarHecho(Paso.PROCESOS_SECUNDARIOS) }
            }

            Paso.BATERIA -> Paso(
                titulo = "Que Android no cierre ColmenIDE ni Termux",
                texto = "1. Pulsa el botón y permite que ColmenIDE funcione sin restricciones de batería.\n" +
                    "2. Para Termux: Ajustes → Aplicaciones → Termux → Batería → «Sin restricciones».\n" +
                    "3. Ajustes → Batería → Límites de uso en segundo plano → «Aplicaciones que nunca se " +
                    "suspenden» → añade Termux y ColmenIDE.",
            ) {
                Principal("Permitir para ColmenIDE") {
                    contexto.abrir(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${contexto.packageName}")))
                }
                Secundario("Hecho") { vm.marcarHecho(Paso.BATERIA) }
            }

            Paso.PAQUETES_BASE -> Paso(
                titulo = "Instala Python, uv y Git",
                texto = "ColmenIDE instalará Python, uv (para los paquetes de Python) y Git en Termux. Necesita internet y puede tardar varios " +
                    "minutos. No cierres Termux mientras tanto.",
            ) {
                if (ui.trabajando) Trabajando("Instalando Python, uv y Git…")
                else Principal("Instalar") { vm.instalarPaquetes() }
            }

            Paso.PUENTE -> Paso(
                titulo = "Instala el puente",
                texto = "El puente es el pequeño programa que conecta ColmenIDE con Termux. ColmenIDE lo instala y " +
                    "lo arranca sola.",
            ) {
                if (ui.trabajando) Trabajando((estadoPuente as? EstadoPuente.Trabajando)?.paso ?: "Preparando…")
                else Principal("Instalar y conectar") { vm.instalarPuente() }
            }

            Paso.LENGUAJES -> Paso(
                titulo = "Elige tus lenguajes",
                texto = "Python ya está listo. Instala los demás lenguajes que vayas a usar; cada uno necesita internet " +
                    "y espacio. Puedes hacerlo ahora o más tarde desde Ajustes → Lenguajes.",
            ) {
                lenguajes()
                Principal("Siguiente") { vm.marcarHecho(Paso.LENGUAJES) }
            }

            Paso.TEMA -> Paso(
                titulo = "Elige tu tema",
                texto = "Así se verán el editor, la terminal y toda la app. Lo cambias cuando quieras en Ajustes → Apariencia.",
            ) {
                EleccionTema(vm.ajustes)
                Principal("Empezar a programar") { vm.marcarHecho(Paso.TEMA) }
            }

            Paso.LISTO -> Unit
        }

        if (ui.paso.numero > 1 && !ui.trabajando) {
            androidx.compose.material3.TextButton(onClick = vm::volver) { Text("Volver al paso anterior") }
        }

        ui.error?.let { error ->
            Text(
                error,
                color = Colores.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(12.dp),
            )
        }
    }
}

@Composable
private fun Paso(titulo: String, texto: String, acciones: @Composable () -> Unit) {
    Text(titulo, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Text(texto, style = MaterialTheme.typography.bodyLarge)
    Spacer(Modifier.height(4.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { acciones() }
}

@Composable
private fun Principal(texto: String, alPulsar: () -> Unit) {
    Button(onClick = alPulsar, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(texto) }
}

@Composable
private fun Secundario(texto: String, alPulsar: () -> Unit) {
    OutlinedButton(onClick = alPulsar, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(texto) }
}

@Composable
private fun Trabajando(texto: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp))
        Text(texto)
    }
}
