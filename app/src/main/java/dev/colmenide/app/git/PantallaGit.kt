package dev.colmenide.app.git

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.R
import dev.colmenide.app.terminal.TerminalesViewModel
import dev.colmenide.app.terminal.VistaTerminal
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.Icono
import kotlinx.coroutines.launch

private data class DiffAbierto(val ruta: String, val preparado: Boolean, val texto: String?)

/** Panel Git del proyecto: cambios, diff, preparar, commit, ramas, push y pull. */
@Composable
fun PantallaGit(
    vm: GitViewModel,
    terminales: TerminalesViewModel,
    proyecto: String,
    credenciales: () -> Credenciales?,
    alGuardarCredenciales: (Credenciales?) -> Unit,
    alAbrirArchivo: (String) -> Unit,
    alAtras: () -> Unit,
) {
    LaunchedEffect(proyecto) { vm.usarProyecto(proyecto) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val revision by terminales.revision.collectAsStateWithLifecycle()
    val alcance = rememberCoroutineScope()
    var mensaje by rememberSaveable(ui.commits) { mutableStateOf("") }
    var verRamas by remember { mutableStateOf(false) }
    var verCuenta by remember { mutableStateOf(false) }
    var diff by remember { mutableStateOf<DiffAbierto?>(null) }
    var cuenta by remember { mutableStateOf(credenciales()) }
    val estado = ui.estado

    fun conServidor(titulo: String, operacion: suspend () -> String?) {
        alcance.launch { operacion()?.let { terminales.seguir(it, titulo) } }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 820.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                BotonIcono(R.drawable.ic_arrow_back, "Volver al proyecto", onClick = alAtras)
                Column(Modifier.weight(1f)) {
                    Text("Git", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Colores.miel)
                    Text(proyecto, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (ui.ocupado) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                BotonIcono(R.drawable.ic_refresh, "Volver a leer el estado", enabled = !ui.ocupado) { vm.actualizar() }
                BotonIcono(R.drawable.ic_settings, "Cuenta de Git") { verCuenta = true }
            }
            HorizontalDivider()
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ui.aviso?.let { aviso ->
                    val bien = aviso == "Listo." || aviso == "Commit hecho."
                    Row(
                        Modifier.fillMaxWidth().background((if (bien) Colores.exito else Colores.ambar).copy(alpha = 0.16f), RoundedCornerShape(10.dp)).padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(aviso, modifier = Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = vm::descartarAviso) { Text("Cerrar") }
                    }
                }
                when {
                    !ui.cargado -> Text("Leyendo el estado de Git…")
                    estado == null -> {
                        Text("Este proyecto todavía no usa Git.", style = MaterialTheme.typography.bodyLarge)
                        Button(onClick = vm::iniciar, enabled = !ui.ocupado) { Text("Iniciar Git") }
                    }
                    else -> {
                        Row(
                            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(10.dp))
                                .clickable(onClickLabel = "Cambiar de rama") { verRamas = true }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icono(R.drawable.ic_fork_right, null, tint = Colores.ambar)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Rama: ${estado.rama ?: "(sin rama)"}", fontWeight = FontWeight.Bold)
                                Text(
                                    when {
                                        estado.commit == null -> "Sin commits todavía."
                                        estado.upstream == null -> "Sin servidor enlazado (se enlaza con el primer push)."
                                        estado.adelante == 0 && estado.atras == 0 -> "Al día con ${estado.upstream}."
                                        else -> "${estado.adelante} por subir · ${estado.atras} por bajar (${estado.upstream})"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Text("Cambiar", color = Colores.miel)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { conServidor("⇣ pull") { vm.pull() } }, enabled = !ui.ocupado && !ui.operando, modifier = Modifier.weight(1f)) {
                                Icono(R.drawable.ic_cloud_download, null); Spacer(Modifier.width(6.dp)); Text("Pull")
                            }
                            OutlinedButton(onClick = { conServidor("⇡ push") { vm.push() } }, enabled = !ui.ocupado && !ui.operando, modifier = Modifier.weight(1f)) {
                                Icono(R.drawable.ic_cloud_upload, null); Spacer(Modifier.width(6.dp)); Text("Push")
                            }
                        }
                        if (ui.operando) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Hablando con el servidor…", modifier = Modifier.weight(1f).padding(start = 8.dp))
                                TextButton(onClick = vm::detener) { Text("Detener") }
                            }
                        }
                        if (estado.fusionEnCurso) {
                            Text(
                                "Hay una fusión sin terminar. Cuando no queden archivos en conflicto, haz commit para terminarla.",
                                modifier = Modifier.fillMaxWidth().background(Colores.ambar.copy(alpha = 0.16f), RoundedCornerShape(10.dp)).padding(12.dp),
                            )
                        }
                        if (cuenta == null) {
                            Text(
                                "Para GitHub y otros servidores necesitas tu usuario y un token personal: toca el engranaje de arriba.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ui.ultimaSesion?.let { id ->
                            Text("Salida de la última operación", style = MaterialTheme.typography.titleSmall)
                            Box(Modifier.fillMaxWidth().height(200.dp)) {
                                AndroidView(
                                    factory = { VistaTerminal(it) },
                                    update = { v ->
                                        revision.let { }
                                        val m = terminales.motor(id)
                                        if (v.motor !== m) v.motor = m
                                        v.alEscribir = { datos -> terminales.escribir(id, datos) }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        val conflictos = estado.cambios.filter { it.conflicto }
                        val preparados = estado.cambios.filter { it.preparado }
                        val pendientes = estado.cambios.filter { it.pendiente && !it.conflicto }
                        if (estado.cambios.isEmpty() && !estado.fusionEnCurso) Text("No hay cambios. Todo está guardado en el último commit.")
                        Seccion("En conflicto", conflictos, preparado = false, color = Colores.error, accion = "Marcar como resuelto",
                            alAccion = { vm.preparar(listOf(it.ruta)) }, alVer = { diff = DiffAbierto(it.ruta, false, null) })
                        Seccion("Preparados para el commit", preparados, preparado = true, color = Colores.exito, accion = "Quitar",
                            alAccion = { vm.quitar(listOf(it.ruta)) }, alVer = { diff = DiffAbierto(it.ruta, true, null) })
                        if (pendientes.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Cambios", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                TextButton(onClick = vm::prepararTodo, enabled = !ui.ocupado) { Text("Preparar todo") }
                            }
                        }
                        Seccion(null, pendientes, preparado = false, color = Colores.ambar, accion = "Preparar",
                            alAccion = { vm.preparar(listOf(it.ruta)) }, alVer = { diff = DiffAbierto(it.ruta, false, null) })
                        OutlinedTextField(
                            value = mensaje,
                            onValueChange = { mensaje = it },
                            label = { Text("Mensaje del commit") },
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { vm.commit(mensaje.trim()) },
                            enabled = !ui.ocupado && !ui.operando && mensaje.isNotBlank() &&
                                (preparados.isNotEmpty() || (estado.fusionEnCurso && conflictos.isEmpty())),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Icono(R.drawable.ic_commit, null); Spacer(Modifier.width(8.dp)); Text("Hacer commit")
                        }
                        if (preparados.isEmpty() && pendientes.isNotEmpty() && !estado.fusionEnCurso) {
                            Text("Prepara al menos un archivo para poder hacer commit.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    diff?.let { d ->
        LaunchedEffect(d.ruta, d.preparado) {
            if (d.texto == null) diff = d.copy(texto = vm.diff(d.ruta, d.preparado))
        }
        DialogoDiff(d, alCerrar = { diff = null }, alAbrir = {
            diff = null
            alAbrirArchivo(d.ruta)
        })
    }
    if (verRamas && estado != null) {
        DialogoRamas(
            ramas = ui.ramas,
            actual = estado.rama,
            alCancelar = { verRamas = false },
            alCambiar = { verRamas = false; vm.cambiarRama(it) },
            alCrear = { verRamas = false; vm.crearRama(it) },
        )
    }
    if (ui.pideIdentidad) DialogoIdentidad(alCancelar = vm::cancelarIdentidad, alGuardar = vm::identidad)
    if (verCuenta) {
        DialogoCredenciales(
            actual = cuenta,
            alCancelar = { verCuenta = false },
            alGuardar = {
                verCuenta = false
                alGuardarCredenciales(it)
                cuenta = it
            },
            alBorrar = {
                verCuenta = false
                alGuardarCredenciales(null)
                cuenta = null
            },
        )
    }
}

@Composable
private fun Seccion(
    titulo: String?,
    cambios: List<CambioGit>,
    preparado: Boolean,
    color: Color,
    accion: String,
    alAccion: (CambioGit) -> Unit,
    alVer: (CambioGit) -> Unit,
) {
    if (cambios.isEmpty()) return
    Column {
        if (titulo != null) Text(titulo, style = MaterialTheme.typography.titleSmall)
        cambios.forEach { c ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClickLabel = "Ver los cambios de ${c.ruta}") { alVer(c) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("●", color = color, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.ruta, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(c.descripcion() + (c.original?.let { " (antes $it)" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { alAccion(c) }) { Text(accion) }
            }
        }
        if (preparado) Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun DialogoDiff(d: DiffAbierto, alCerrar: () -> Unit, alAbrir: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(d.ruta.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            val texto = d.texto
            when {
                texto == null -> CircularProgressIndicator()
                texto.isBlank() -> Text("No hay diferencias que mostrar.")
                else -> LazyColumn(Modifier.heightIn(max = 460.dp).horizontalScroll(rememberScrollState())) {
                    items(lineasDiff(texto)) { l ->
                        val (fondo, letra) = when (l.tipo) {
                            TipoLinea.AGREGADA -> Colores.exito.copy(alpha = 0.18f) to Colores.exito
                            TipoLinea.QUITADA -> Colores.error.copy(alpha = 0.18f) to Colores.error
                            TipoLinea.CABECERA -> Color.Transparent to Colores.miel
                            TipoLinea.CONTEXTO -> Color.Transparent to MaterialTheme.colorScheme.onSurface
                        }
                        Text(
                            l.texto.ifEmpty { " " },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = letra,
                            softWrap = false,
                            modifier = Modifier.background(fondo).padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alAbrir) { Text("Abrir en el editor") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

@Composable
private fun DialogoRamas(ramas: List<Rama>, actual: String?, alCancelar: () -> Unit, alCambiar: (String) -> Unit, alCrear: (String) -> Unit) {
    var nueva by remember { mutableStateOf("") }
    val error = if (nueva.isEmpty()) null else validarRama(nueva) ?: if (ramas.any { it.nombre == nueva }) "Ya hay una rama con ese nombre." else null
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Ramas") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                ramas.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = !r.actual) { alCambiar(r.nombre) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (r.actual) "● " else "   ", color = Colores.ambar)
                        Text(r.nombre, fontWeight = if (r.actual) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                if (ramas.isEmpty()) Text("Rama actual: ${actual ?: "(ninguna)"}. Haz un commit para poder crear otras.")
                OutlinedTextField(
                    value = nueva,
                    onValueChange = { nueva = it },
                    label = { Text("Nueva rama") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = { if (error != null) Text(error) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { alCrear(nueva) }, enabled = nueva.isNotEmpty() && error == null) { Text("Crear y cambiar") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cerrar") } },
    )
}

@Composable
private fun DialogoIdentidad(alCancelar: () -> Unit, alGuardar: (String, String) -> Unit) {
    var nombre by remember { mutableStateOf("") }
    var correo by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("¿Quién hace los commits?") },
        text = {
            Column {
                Text("Git guarda un nombre y un correo con cada commit. Se usan en todos tus proyectos.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(nombre, { nombre = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                OutlinedTextField(
                    correo,
                    { correo = it.trim() },
                    label = { Text("Correo") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { alGuardar(nombre.trim(), correo) }, enabled = nombre.isNotBlank() && "@" in correo) { Text("Guardar y hacer commit") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}
