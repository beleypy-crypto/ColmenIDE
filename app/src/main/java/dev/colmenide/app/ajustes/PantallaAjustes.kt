package dev.colmenide.app.ajustes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.Ajustes
import dev.colmenide.app.ModoTema
import dev.colmenide.app.R
import dev.colmenide.app.git.Credenciales
import dev.colmenide.app.git.DialogoCredenciales
import dev.colmenide.app.puente.EstadoPuente
import dev.colmenide.app.puente.PuenteViewModel
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.DialogoConfirmar
import dev.colmenide.app.ui.Icono

@Composable
fun PantallaAjustes(
    ajustes: Ajustes,
    puente: PuenteViewModel,
    credenciales: () -> Credenciales?,
    alGuardarCredenciales: (Credenciales?) -> Unit,
    alLenguajes: () -> Unit,
    alPuente: () -> Unit,
    alRepetirConfiguracion: () -> Unit,
    alAtras: () -> Unit,
) {
    val contexto = LocalContext.current
    val tamano by ajustes.tamanoLetra.collectAsStateWithLifecycle()
    val tema by ajustes.tema.collectAsStateWithLifecycle()
    val estadoPuente by puente.estado.collectAsStateWithLifecycle()
    var cuenta by remember { mutableStateOf(credenciales()) }
    var verCuenta by remember { mutableStateOf(false) }
    var repetir by remember { mutableStateOf(false) }
    val versionApp = remember {
        runCatching { contexto.packageManager.getPackageInfo(contexto.packageName, 0).versionName }.getOrNull() ?: "?"
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(R.drawable.ic_arrow_back, "Volver", onClick = alAtras)
                Text("Ajustes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Colores.miel)
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Seccion("Editor y terminal") {
                    Text("Tamaño de letra: ${"%.1f".format(tamano).removeSuffix(",0").removeSuffix(".0")}")
                    Slider(
                        value = tamano,
                        onValueChange = ajustes::cambiarTamano,
                        valueRange = Ajustes.MINIMO..Ajustes.MAXIMO,
                        steps = ((Ajustes.MAXIMO - Ajustes.MINIMO) * 2).toInt() - 1,
                    )
                    Text("def hola():  # Así se verá el código", fontFamily = FontFamily.Monospace, fontSize = tamano.sp)
                }
                Seccion("Tema") {
                    listOf(ModoTema.OSCURO to "Oscuro", ModoTema.CLARO to "Claro", ModoTema.SISTEMA to "El del teléfono").forEach { (modo, nombre) ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = tema == modo, role = Role.RadioButton) { ajustes.cambiarTema(modo) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = tema == modo, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(nombre)
                        }
                    }
                }
                Seccion("Cuenta de Git") {
                    Fila(
                        icono = R.drawable.ic_fork_right,
                        titulo = cuenta?.let { "Usuario: ${it.usuario}" } ?: "Sin cuenta guardada",
                        detalle = "Usuario y token personal para push, pull y clonar por HTTPS.",
                    ) { verCuenta = true }
                }
                Seccion("Lenguajes") {
                    Fila(R.drawable.ic_code, "Instalar o quitar lenguajes", "Python, JavaScript, Java, C++ y Rust.", alLenguajes)
                }
                Seccion("Puente") {
                    Fila(
                        R.drawable.ic_hub,
                        when (val e = estadoPuente) {
                            is EstadoPuente.Listo -> "Conectado · puente ${e.version}"
                            is EstadoPuente.Trabajando -> "Trabajando…"
                            is EstadoPuente.Fallo -> "Con problemas"
                            else -> "Sin comprobar"
                        },
                        "Probar, reconectar, reinstalar y copiar el registro.",
                        alPuente,
                    )
                    Fila(R.drawable.ic_refresh, "Repetir la configuración", "Vuelve a los pasos de Termux desde el principio.") { repetir = true }
                }
                Seccion("Acerca de") {
                    Text("ColmenIDE $versionApp" + ((estadoPuente as? EstadoPuente.Listo)?.let { " · puente ${it.version}" } ?: ""))
                    Text("Software de terceros:", style = MaterialTheme.typography.bodySmall)
                    LICENCIAS.forEach { l ->
                        Text("• ${l.nombre} — ${l.licencia}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (verCuenta) {
        DialogoCredenciales(
            actual = cuenta,
            alCancelar = { verCuenta = false },
            alGuardar = { verCuenta = false; alGuardarCredenciales(it); cuenta = it },
            alBorrar = { verCuenta = false; alGuardarCredenciales(null); cuenta = null },
        )
    }
    if (repetir) {
        DialogoConfirmar(
            titulo = "¿Repetir la configuración?",
            mensaje = "Volverás a los pasos de Termux. Tus proyectos no se tocan.",
            confirmar = "Repetir",
            alCancelar = { repetir = false },
            alConfirmar = { repetir = false; alRepetirConfiguracion() },
        )
    }
}

@Composable
private fun Seccion(titulo: String, contenido: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        contenido()
    }
}

@Composable
private fun Fila(icono: Int, titulo: String, detalle: String, alTocar: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = alTocar), verticalAlignment = Alignment.CenterVertically) {
        Icono(icono, null, tint = Colores.ambar)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo)
            Text(detalle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icono(R.drawable.ic_keyboard_arrow_right, null)
    }
}
