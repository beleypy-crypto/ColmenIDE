package dev.colmenide.app.proyectos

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.R
import dev.colmenide.app.git.Credenciales
import dev.colmenide.app.git.nombreDesdeUrl
import dev.colmenide.app.git.validarUrlGit
import dev.colmenide.app.puente.EstadoConexion
import dev.colmenide.app.puente.EstadoPuente
import dev.colmenide.app.puente.PuenteViewModel
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.DialogoConfirmar
import dev.colmenide.app.ui.DialogoTexto
import dev.colmenide.app.ui.Icono

@Composable
fun PantallaInicio(
    vm: InicioViewModel,
    puente: PuenteViewModel,
    alAbrir: (String) -> Unit,
    alPuente: () -> Unit,
    alAjustes: () -> Unit = {},
    alQuitarProyecto: suspend (String) -> Unit = {},
    credenciales: () -> Credenciales? = { null },
    /** Versión nueva publicada en GitHub (o `null`): se avisa arriba con «Descargar» y «Ahora no». */
    novedad: dev.colmenide.app.comunidad.VersionPublicada? = null,
    alDescargarNovedad: (dev.colmenide.app.comunidad.VersionPublicada) -> Unit = {},
    alAhoraNo: () -> Unit = {},
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var creando by rememberSaveable { mutableStateOf(false) }
    var clonandoDialogo by rememberSaveable { mutableStateOf(false) }
    var renombrando by rememberSaveable { mutableStateOf<String?>(null) }
    var borrando by rememberSaveable { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ColmenIDE", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Colores.miel)
                Spacer(Modifier.weight(1f))
                EstadoDelPuente(puente, alPuente)
                BotonIcono(R.drawable.ic_settings, "Ajustes", onClick = alAjustes)
            }
            novedad?.let { v ->
                Spacer(Modifier.size(8.dp))
                androidx.compose.material3.Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)) {
                        Text("Hay una versión nueva: ${v.version}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            "Se instala encima de la que tienes y no pierdes nada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = alAhoraNo) { Text("Ahora no") }
                            TextButton(onClick = { alDescargarNovedad(v) }) { Text("Descargar") }
                        }
                    }
                }
            }
            Spacer(Modifier.size(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { creando = true },
                    enabled = !ui.ocupado,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    Icono(R.drawable.ic_add, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Nuevo proyecto")
                }
                OutlinedButton(
                    onClick = { clonandoDialogo = true },
                    enabled = !ui.ocupado,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) {
                    Icono(R.drawable.ic_download, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Clonar")
                }
            }
            ui.error?.let { error ->
                Row(
                    Modifier.padding(top = 12.dp).fillMaxWidth()
                        .background(Colores.error.copy(alpha = 0.15f), RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(error, modifier = Modifier.weight(1f), color = Colores.error)
                    TextButton(onClick = { vm.descartarError(); vm.recargar() }) { Text("Reintentar") }
                }
            }
            Row(Modifier.padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Proyectos", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (ui.ocupado) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                BotonIcono(R.drawable.ic_refresh, "Volver a cargar la lista", enabled = !ui.ocupado) { vm.recargar() }
            }
            when {
                !ui.cargado -> Text(
                    "Esperando al puente… Si tarda, toca el estado de arriba.",
                    modifier = Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                ui.proyectos.isEmpty() -> Text(
                    "Todavía no hay proyectos. Crea el primero con «Nuevo proyecto».",
                    modifier = Modifier.padding(vertical = 24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    items(ui.proyectos, key = { it.nombre }) { proyecto ->
                        FilaProyecto(
                            proyecto,
                            alAbrir = { alAbrir(proyecto.nombre) },
                            alRenombrar = { renombrando = proyecto.nombre },
                            alBorrar = { borrando = proyecto.nombre },
                        )
                    }
                }
            }
        }
    }

    if (creando) {
        DialogoNuevoProyecto(
            nombresUsados = ui.proyectos.map { it.nombre }.toSet(),
            alCancelar = { creando = false },
            alCrear = { nombre, plantilla ->
                creando = false
                vm.crear(nombre, plantilla, alAbrir)
            },
        )
    }
    if (clonandoDialogo) {
        DialogoClonar(
            nombresUsados = ui.proyectos.map { it.nombre }.toSet(),
            alCancelar = { clonandoDialogo = false },
            alClonar = { url, nombre ->
                clonandoDialogo = false
                vm.clonar(url, nombre, credenciales(), alAbrir)
            },
        )
    }
    ui.clonando?.let { progreso ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Clonando…") },
            text = {
                Column {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(progreso, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = { TextButton(onClick = vm::cancelarClon) { Text("Cancelar") } },
        )
    }
    renombrando?.let { viejo ->
        DialogoTexto(
            titulo = "Renombrar «$viejo»",
            etiqueta = "Nombre nuevo",
            inicial = viejo,
            confirmar = "Renombrar",
            validar = { validarNombre(it) ?: if (it != viejo && ui.proyectos.any { p -> p.nombre == it }) "Ya hay un proyecto con ese nombre." else null },
            alCancelar = { renombrando = null },
            alConfirmar = { nuevo ->
                renombrando = null
                if (nuevo != viejo) vm.renombrar(viejo, nuevo, antes = alQuitarProyecto)
            },
        )
    }
    borrando?.let { nombre ->
        DialogoConfirmar(
            titulo = "¿Borrar «$nombre»?",
            mensaje = "Se borran la carpeta y todos sus archivos. No se puede deshacer.",
            confirmar = "Borrar",
            alCancelar = { borrando = null },
            alConfirmar = {
                borrando = null
                vm.borrar(nombre, antes = alQuitarProyecto)
            },
        )
    }
}

@Composable
private fun FilaProyecto(proyecto: Proyecto, alAbrir: () -> Unit, alRenombrar: () -> Unit, alBorrar: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Abrir", onClick = alAbrir)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(R.drawable.ic_folder, null, tint = Colores.ambar)
        Spacer(Modifier.width(14.dp))
        Text(proyecto.nombre, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Box {
            BotonIcono(R.drawable.ic_more_vert, "Más opciones de ${proyecto.nombre}") { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Renombrar") },
                    leadingIcon = { Icono(R.drawable.ic_drive_file_rename, null) },
                    onClick = { menu = false; alRenombrar() },
                )
                DropdownMenuItem(
                    text = { Text("Borrar") },
                    leadingIcon = { Icono(R.drawable.ic_delete, null) },
                    onClick = { menu = false; alBorrar() },
                )
            }
        }
    }
}

@Composable
private fun DialogoNuevoProyecto(nombresUsados: Set<String>, alCancelar: () -> Unit, alCrear: (String, Plantilla) -> Unit) {
    var plantilla by rememberSaveable { mutableStateOf(Plantilla.PYTHON) }
    DialogoTexto(
        titulo = "Nuevo proyecto",
        etiqueta = "Nombre",
        confirmar = "Crear",
        validar = { validarNombre(it) ?: if (it in nombresUsados) "Ya hay un proyecto con ese nombre." else null },
        alCancelar = alCancelar,
        alConfirmar = { alCrear(it, plantilla) },
        extra = {
            Text("Plantilla", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Plantilla.entries.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .selectable(selected = p == plantilla, onClick = { plantilla = p }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = p == plantilla, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(p.titulo, style = MaterialTheme.typography.bodyLarge)
                            Text(p.descripcion, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
    )
}

/** Punto de color con el estado de la conexión; al tocarlo abre la pantalla Puente. */
@Composable
fun EstadoDelPuente(puente: PuenteViewModel, alPuente: () -> Unit) {
    val estado by puente.estado.collectAsStateWithLifecycle()
    val conexion by puente.conexion.collectAsStateWithLifecycle()
    val (color, texto) = when {
        estado is EstadoPuente.Listo && conexion == EstadoConexion.Conectado -> Colores.exito to "Conectado"
        estado is EstadoPuente.Trabajando -> Colores.ambar to "Conectando…"
        estado is EstadoPuente.Fallo -> Colores.error to "Con problemas"
        else -> Colores.error to "Sin conexión"
    }
    Row(
        Modifier.heightIn(min = 48.dp).clickable(onClickLabel = "Ver el estado del puente", onClick = alPuente).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("●", color = color, fontSize = 16.sp)
        Spacer(Modifier.width(6.dp))
        Text(texto, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun DialogoClonar(nombresUsados: Set<String>, alCancelar: () -> Unit, alClonar: (url: String, nombre: String) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    var nombre by rememberSaveable { mutableStateOf("") }
    var nombreTocado by rememberSaveable { mutableStateOf(false) }
    val errorUrl = if (url.isEmpty()) null else validarUrlGit(url)
    val nombreFinal = if (nombreTocado) nombre else nombreDesdeUrl(url).takeIf { url.isNotEmpty() }.orEmpty()
    val errorNombre = if (nombreFinal.isEmpty()) null else validarNombre(nombreFinal) ?: if (nombreFinal in nombresUsados) "Ya hay un proyecto con ese nombre." else null
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Clonar un repositorio") },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it.trim() },
                    label = { Text("Dirección (https://…)") },
                    singleLine = true,
                    isError = errorUrl != null,
                    supportingText = { if (errorUrl != null) Text(errorUrl) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = nombreFinal,
                    onValueChange = { nombre = it; nombreTocado = true },
                    label = { Text("Nombre de la carpeta") },
                    singleLine = true,
                    isError = errorNombre != null,
                    supportingText = { if (errorNombre != null) Text(errorNombre) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Text(
                    "Para repositorios privados, guarda antes tu usuario y token en la pantalla Git de cualquier proyecto (engranaje).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { alClonar(url, nombreFinal) },
                enabled = url.isNotEmpty() && errorUrl == null && nombreFinal.isNotEmpty() && errorNombre == null,
            ) { Text("Clonar") }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}
