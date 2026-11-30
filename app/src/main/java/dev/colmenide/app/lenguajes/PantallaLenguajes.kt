package dev.colmenide.app.lenguajes

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import dev.colmenide.app.ui.Icono

private fun espacio(l: Lenguaje): String = when {
    l.instalado && l.tamanoKib > 0 -> "%.0f MB".format(l.tamanoKib / 1024.0)
    l.instalado -> ""
    else -> "aprox. ${l.aproximadoMb} MB"
}

private fun estado(instalado: Boolean, version: String?, espacio: String): String =
    (if (instalado) "Instalado" + (version?.let { " · $it" } ?: "") else "No instalado") +
        espacio.let { if (it.isEmpty()) "" else " · $it" }

/** Lo que se confirma antes de instalar o quitar. */
private data class Pedido(val id: String, val nombre: String, val complemento: Boolean, val instalar: Boolean, val mensaje: String)

/**
 * Los lenguajes; al tocar uno («Python ›») se ve el lenguaje con su botón y, debajo, sus
 * complementos para el editor (Pyright, Ruff…), cada uno con el suyo.
 */
@Composable
fun ListaLenguajes(vm: LenguajesViewModel, terminales: TerminalesViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val revision by terminales.revision.collectAsStateWithLifecycle()
    var pedido by remember { mutableStateOf<Pedido?>(null) }
    var abierto by rememberSaveable { mutableStateOf<String?>(null) }
    val contexto = LocalContext.current
    val enCurso = ui.enCurso
    LaunchedEffect(enCurso?.sesion) {
        if (enCurso != null) terminales.seguir(enCurso.sesion, (if (enCurso.instalando) "Instalar" else "Quitar") + " · ${nombreDe(enCurso.id)}")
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
                    Text("Qué dijo la instalación", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Salida", salida))
                        Toast.makeText(contexto, "Salida copiada.", Toast.LENGTH_SHORT).show()
                    }) { Text("Copiar") }
                }
                Box(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    Text(salida, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!ui.cargado) Text("Leyendo qué lenguajes hay instalados…")
        val elegido = ui.lenguajes.firstOrNull { it.id == abierto }
        if (elegido == null) {
            ui.lenguajes.forEach { l ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Ver ${l.nombre} y sus complementos") { abierto = l.id }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(l.nombre, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            estado(l.instalado, l.version, espacio(l)) +
                                if (l.complementos.isNotEmpty()) " · ${l.complementos.count { it.instalado }} de ${l.complementos.size} complementos" else "",
                            color = if (l.instalado) Colores.exito else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (enCurso != null && (enCurso.id == l.id || l.complementos.any { it.id == enCurso.id })) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    Icono(R.drawable.ic_keyboard_arrow_right, null)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(R.drawable.ic_arrow_back, "Volver a los lenguajes") { abierto = null }
                Text(elegido.nombre, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Colores.miel)
            }
            Text("Lenguaje", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Tarjeta(
                titulo = elegido.nombre,
                estado = estado(elegido.instalado, elegido.version, espacio(elegido)),
                instalado = elegido.instalado,
                detalle = "Paquetes: ${elegido.paquetes.joinToString(", ")}",
                ocupado = enCurso?.id == elegido.id,
                libre = enCurso == null,
                accion = when {
                    !elegido.instalado -> "Instalar"
                    elegido.quitable -> "Quitar"
                    else -> null
                },
                nota = if (elegido.instalado && !elegido.quitable) "Lo usa ColmenIDE" else null,
            ) {
                pedido = if (!elegido.instalado) {
                    Pedido(elegido.id, elegido.nombre, false, true, "Se descargan ${elegido.paquetes.joinToString(", ")} (aprox. ${elegido.aproximadoMb} MB). Hace falta internet.")
                } else {
                    Pedido(
                        elegido.id, elegido.nombre, false, false,
                        "Se borran ${elegido.paquetes.joinToString(", ")} de Termux. Tus proyectos no se tocan; podrás instalarlo otra vez." +
                            if (elegido.id == "javascript") " Ojo: Pyright (el motor de Python del editor) usa Node y dejará de funcionar mientras no lo vuelvas a instalar." else "",
                    )
                }
            }
            Text("Complementos", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (elegido.complementos.isEmpty()) {
                Text("${elegido.nombre} todavía no tiene complementos en ColmenIDE.", style = MaterialTheme.typography.bodyMedium)
            }
            elegido.complementos.forEach { c ->
                Tarjeta(
                    titulo = c.nombre,
                    estado = estado(c.instalado, c.version, if (c.instalado) "" else "aprox. ${c.aproximadoMb} MB"),
                    instalado = c.instalado,
                    detalle = c.descripcion,
                    ocupado = enCurso?.id == c.id,
                    libre = enCurso == null && elegido.instalado,
                    accion = if (c.instalado) "Quitar" else "Instalar",
                    nota = null,
                ) {
                    pedido = if (!c.instalado) {
                        Pedido(c.id, c.nombre, true, true, "Se descarga ${c.nombre} (aprox. ${c.aproximadoMb} MB). Hace falta internet.")
                    } else {
                        Pedido(c.id, c.nombre, true, false, "Se borra ${c.nombre}. El editor seguirá funcionando con lo que quede instalado.")
                    }
                }
            }
            if (!elegido.instalado && elegido.complementos.isNotEmpty()) {
                Text("Instala primero ${elegido.nombre} para poder añadir sus complementos.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (enCurso != null) {
            Text(
                (if (enCurso.instalando) "Instalando " else "Quitando ") + nombreDe(enCurso.id) +
                    "… puede tardar varios minutos. Puedes salir de la app: sigue en Termux.",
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

    pedido?.let { p ->
        DialogoConfirmar(
            titulo = (if (p.instalar) "¿Instalar " else "¿Quitar ") + p.nombre + "?",
            mensaje = p.mensaje,
            confirmar = if (p.instalar) "Instalar" else "Quitar",
            alCancelar = { pedido = null },
            alConfirmar = {
                pedido = null
                if (p.instalar) vm.instalar(p.id, p.complemento) else vm.quitar(p.id, p.complemento)
            },
        )
    }
}

/** Tarjeta de un lenguaje o complemento con su botón. */
@Composable
private fun Tarjeta(
    titulo: String,
    estado: String,
    instalado: Boolean,
    detalle: String,
    ocupado: Boolean,
    libre: Boolean,
    accion: String?,
    nota: String?,
    alPulsar: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(estado, color = if (instalado) Colores.exito else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            when {
                ocupado -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                accion == "Instalar" -> Button(onClick = alPulsar, enabled = libre) { Text(accion) }
                accion != null -> OutlinedButton(onClick = alPulsar, enabled = libre) { Text(accion) }
                nota != null -> Text(nota, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(detalle, style = MaterialTheme.typography.bodyMedium)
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
