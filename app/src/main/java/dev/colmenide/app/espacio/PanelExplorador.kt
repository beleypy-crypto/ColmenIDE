package dev.colmenide.app.espacio

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.colmenide.app.R
import dev.colmenide.app.archivos.TipoEntrada
import dev.colmenide.app.proyectos.validarNombre
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.DialogoConfirmar
import dev.colmenide.app.ui.DialogoTexto
import dev.colmenide.app.ui.Icono

private data class Creacion(val padre: String, val carpeta: Boolean)

/** Explorador de archivos del proyecto. Tocar abre o alterna; mantener pulsado muestra opciones. */
@Composable
fun PanelExplorador(
    proyecto: String,
    nodos: List<Nodo>,
    activa: String?,
    alAlternar: (String) -> Unit,
    alAbrir: (String) -> Unit,
    alCrear: (padre: String, nombre: String, carpeta: Boolean) -> Unit,
    alRenombrar: (ruta: String, nombre: String) -> Unit,
    alBorrar: (ruta: String) -> Unit,
    modifier: Modifier = Modifier,
    cargado: Boolean = true,
) {
    var creando by remember { mutableStateOf<Creacion?>(null) }
    var renombrando by remember { mutableStateOf<Nodo?>(null) }
    var borrando by remember { mutableStateOf<Nodo?>(null) }
    val hermanos = { padre: String -> nodos.filter { padreDe(it.ruta) == padre }.map { it.nombre }.toSet() }

    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                proyecto,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            BotonIcono(R.drawable.ic_note_add, "Nuevo archivo") { creando = Creacion(proyecto, carpeta = false) }
            BotonIcono(R.drawable.ic_create_new_folder, "Nueva carpeta") { creando = Creacion(proyecto, carpeta = true) }
        }
        HorizontalDivider()
        if (!cargado) {
            Text("Cargando los archivos…", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        } else if (nodos.isEmpty()) {
            Text("Carpeta vacía.", modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(nodos, key = { it.ruta }) { nodo ->
                FilaNodo(
                    nodo,
                    activo = nodo.ruta == activa,
                    alTocar = { if (nodo.tipo == TipoEntrada.CARPETA) alAlternar(nodo.ruta) else alAbrir(nodo.ruta) },
                    alNuevo = { carpeta -> creando = Creacion(nodo.ruta, carpeta) },
                    alRenombrar = { renombrando = nodo },
                    alBorrar = { borrando = nodo },
                )
            }
        }
        Text(
            "Mantén pulsado un archivo o carpeta para ver más opciones.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp),
        )
    }

    creando?.let { c ->
        val usados = hermanos(c.padre)
        DialogoTexto(
            titulo = if (c.carpeta) "Nueva carpeta" else "Nuevo archivo",
            etiqueta = if (c.carpeta) "Nombre de la carpeta" else "Nombre del archivo (con extensión)",
            confirmar = "Crear",
            validar = { validarNombre(it, permitirOcultos = true) ?: if (it in usados) "Ya existe con ese nombre." else null },
            alCancelar = { creando = null },
            alConfirmar = { nombre ->
                creando = null
                alCrear(c.padre, nombre, c.carpeta)
            },
        )
    }
    renombrando?.let { n ->
        val usados = hermanos(padreDe(n.ruta)) - n.nombre
        DialogoTexto(
            titulo = "Renombrar «${n.nombre}»",
            etiqueta = "Nombre nuevo",
            inicial = n.nombre,
            confirmar = "Renombrar",
            validar = { validarNombre(it, permitirOcultos = true) ?: if (it in usados) "Ya existe con ese nombre." else null },
            alCancelar = { renombrando = null },
            alConfirmar = { nombre ->
                renombrando = null
                if (nombre != n.nombre) alRenombrar(n.ruta, nombre)
            },
        )
    }
    borrando?.let { n ->
        DialogoConfirmar(
            titulo = "¿Borrar «${n.nombre}»?",
            mensaje = if (n.tipo == TipoEntrada.CARPETA) "Se borra la carpeta con todo lo que tiene dentro. No se puede deshacer."
            else "Se borra el archivo. No se puede deshacer.",
            confirmar = "Borrar",
            alCancelar = { borrando = null },
            alConfirmar = {
                borrando = null
                alBorrar(n.ruta)
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FilaNodo(
    nodo: Nodo,
    activo: Boolean,
    alTocar: () -> Unit,
    alNuevo: (carpeta: Boolean) -> Unit,
    alRenombrar: () -> Unit,
    alBorrar: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val esCarpeta = nodo.tipo == TipoEntrada.CARPETA
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .background(if (activo) Colores.ambar.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface)
                .combinedClickable(
                    onClickLabel = if (esCarpeta) "Abrir o cerrar la carpeta" else "Abrir el archivo",
                    onLongClickLabel = "Más opciones",
                    onLongClick = { menu = true },
                    onClick = alTocar,
                )
                .padding(start = (8 + 16 * nodo.nivel).dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (esCarpeta) {
                Icono(if (nodo.expandido) R.drawable.ic_keyboard_arrow_down else R.drawable.ic_keyboard_arrow_right, null)
                Spacer(Modifier.width(2.dp))
                Icono(if (nodo.expandido) R.drawable.ic_folder_open else R.drawable.ic_folder, null, tint = Colores.ambar)
            } else {
                Spacer(Modifier.width(26.dp))
                Icono(R.drawable.ic_draft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Text(nodo.nombre, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (esCarpeta) {
                DropdownMenuItem(
                    text = { Text("Nuevo archivo aquí") },
                    leadingIcon = { Icono(R.drawable.ic_note_add, null) },
                    onClick = { menu = false; alNuevo(false) },
                )
                DropdownMenuItem(
                    text = { Text("Nueva carpeta aquí") },
                    leadingIcon = { Icono(R.drawable.ic_create_new_folder, null) },
                    onClick = { menu = false; alNuevo(true) },
                )
            }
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
