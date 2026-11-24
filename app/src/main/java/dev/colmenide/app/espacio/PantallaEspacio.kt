package dev.colmenide.app.espacio

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.R
import dev.colmenide.app.editor.BarraBuscar
import dev.colmenide.app.editor.EditorCodigo
import dev.colmenide.app.editor.aplicar
import dev.colmenide.app.proyectos.EstadoDelPuente
import dev.colmenide.app.puente.PuenteViewModel
import dev.colmenide.app.teclas.BarraTeclas
import dev.colmenide.app.teclas.Modificadores
import dev.colmenide.app.teclas.Tecla
import dev.colmenide.app.teclas.atajoEditor
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import kotlinx.coroutines.launch

@Composable
fun PantallaEspacio(
    vm: EspacioViewModel,
    proyecto: String,
    puente: PuenteViewModel,
    alAtras: () -> Unit,
    alPuente: () -> Unit,
) {
    val contexto = LocalContext.current
    LaunchedEffect(proyecto) { vm.abrirProyecto(proyecto) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.guardarTodo() }
    val arbol by vm.arbol.collectAsStateWithLifecycle()
    val pestanas by vm.pestanas.collectAsStateWithLifecycle()
    val documentos by vm.documentos.collectAsStateWithLifecycle()
    val noEditables by vm.noEditables.collectAsStateWithLifecycle()
    val aviso by vm.aviso.collectAsStateWithLifecycle()
    val arbolCargado by vm.arbolCargado.collectAsStateWithLifecycle()
    val teclas = remember { EstadoTeclas() }
    var buscando by rememberSaveable { mutableStateOf(false) }
    val editores = remember(proyecto) {
        EditoresAbiertos(
            contexto,
            teclas,
            alEditar = vm::editar,
            alAtajo = { e, atajo -> e.aplicar(atajo, alGuardar = { vm.guardar() }, alBuscar = { buscando = true }) },
        )
    }
    DisposableEffect(editores) {
        onDispose {
            vm.guardarTodo()
            editores.cerrarTodos()
        }
    }
    LaunchedEffect(pestanas.abiertas) { editores.retener(pestanas.abiertas) }

    val activa = pestanas.activa
    val doc = activa?.let { documentos[it] }
    val editor: EditorCodigo? = doc?.let { editores.editor(it) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ancho = maxWidth >= 700.dp
        val cajon = rememberDrawerState(DrawerValue.Closed)
        val alcance = rememberCoroutineScope()
        var panelFijo by rememberSaveable { mutableStateOf(true) }
        BackHandler(enabled = cajon.isOpen) { alcance.launch { cajon.close() } }
        BackHandler(enabled = buscando) { buscando = false }

        val alternarExplorador = {
            if (ancho) panelFijo = !panelFijo else alcance.launch { cajon.open() }
            Unit
        }
        val explorador = @Composable {
            PanelExplorador(
                proyecto = proyecto,
                nodos = arbol,
                activa = activa,
                alAlternar = vm::alternarCarpeta,
                alAbrir = { ruta ->
                    vm.abrirArchivo(ruta)
                    if (!ancho) alcance.launch { cajon.close() }
                },
                alCrear = vm::crear,
                alRenombrar = vm::renombrar,
                alBorrar = vm::borrar,
                cargado = arbolCargado,
            )
        }
        val contenido = @Composable {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                BarraSuperior(
                    proyecto = proyecto,
                    doc = doc,
                    activa = activa,
                    puente = puente,
                    alAtras = alAtras,
                    alExplorador = alternarExplorador,
                    alPuente = alPuente,
                    alBuscar = { buscando = !buscando },
                    alDeshacer = { editor?.aplicar(Tecla.Deshacer) },
                    alRehacer = { editor?.aplicar(Tecla.Rehacer) },
                    alGuardar = { vm.guardar() },
                )
                if (pestanas.abiertas.isNotEmpty()) {
                    FilaPestanas(pestanas, documentos, alActivar = vm::activar, alCerrar = vm::cerrarPestana)
                }
                HorizontalDivider()
                Avisos(doc, aviso, vm)
                if (buscando && editor != null) {
                    androidx.compose.runtime.key(activa) { BarraBuscar(editor, alCerrar = { buscando = false }) }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        activa == null -> SinArchivo(alExplorador = alternarExplorador)
                        noEditables[activa] != null -> Mensaje(noEditables.getValue(activa))
                        editor == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        else -> AndroidView(
                            factory = { FrameLayout(it) },
                            update = { marco ->
                                if (editor.parent !== marco) {
                                    (editor.parent as? ViewGroup)?.removeView(editor)
                                    marco.removeAllViews()
                                    marco.addView(editor, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (editor != null && !buscando) BarraTeclasEditor(editor, teclas, alGuardar = { vm.guardar() }, alBuscar = { buscando = true })
            }
        }

        if (ancho) {
            Row(Modifier.fillMaxSize()) {
                if (panelFijo) {
                    Surface(Modifier.width(300.dp).fillMaxHeight().safeDrawingPadding()) { explorador() }
                    VerticalDivider()
                }
                Box(Modifier.weight(1f)) { contenido() }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = cajon,
                gesturesEnabled = cajon.isOpen,
                drawerContent = { ModalDrawerSheet(Modifier.width(300.dp)) { explorador() } },
            ) { contenido() }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BarraTeclasEditor(editor: EditorCodigo, teclas: EstadoTeclas, alGuardar: () -> Unit, alBuscar: () -> Unit) {
    if (!WindowInsets.isImeVisible) return
    BarraTeclas(
        modificadores = teclas.modificadores,
        alPulsar = { tecla ->
            if (tecla == Tecla.Ctrl || tecla == Tecla.Alt) {
                teclas.modificadores = teclas.modificadores.pulsar(tecla)
            } else {
                val m = teclas.modificadores
                teclas.modificadores = Modificadores()
                val atajo = if (m.ctrl && tecla is Tecla.Texto && tecla.texto.length == 1) atajoEditor(tecla.texto[0]) else null
                if (atajo != null) editor.aplicar(atajo, alGuardar, alBuscar) else editor.aplicar(tecla)
            }
        },
    )
}

@Composable
private fun BarraSuperior(
    proyecto: String,
    doc: Documento?,
    activa: String?,
    puente: PuenteViewModel,
    alAtras: () -> Unit,
    alExplorador: () -> Unit,
    alPuente: () -> Unit,
    alBuscar: () -> Unit,
    alDeshacer: () -> Unit,
    alRehacer: () -> Unit,
    alGuardar: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        BotonIcono(R.drawable.ic_arrow_back, "Volver a los proyectos", onClick = alAtras)
        BotonIcono(R.drawable.ic_menu, "Archivos del proyecto", onClick = alExplorador)
        Column(Modifier.weight(1f)) {
            Text(
                (if (doc?.sucio == true) "● " else "") + (activa?.substringAfterLast('/') ?: proyecto),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    doc == null -> proyecto
                    doc.guardando -> "Guardando…"
                    doc.sucio -> "Sin guardar"
                    else -> "Guardado"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (doc != null) {
            BotonIcono(R.drawable.ic_search, "Buscar y reemplazar", onClick = alBuscar)
            BotonIcono(R.drawable.ic_undo, "Deshacer", onClick = alDeshacer)
            BotonIcono(R.drawable.ic_redo, "Rehacer", onClick = alRehacer)
            BotonIcono(R.drawable.ic_save, "Guardar", enabled = doc.sucio && !doc.conflicto, onClick = alGuardar)
        } else {
            EstadoDelPuente(puente, alPuente)
        }
    }
}

@Composable
private fun FilaPestanas(
    pestanas: Pestanas,
    documentos: Map<String, Documento>,
    alActivar: (String) -> Unit,
    alCerrar: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        pestanas.abiertas.forEach { ruta ->
            val activa = ruta == pestanas.activa
            val nombre = ruta.substringAfterLast('/')
            Row(
                Modifier.height(48.dp)
                    .background(if (activa) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .clickable(onClickLabel = "Ver $nombre") { alActivar(ruta) }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (if (documentos[ruta]?.sucio == true) "● " else "") + nombre,
                    color = if (activa) Colores.miel else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (activa) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
                BotonIcono(R.drawable.ic_close, "Cerrar $nombre") { alCerrar(ruta) }
            }
        }
    }
}

@Composable
private fun Avisos(doc: Documento?, aviso: String?, vm: EspacioViewModel) {
    if (doc?.conflicto == true) {
        Aviso(
            "Este archivo cambió fuera del editor (por ejemplo, con git pull o desde la terminal). ¿Qué versión quieres conservar?",
            Colores.ambar,
        ) {
            TextButton(onClick = { vm.resolver(doc.ruta, conservarMio = false) }) { Text("Usar la del disco") }
            TextButton(onClick = { vm.resolver(doc.ruta, conservarMio = true) }) { Text("Conservar la mía") }
        }
    } else if (doc?.recuperado == true) {
        Aviso("Se recuperaron cambios que no se habían guardado.", Colores.exito) {
            TextButton(onClick = { vm.descartarRecuperado(doc.ruta) }) { Text("Entendido") }
        }
    }
    doc?.error?.let { error ->
        Aviso("$error Tus cambios están a salvo en el teléfono.", Colores.error) {
            TextButton(onClick = { vm.guardar(doc.ruta) }) { Text("Reintentar") }
        }
    }
    aviso?.let {
        Aviso(it, Colores.error) { TextButton(onClick = vm::descartarAviso) { Text("Cerrar") } }
    }
}

@Composable
private fun Aviso(texto: String, color: Color, acciones: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().background(color.copy(alpha = 0.16f)).padding(start = 12.dp, top = 8.dp, end = 4.dp)) {
        Text(texto, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { acciones() }
    }
}

@Composable
private fun SinArchivo(alExplorador: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Abre un archivo desde el explorador.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.size(12.dp))
        OutlinedButton(onClick = alExplorador) { Text("Ver archivos") }
    }
}

@Composable
private fun Mensaje(texto: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(texto, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}
