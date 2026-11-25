package dev.colmenide.app.lenguajes

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.R
import dev.colmenide.app.terminal.TerminalesViewModel
import dev.colmenide.app.terminal.VistaTerminal
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.DialogoConfirmar

private fun espacio(l: Lenguaje): String = when {
    l.instalado && l.tamanoKib > 0 -> "%.0f MB".format(l.tamanoKib / 1024.0)
    l.instalado -> ""
    else -> "aprox. ${l.aproximadoMb} MB"
}

/** Tarjetas de los cinco lenguajes con Instalar/Quitar y la salida de `pkg` mientras dura. */
@Composable
fun ListaLenguajes(vm: LenguajesViewModel, terminales: TerminalesViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val revision by terminales.revision.collectAsStateWithLifecycle()
    var quitando by remember { mutableStateOf<Lenguaje?>(null) }
    var instalando by remember { mutableStateOf<Lenguaje?>(null) }
    val contexto = LocalContext.current
    val enCurso = ui.enCurso
    LaunchedEffect(enCurso?.sesion) {
        if (enCurso != null) terminales.seguir(enCurso.sesion, "pkg · ${enCurso.lenguaje}")
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ui.aviso?.let { aviso ->
            Row(
                Modifier.fillMaxWidth().background(Colores.ambar.copy(alpha = 0.16f), RoundedCornerShape(10.dp)).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(aviso, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                TextButton(onClick = vm::descartarAviso) { Text("Cerrar") }
            }
        }
        ui.salidaFallida?.let { salida ->
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Qué dijo pkg", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Salida de pkg", salida))
                        Toast.makeText(contexto, "Salida copiada.", Toast.LENGTH_SHORT).show()
                    }) { Text("Copiar") }
                }
                Box(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    Text(salida, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!ui.cargado) Text("Leyendo qué lenguajes hay instalados…")
        ui.lenguajes.forEach { l ->
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.nombre, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            (if (l.instalado) "Instalado" + (l.version?.let { " · $it" } ?: "") else "No instalado") +
                                espacio(l).let { if (it.isEmpty()) "" else " · $it" },
                            color = if (l.instalado) Colores.exito else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    when {
                        enCurso?.lenguaje == l.id -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        !l.instalado -> Button(onClick = { instalando = l }, enabled = enCurso == null) { Text("Instalar") }
                        l.quitable -> OutlinedButton(onClick = { quitando = l }, enabled = enCurso == null) { Text("Quitar") }
                        else -> Text("Lo usa ColmenIDE", style = MaterialTheme.typography.bodySmall)
                    }
                }
                DESCRIPCIONES[l.id]?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text("Paquetes: ${l.paquetes.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (enCurso != null) {
            Text(
                (if (enCurso.instalando) "Instalando" else "Quitando") + "… puede tardar varios minutos. Puedes salir de la app: sigue en Termux.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = vm::cancelar) { Text("Cancelar") }
            Box(Modifier.fillMaxWidth().height(220.dp)) {
                AndroidView(
                    factory = { VistaTerminal(it) },
                    update = { v ->
                        revision.let { }
                        val m = terminales.motor(enCurso.sesion)
                        if (v.motor !== m) v.motor = m
                        v.alEscribir = { datos -> terminales.escribir(enCurso.sesion, datos) }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    instalando?.let { l ->
        DialogoConfirmar(
            titulo = "¿Instalar ${l.nombre}?",
            mensaje = "Se descargan ${l.paquetes.joinToString(", ")} (aprox. ${l.aproximadoMb} MB). Hace falta internet.",
            confirmar = "Instalar",
            alCancelar = { instalando = null },
            alConfirmar = { instalando = null; vm.instalar(l.id) },
        )
    }
    quitando?.let { l ->
        DialogoConfirmar(
            titulo = "¿Quitar ${l.nombre}?",
            mensaje = if (l.id == "ayuda-python") {
                "Se borran Pyrefly y Ruff de Termux. Podrás instalarla otra vez."
            } else {
                "Se borran ${l.paquetes.joinToString(", ")} de Termux. Tus proyectos no se tocan; podrás instalarlo otra vez."
            },
            confirmar = "Quitar",
            alCancelar = { quitando = null },
            alConfirmar = { quitando = null; vm.quitar(l.id) },
        )
    }
}

@Composable
fun PantallaLenguajes(vm: LenguajesViewModel, terminales: TerminalesViewModel, alAtras: () -> Unit) {
    LaunchedEffect(Unit) { vm.recargar() }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(R.drawable.ic_arrow_back, "Volver", onClick = alAtras)
                Text("Lenguajes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Colores.miel, modifier = Modifier.weight(1f))
                BotonIcono(R.drawable.ic_refresh, "Volver a leer", onClick = vm::recargar)
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                ListaLenguajes(vm, terminales)
            }
        }
    }
}
