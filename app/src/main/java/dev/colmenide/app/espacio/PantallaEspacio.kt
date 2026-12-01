package dev.colmenide.app.espacio

import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import dev.colmenide.app.editor.aplicarEdiciones
import dev.colmenide.app.lsp.nombreValido
import dev.colmenide.app.lsp.nombreDePaquete
import dev.colmenide.app.lsp.moduloFaltante
import dev.colmenide.app.lsp.EstadoAyuda
import dev.colmenide.app.lsp.EdicionTexto
import dev.colmenide.app.lsp.AyudaPython
import dev.colmenide.app.lsp.Accion
import dev.colmenide.app.lsp.Ubicacion
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import dev.colmenide.app.lsp.Severidad
import dev.colmenide.app.lsp.Diagnostico
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.Aplicacion
import dev.colmenide.app.agente.AgenteViewModel
import dev.colmenide.app.agente.ClienteIAHttp
import dev.colmenide.app.agente.EntornoAgente
import dev.colmenide.app.agente.PanelAgente
import dev.colmenide.app.agente.TemasCodigo
import dev.colmenide.app.agente.TokenizadorTextMate
import dev.colmenide.app.agente.seleccionDe
import dev.colmenide.app.R
import dev.colmenide.app.editor.BarraBuscar
import dev.colmenide.app.editor.EditorCodigo
import dev.colmenide.app.editor.aplicar
import dev.colmenide.app.ejecucion.PlanEjecucion
import dev.colmenide.app.proyectos.EstadoDelPuente
import dev.colmenide.app.puente.PuenteViewModel
import dev.colmenide.app.teclas.BarraTeclas
import dev.colmenide.app.teclas.Modificadores
import dev.colmenide.app.teclas.Tecla
import dev.colmenide.app.teclas.atajoEditor
import dev.colmenide.app.FuenteCodigo
import dev.colmenide.app.ui.Fuentes
import dev.colmenide.app.teclas.AtajoGlobal
import dev.colmenide.app.teclas.ReceptorAtajos
import dev.colmenide.app.editor.alternarComentario
import dev.colmenide.app.editor.palabraEn
import dev.colmenide.app.editor.prefijoComentario
import dev.colmenide.app.editor.simbolosSencillos
import dev.colmenide.app.terminal.elegirArchivo
import dev.colmenide.app.terminal.rutaEnProyecto
import dev.colmenide.app.terminal.ubicacionEn
import dev.colmenide.app.terminal.PanelTerminales
import dev.colmenide.app.terminal.TerminalesViewModel
import dev.colmenide.app.terminal.VistaTerminal
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.Icono
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cuánto ocupa el panel de terminales. */
enum class Panel { OCULTO, MITAD, COMPLETO }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaEspacio(
    vm: EspacioViewModel,
    terminales: TerminalesViewModel,
    proyecto: String,
    puente: PuenteViewModel,
    alAtras: () -> Unit,
    alPuente: () -> Unit,
    alVistaPrevia: (String) -> Unit,
    alGit: () -> Unit = {},
    tamanoLetra: Float = 15f,
    fuente: FuenteCodigo = FuenteCodigo.SISTEMA,
    terminal: dev.colmenide.app.OpcionesTerminal = dev.colmenide.app.OpcionesTerminal(),
    alCambiarTamanoTerminal: (Float) -> Unit = {},
) {
    val contexto = LocalContext.current
    LaunchedEffect(proyecto) {
        vm.abrirProyecto(proyecto)
        terminales.usarProyecto(proyecto)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.guardarTodo() }
    val arbol by vm.arbol.collectAsStateWithLifecycle()
    val arbolCargado by vm.arbolCargado.collectAsStateWithLifecycle()
    val pestanas by vm.pestanas.collectAsStateWithLifecycle()
    val documentos by vm.documentos.collectAsStateWithLifecycle()
    val noEditables by vm.noEditables.collectAsStateWithLifecycle()
    val aviso by vm.aviso.collectAsStateWithLifecycle()
    val ultimaUrl by terminales.ultimaUrl.collectAsStateWithLifecycle()
    val teclas = remember { EstadoTeclas() }
    var buscando by rememberSaveable { mutableStateOf(false) }
    val panelEstado by vm.panel.collectAsStateWithLifecycle()
    val panel = panelEstado
    fun ponerPanel(p: Panel) {
        vm.panel.value = p
    }
    var planPendiente by remember { mutableStateOf<PlanEjecucion?>(null) }
    var urlNueva by remember { mutableStateOf<String?>(null) }
    var vistaTerminal by remember { mutableStateOf<VistaTerminal?>(null) }
    var terminalEnfocada by remember { mutableStateOf(false) }
    val alcance = rememberCoroutineScope()
    val editores = remember(proyecto) {
        EditoresAbiertos(
            contexto,
            alcance,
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
    LaunchedEffect(tamanoLetra) { editores.tamanoLetra = tamanoLetra }
    val tipografia = remember(fuente) { Fuentes.tipografia(contexto, fuente) }
    val tipografiaTerminal = remember(terminal.fuente) { Fuentes.tipografia(contexto, terminal.fuente, ligaduras = false) }
    LaunchedEffect(tipografia) { editores.ponerTipografia(tipografia, Fuentes.conLigaduras(fuente)) }
    val ayuda by vm.ayuda.collectAsStateWithLifecycle()
    val motorPython by remember(ayuda) { ayuda?.motor ?: MutableStateFlow<String?>(null) }.collectAsStateWithLifecycle()
    val diagnosticos by remember(ayuda) { ayuda?.diagnosticos ?: MutableStateFlow(emptyMap()) }.collectAsStateWithLifecycle()
    LaunchedEffect(editores, ayuda) {
        editores.ayuda = ayuda
        // Al volver al proyecto (p. ej. tras instalar «Ayuda para Python» en Ajustes), se reintenta.
        ayuda?.reintentar()
    }
    LaunchedEffect(editores, diagnosticos) { editores.ponerDiagnosticos(diagnosticos) }
    var verProblemas by remember { mutableStateOf(false) }
    var problemaElegido by remember { mutableStateOf<Diagnostico?>(null) }
    var informacion by remember { mutableStateOf<String?>(null) }
    var irA by remember { mutableStateOf<Ubicacion.EnProyecto?>(null) }
    var verAbrirRapido by remember { mutableStateOf(false) }
    var verBuscarProyecto by remember { mutableStateOf(false) }
    var verSimbolos by remember { mutableStateOf(false) }
    var verSimbolosProyecto by remember { mutableStateOf(false) }
    var usos by remember { mutableStateOf<Pair<String, List<Ubicacion.EnProyecto>>?>(null) }
    var renombrando by remember { mutableStateOf<String?>(null) }

    val activa = pestanas.activa
    val doc = activa?.let { documentos[it] }
    val editor: EditorCodigo? = doc?.let { editores.editor(it) }
    val problemas = activa?.let { diagnosticos[it] }.orEmpty()

    // ColmenAgent: el chat de IA que lee los archivos del proyecto. Se crea al abrirlo por primera vez.
    var agenteAbierto by rememberSaveable { mutableStateOf(false) }
    val agente: AgenteViewModel? = if (agenteAbierto) {
        val app = remember { Aplicacion.de(contexto) }
        viewModel(
            key = "agente-$proyecto",
            factory = viewModelFactory {
                initializer {
                    AgenteViewModel(
                        EntornoAgente(
                            proyecto = proyecto,
                            ajustes = app.ajustesIA,
                            claves = app.clavesIA,
                            sesiones = app.sesionesIA,
                            fabrica = { p, clave -> ClienteIAHttp(p, p.urlBase, clave) },
                            indice = { if (vm.proyecto.value == proyecto) vm.indiceRelativo() else emptyList() },
                            leerArchivo = { if (vm.proyecto.value == proyecto) vm.leerParaAgente(it) else null },
                            gitignore = { if (vm.proyecto.value == proyecto) vm.gitignoreDelProyecto() else null },
                            buscar = { t, carpeta -> if (vm.proyecto.value == proyecto) vm.buscarParaAgente(t, carpeta) else null },
                        ),
                    )
                }
            },
        )
    } else null
    val editorParaAgente by rememberUpdatedState(editor)
    val activaParaAgente by rememberUpdatedState(activa)
    val abiertasParaAgente by rememberUpdatedState(pestanas.abiertas)
    if (agente != null) {
        SideEffect {
            agente.enlace.seleccion = {
                val e = editorParaAgente
                val ruta = activaParaAgente?.removePrefix("$proyecto/")
                if (e == null || ruta == null) null
                else seleccionDe(ruta, e.text.toString(), e.cursor.left, e.cursor.right, e.cursor.leftLine)
            }
            agente.enlace.abiertos = { abiertasParaAgente.map { it.removePrefix("$proyecto/") } }
        }
        DisposableEffect(agente) {
            onDispose {
                agente.enlace.seleccion = { null }
                agente.enlace.abiertos = { emptyList() }
            }
        }
    }
    val tokenizadorAgente = remember { TokenizadorTextMate(contexto) }
    val temaAgente = remember(dev.colmenide.app.editor.RegistroTextMate.temaActual) { TemasCodigo.de(contexto, dev.colmenide.app.editor.RegistroTextMate.temaActual) }

    // Cursor y versión del texto del editor activo: alimentan la barra de estado, las migas y la ayuda
    // de parámetros. Son «State» que se leen solo dentro de las barras (y de snapshotFlow): así no se
    // vuelve a componer toda la pantalla con cada pulsación o movimiento del cursor.
    val posicion = remember { mutableStateOf(0 to 0) }
    val version = remember { mutableStateOf(0) }
    DisposableEffect(editor) {
        val e = editor
        if (e == null) return@DisposableEffect onDispose { }
        posicion.value = e.cursor.leftLine to e.cursor.leftColumn
        val s1 = e.subscribeEvent(io.github.rosemoe.sora.event.SelectionChangeEvent::class.java) { ev, _ ->
            posicion.value = ev.left.line to ev.left.column
        }
        val s2 = e.subscribeEvent(io.github.rosemoe.sora.event.ContentChangeEvent::class.java) { _, _ -> version.value++ }
        onDispose { s1.unsubscribe(); s2.unsubscribe() }
    }
    var firma by remember { mutableStateOf<dev.colmenide.app.editor.Firma?>(null) }
    var simbolosActual by remember { mutableStateOf<List<dev.colmenide.app.editor.Simbolo>>(emptyList()) }
    LaunchedEffect(editor, ayuda, activa) {
        val e = editor
        val ruta = activa
        if (e == null || ruta == null || ayuda == null || !ruta.endsWith(".py")) {
            firma = null
            return@LaunchedEffect
        }
        snapshotFlow { posicion.value }.collectLatest { (l, c) ->
            kotlinx.coroutines.delay(250)
            // Todo el texto hasta el cursor: los docstrings de más arriba cambian lo que es cadena y lo que es código.
            val hasta = runCatching { e.text.subSequence(0, e.text.getCharIndex(l, c)).toString() }.getOrNull()
            firma = if (hasta != null && dev.colmenide.app.editor.llamadaAbierta(hasta)) ayuda?.firma(ruta, l, c, e.text.toString()) else null
        }
    }
    // Los símbolos del archivo (para las migas), al dejar de escribir.
    LaunchedEffect(editor, activa) {
        val e = editor
        val ruta = activa
        if (e == null || ruta == null) {
            simbolosActual = emptyList()
            return@LaunchedEffect
        }
        snapshotFlow { version.value }.collectLatest {
            kotlinx.coroutines.delay(500)
            val texto = e.text.toString()
            simbolosActual = withContext(Dispatchers.Default) { dev.colmenide.app.editor.simbolosSencillos(texto, ruta.substringAfterLast('.', "")) }
        }
    }

    /** Lleva el cursor del editor a ([linea], [columna]) y le da el foco. */
    fun colocarCursor(e: EditorCodigo, linea: Int, columna: Int) {
        val l = linea.coerceIn(0, (e.text.lineCount - 1).coerceAtLeast(0))
        e.setSelection(l, columna.coerceIn(0, e.text.getColumnCount(l)))
        e.requestFocus()
    }

    /** Ejecuta [bloque] con la ayuda y el símbolo bajo el cursor del editor activo. */
    fun conSimbolo(bloque: suspend (AyudaPython, String, Int, Int, String) -> Unit) {
        val e = editor
        val ruta = activa
        val a = ayuda
        if (e == null || ruta == null || a == null) {
            Toast.makeText(contexto, "Instala «Ayuda para Python» en Ajustes → Lenguajes.", Toast.LENGTH_LONG).show()
            return
        }
        alcance.launch { bloque(a, ruta, e.cursor.leftLine, e.cursor.leftColumn, e.text.toString()) }
    }

    /** Pide ediciones a Ruff (formato, imports, arreglos) y las aplica al editor en un solo paso. */
    fun conRuff(titulo: String, pedir: suspend (AyudaPython, String, String) -> List<EdicionTexto>?) {
        val e = editor
        val ruta = activa
        val a = ayuda
        if (e == null || ruta == null || a == null) return
        alcance.launch {
            val enviado = e.text.toString()
            val ediciones = pedir(a, ruta, enviado)
            val mensaje = when {
                // Las posiciones valen para el texto que se envió: si se siguió escribiendo, no se aplican.
                ediciones != null && e.text.toString() != enviado -> "Seguiste escribiendo mientras tanto. Vuelve a intentarlo."
                ediciones == null -> if (a.estado.value is EstadoAyuda.NoInstalada) {
                    "Instala «Ayuda para Python» en Ajustes → Lenguajes."
                } else {
                    "La ayuda para Python no responde ahora. Prueba otra vez en unos segundos."
                }
                ediciones.isEmpty() -> "$titulo: ya está todo en orden."
                else -> {
                    aplicarEdiciones(e.text, ediciones)
                    null
                }
            }
            if (mensaje != null) Toast.makeText(contexto, mensaje, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(terminales) { terminales.urls.collect { urlNueva = it } }

    /** Lleva a un sitio de otro (o del mismo) archivo; el cursor se coloca cuando su editor está listo. */
    fun irAUbicacion(u: Ubicacion.EnProyecto) {
        if (vm.panel.value == Panel.COMPLETO) vm.panel.value = Panel.MITAD
        irA = u
        vm.abrirArchivo(u.ruta)
    }

    /** Abre el archivo y la línea de un error tocado en la terminal; `false` si no había ninguno. */
    fun abrirDesdeTerminal(texto: String): Boolean {
        val u = ubicacionEn(texto) ?: return false
        val candidata = rutaEnProyecto(u.ruta, proyecto) ?: return false
        alcance.launch {
            val ruta = if (vm.existeArchivo(candidata)) candidata else elegirArchivo(candidata, vm.indiceProyecto().archivos)
            if (ruta == null) {
                Toast.makeText(contexto, "No encuentro «${u.ruta}» en el proyecto.", Toast.LENGTH_SHORT).show()
            } else {
                irAUbicacion(Ubicacion.EnProyecto(ruta, u.linea - 1, (u.columna ?: 1) - 1))
            }
        }
        return true
    }

    /** «Ir a la definición» (F12) del símbolo bajo el cursor. */
    fun irADefinicion() {
        conSimbolo { a, ruta, l, c, t ->
            when (val u = a.definicion(ruta, l, c, t)) {
                null -> Toast.makeText(contexto, "No se encontró dónde está definido.", Toast.LENGTH_SHORT).show()
                is Ubicacion.Fuera -> informacion = "Está definido fuera del proyecto (una librería):\n${u.archivo}\nlínea ${u.linea}"
                is Ubicacion.EnProyecto -> if (u.ruta == ruta) {
                    editor?.let { colocarCursor(it, u.linea, u.columna) }
                } else {
                    irAUbicacion(u)
                }
            }
        }
    }

    /** La palabra bajo el cursor del editor activo. */
    fun palabraBajoElCursor(): String {
        val e = editor ?: return ""
        return palabraEn(e.text.getLineString(e.cursor.leftLine), e.cursor.leftColumn)
    }

    /** «Buscar usos» (Mayús+F12) del símbolo bajo el cursor. */
    fun buscarUsos() {
        val palabra = palabraBajoElCursor()
        conSimbolo { a, ruta, l, c, t ->
            val lista = a.usos(ruta, l, c, t)
            if (lista == null) {
                Toast.makeText(contexto, "Hace falta Pyright o Pyrefly (Ajustes → Lenguajes → Python).", Toast.LENGTH_LONG).show()
            } else {
                usos = palabra to lista
            }
        }
    }

    /** Renombra el símbolo bajo el cursor como [nuevo] en todo el proyecto. */
    fun renombrarA(nuevo: String) {
        conSimbolo { a, ruta, l, c, t ->
            val cambios = a.renombrar(ruta, l, c, nuevo, t)
            if (cambios == null) {
                Toast.makeText(contexto, "No se puede renombrar aquí.", Toast.LENGTH_LONG).show()
                return@conSimbolo
            }
            // Las posiciones valen para el texto que se envió: si se siguió escribiendo, no se aplican.
            if (editor?.text?.toString() != t) {
                Toast.makeText(contexto, "Seguiste escribiendo mientras tanto. Vuelve a intentarlo.", Toast.LENGTH_LONG).show()
                return@conSimbolo
            }
            // Los archivos con editor se cambian en el editor (se puede deshacer); el resto, en el disco.
            var enEditor = 0
            cambios.forEach { (r, ediciones) -> editores.editorDe(r)?.let { aplicarEdiciones(it.text, ediciones); enEditor++ } }
            vm.aplicarCambiosProyecto(cambios, abierto = { editores.editorDe(it) != null })
                .onSuccess { n -> Toast.makeText(contexto, "Renombrado en ${enEditor + n} archivos.", Toast.LENGTH_SHORT).show() }
                .onFailure {
                    Toast.makeText(
                        contexto,
                        "Se cambió en $enEditor archivos abiertos, pero no se pudo en todos los demás: ${it.message ?: "error al escribir"}. Revisa con Git.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
        }
    }

    /** Ctrl+/: comenta o descomenta las líneas seleccionadas del editor activo. */
    fun comentar() {
        val e = editor ?: return
        val prefijo = activa?.let(::prefijoComentario)
        if (prefijo == null) {
            Toast.makeText(contexto, "No sé cómo se comentan las líneas de este tipo de archivo.", Toast.LENGTH_SHORT).show()
        } else {
            e.alternarComentario(prefijo)
        }
    }


    fun lanzar(plan: PlanEjecucion, comando: String) {
        alcance.launch {
            terminales.ejecutar(plan.titulo, comando)
            if (vm.panel.value == Panel.OCULTO) ponerPanel(Panel.MITAD)
        }
    }
    val ejecutar = {
        alcance.launch {
            val plan = vm.prepararEjecucion() ?: return@launch
            if (plan.preparacion != null) planPendiente = plan else lanzar(plan, plan.comando)
        }
        Unit
    }

    /** Atajos del teclado físico (ver [atajoGlobal]); `true` si se atendió. */
    fun atender(atajo: AtajoGlobal): Boolean {
        when (atajo) {
            AtajoGlobal.GUARDAR -> vm.guardar()
            AtajoGlobal.ABRIR_RAPIDO -> verAbrirRapido = true
            AtajoGlobal.BUSCAR -> if (editor != null) buscando = true else return false
            AtajoGlobal.BUSCAR_PROYECTO -> verBuscarProyecto = true
            AtajoGlobal.SIMBOLOS -> if (editor != null) verSimbolos = true else return false
            AtajoGlobal.CERRAR_PESTANA -> activa?.let(vm::cerrarPestana) ?: return false
            AtajoGlobal.SIGUIENTE_PESTANA -> pestanas.vecina(1)?.let(vm::activar) ?: return false
            AtajoGlobal.ANTERIOR_PESTANA -> pestanas.vecina(-1)?.let(vm::activar) ?: return false
            AtajoGlobal.DEFINICION -> if (activa?.endsWith(".py") == true) irADefinicion() else return false
            AtajoGlobal.USOS -> if (activa?.endsWith(".py") == true) buscarUsos() else return false
            AtajoGlobal.RENOMBRAR -> if (activa?.endsWith(".py") == true && palabraBajoElCursor().isNotEmpty()) renombrando = palabraBajoElCursor() else return false
            AtajoGlobal.SIMBOLOS_PROYECTO -> verSimbolosProyecto = true
            AtajoGlobal.COMENTAR -> if (editor != null) comentar() else return false
            AtajoGlobal.EJECUTAR -> ejecutar()
            AtajoGlobal.TERMINAL -> ponerPanel(if (vm.panel.value == Panel.OCULTO) Panel.MITAD else Panel.OCULTO)
        }
        return true
    }
    val receptor by rememberUpdatedState<(AtajoGlobal) -> Boolean>(::atender)
    DisposableEffect(Unit) {
        val propio: (AtajoGlobal) -> Boolean = { receptor(it) }
        ReceptorAtajos.receptor = propio
        onDispose { if (ReceptorAtajos.receptor === propio) ReceptorAtajos.receptor = null }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val ancho = maxWidth >= 700.dp
        val compacto = maxWidth < 600.dp
        val cajon = rememberDrawerState(DrawerValue.Closed)
        var panelFijo by rememberSaveable { mutableStateOf(true) }
        BackHandler(enabled = cajon.isOpen) { alcance.launch { cajon.close() } }
        BackHandler(enabled = buscando) { buscando = false }
        BackHandler(enabled = agente != null && !ancho) { agenteAbierto = false }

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
                    if (vm.panel.value == Panel.COMPLETO) ponerPanel(Panel.MITAD)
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
                    compacto = compacto,
                    panel = panel,
                    urlVista = ultimaUrl,
                    alAtras = alAtras,
                    alExplorador = alternarExplorador,
                    alPuente = alPuente,
                    alEjecutar = ejecutar,
                    alPanel = {
                        ponerPanel(
                            when (vm.panel.value) {
                                Panel.OCULTO -> Panel.MITAD
                                Panel.MITAD -> Panel.COMPLETO
                                Panel.COMPLETO -> Panel.OCULTO
                            },
                        )
                    },
                    alBuscar = { buscando = !buscando },
                    alDeshacer = { editor?.aplicar(Tecla.Deshacer) },
                    alRehacer = { editor?.aplicar(Tecla.Rehacer) },
                    alGuardar = { vm.guardar() },
                    alVistaPrevia = { ultimaUrl?.let(alVistaPrevia) },
                    alGit = alGit,
                    problemas = problemas,
                    esPython = doc?.ruta?.endsWith(".py") == true,
                    alFormatear = { conRuff("Dar formato") { a, r, t -> a.formatear(r, t) } },
                    alInformacion = {
                        conSimbolo { a, ruta, l, c, t ->
                            val texto = a.informacion(ruta, l, c, t)
                            if (texto == null) {
                                Toast.makeText(contexto, "No hay información en este punto.", Toast.LENGTH_SHORT).show()
                            } else {
                                informacion = texto
                            }
                        }
                    },
                    alDefinicion = ::irADefinicion,
                    alOrdenarImports = { conRuff("Ordenar imports") { a, r, t -> a.ordenarImports(r, t) } },
                    alArreglarTodo = { conRuff("Arreglar todo") { a, r, t -> a.arreglarTodo(r, t) } },
                    alProblemas = { verProblemas = true },
                    alEntornoPython = {
                        alcance.launch { vm.planEntornoPython()?.let { lanzar(it, it.comando) } }
                    },
                    alAbrirRapido = { verAbrirRapido = true },
                    alBuscarProyecto = { verBuscarProyecto = true },
                    alSimbolos = { if (editor != null) verSimbolos = true },
                    alComentar = ::comentar,
                    alUsos = ::buscarUsos,
                    alRenombrar = { palabraBajoElCursor().takeIf { it.isNotEmpty() }?.let { renombrando = it } },
                    alSimbolosProyecto = { verSimbolosProyecto = true },
                    agenteAbierto = agenteAbierto,
                    alAgente = { agenteAbierto = !agenteAbierto },
                )
                if (panel != Panel.COMPLETO) {
                    if (pestanas.abiertas.isNotEmpty()) {
                        FilaPestanas(pestanas, documentos, alActivar = vm::activar, alCerrar = vm::cerrarPestana)
                    }
                    HorizontalDivider()
                    if (activa != null && editor != null) {
                        MigasDePan(
                            migas = { dev.colmenide.app.editor.migas(activa, proyecto, dev.colmenide.app.editor.cadenaDeSimbolos(simbolosActual, posicion.value.first)) },
                            alTocarSimbolo = { verSimbolos = true },
                        )
                    }
                    Avisos(doc, aviso, vm)
                    firma?.let { BarraFirma(it) }
                    urlNueva?.let { url ->
                        Aviso("Hay una web en marcha en $url", Colores.exito) {
                            TextButton(onClick = { urlNueva = null }) { Text("Ahora no") }
                            TextButton(onClick = { urlNueva = null; alVistaPrevia(url) }) { Text("Ver la vista previa") }
                        }
                    }
                    if (buscando && editor != null) {
                        key(activa) { BarraBuscar(editor, alCerrar = { buscando = false }) }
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
                }
                if (panel != Panel.OCULTO) {
                    HorizontalDivider(color = Colores.ambar.copy(alpha = 0.5f))
                    PanelTerminales(
                        vm = terminales,
                        teclas = teclas,
                        tamanoLetra = terminal.tamano,
                        tipografia = tipografiaTerminal,
                        alPellizcar = alCambiarTamanoTerminal,
                        alVista = { v ->
                            vistaTerminal = v
                            v?.alTocarLinea = ::abrirDesdeTerminal
                        },
                        alEnfocar = { terminalEnfocada = it },
                        alOcultar = {
                            terminalEnfocada = false
                            ponerPanel(Panel.OCULTO)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (doc != null && panel != Panel.COMPLETO) {
                    BarraEstado(
                        datos = {
                            DatosEstado(
                                linea = posicion.value.first + 1,
                                columna = posicion.value.second + 1,
                                lenguaje = dev.colmenide.app.editor.nombreDeLenguaje(doc.ruta),
                                errores = problemas.count { it.severidad == Severidad.ERROR },
                                avisos = problemas.count { it.severidad == Severidad.AVISO },
                                motor = if (doc.ruta.endsWith(".py")) motorPython else null,
                            )
                        },
                        alProblemas = { verProblemas = true },
                    )
                }
                if (WindowInsets.isImeVisible) {
                    val terminal = vistaTerminal
                    if (panel != Panel.OCULTO && terminal != null && (terminalEnfocada || panel == Panel.COMPLETO)) {
                        BarraTeclasTerminal(terminal, teclas)
                    } else if (editor != null && !buscando && panel != Panel.COMPLETO) {
                        BarraTeclasEditor(editor, teclas, alGuardar = { vm.guardar() }, alBuscar = { buscando = true })
                    }
                }
            }
        }

        if (ancho) {
            Row(Modifier.fillMaxSize()) {
                if (panelFijo) {
                    Surface(Modifier.width(300.dp).fillMaxHeight().safeDrawingPadding()) { explorador() }
                    VerticalDivider()
                }
                Box(Modifier.weight(1f)) { contenido() }
                if (agente != null) {
                    VerticalDivider()
                    Box(Modifier.width(400.dp).fillMaxHeight().safeDrawingPadding()) {
                        PanelAgente(agente, tokenizadorAgente, temaAgente, alCerrar = { agenteAbierto = false })
                    }
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = cajon,
                gesturesEnabled = cajon.isOpen,
                drawerContent = { ModalDrawerSheet(Modifier.width(300.dp)) { explorador() } },
            ) { contenido() }
            if (agente != null) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    PanelAgente(agente, tokenizadorAgente, temaAgente, alCerrar = { agenteAbierto = false })
                }
            }
        }
    }

    if (verProblemas) {
        DialogoProblemas(
            archivo = activa?.substringAfterLast('/').orEmpty(),
            problemas = problemas,
            proyecto = proyecto,
            delProyecto = diagnosticos.filterValues { it.isNotEmpty() },
            alElegir = { d -> problemaElegido = d },
            alElegirOtro = { ruta, d ->
                verProblemas = false
                if (ruta == activa) editor?.let { colocarCursor(it, d.linea, d.columna) } else irAUbicacion(Ubicacion.EnProyecto(ruta, d.linea, d.columna))
            },
            alCerrar = { verProblemas = false },
        )
    }

    if (verAbrirRapido) {
        DialogoAbrirRapido(
            proyecto = proyecto,
            cargar = { vm.indiceProyecto() },
            alAbrir = { ruta ->
                verAbrirRapido = false
                if (vm.panel.value == Panel.COMPLETO) vm.panel.value = Panel.MITAD
                vm.abrirArchivo(ruta)
            },
            alCerrar = { verAbrirRapido = false },
        )
    }

    if (verBuscarProyecto) {
        val seleccion = editor?.takeIf { it.cursor.isSelected }?.let { e ->
            e.text.subSequence(e.cursor.left, e.cursor.right).toString().takeIf { '\n' !in it && it.length <= 200 }
        }
        DialogoBuscarProyecto(
            proyecto = proyecto,
            inicial = seleccion.orEmpty(),
            buscar = vm::buscarEnProyecto,
            reemplazar = vm::reemplazarEnProyecto,
            alAbrir = { r ->
                verBuscarProyecto = false
                irAUbicacion(Ubicacion.EnProyecto(r.ruta, r.linea, r.columna))
            },
            alCerrar = { verBuscarProyecto = false },
        )
    }

    usos?.let { (simbolo, lista) ->
        DialogoUsos(simbolo, lista, proyecto, alElegir = { u -> usos = null; irAUbicacion(u) }, alCerrar = { usos = null })
    }
    renombrando?.let { actual ->
        DialogoRenombrar(actual, alAceptar = { nuevo -> renombrando = null; renombrarA(nuevo) }, alCerrar = { renombrando = null })
    }
    if (verSimbolosProyecto) {
        DialogoSimbolosProyecto(
            proyecto,
            buscar = { q -> ayuda?.simbolosProyecto(q) },
            alElegir = { s -> verSimbolosProyecto = false; irAUbicacion(Ubicacion.EnProyecto(s.ruta, s.linea, s.columna)) },
            alCerrar = { verSimbolosProyecto = false },
        )
    }

    if (verSimbolos && activa != null && editor != null) {
        val ruta = activa
        val e = editor
        DialogoSimbolos(
            archivo = ruta.substringAfterLast('/'),
            cargar = {
                val texto = e.text.toString()
                ayuda?.simbolos(ruta, texto)?.takeIf { it.isNotEmpty() }
                    ?: withContext(Dispatchers.Default) { simbolosSencillos(texto, ruta.substringAfterLast('.', "")) }
            },
            alElegir = { s ->
                verSimbolos = false
                colocarCursor(e, s.linea, s.columna)
            },
            alCerrar = { verSimbolos = false },
        )
    }

    // Tras «Ir a la definición» en otro archivo: cuando su editor está listo, el cursor va allí.
    LaunchedEffect(irA, editor, activa) {
        val destino = irA
        if (destino != null && editor != null && activa == destino.ruta) {
            colocarCursor(editor, destino.linea, destino.columna)
            irA = null
        }
    }

    informacion?.let { texto ->
        AlertDialog(
            onDismissRequest = { informacion = null },
            title = { Text("Información") },
            text = {
                LazyColumn {
                    item { Text(texto, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) }
                }
            },
            confirmButton = { TextButton(onClick = { informacion = null }) { Text("Cerrar") } },
        )
    }

    problemaElegido?.let { d ->
        DialogoProblema(
            d = d,
            cargarAcciones = { activa?.let { ruta -> ayuda?.acciones(ruta, d, editor?.text?.toString()) } },
            alIrALinea = {
                problemaElegido = null
                verProblemas = false
                editor?.let { e ->
                    val linea = d.linea.coerceIn(0, (e.text.lineCount - 1).coerceAtLeast(0))
                    e.setSelection(linea, d.columna.coerceIn(0, e.text.getColumnCount(linea)))
                    e.requestFocus()
                }
            },
            alAplicar = { accion ->
                problemaElegido = null
                verProblemas = false
                editor?.let { aplicarEdiciones(it.text, accion.ediciones) }
            },
            alInstalar = { paquete ->
                problemaElegido = null
                verProblemas = false
                alcance.launch {
                    val plan = vm.planInstalar(paquete) ?: return@launch
                    lanzar(plan, plan.comando)
                }
            },
            alCerrar = { problemaElegido = null },
        )
    }

    planPendiente?.let { plan ->
        AlertDialog(
            onDismissRequest = { planPendiente = null },
            title = { Text("¿Instalar las dependencias?") },
            text = { Text("Este proyecto tiene dependencias. ¿Instalarlas antes de ejecutar?\n\n${plan.explicacion ?: plan.preparacion}") },
            confirmButton = {
                TextButton(onClick = {
                    planPendiente = null
                    lanzar(plan, "${plan.preparacion} && ${plan.comando}")
                }) { Text("Instalar y ejecutar") }
            },
            dismissButton = {
                TextButton(onClick = {
                    planPendiente = null
                    lanzar(plan, plan.comando)
                }) { Text("Solo ejecutar") }
            },
        )
    }
}

/** Barra de teclas para la terminal: Ctrl y Alt se aplican a la siguiente tecla o letra. */
@Composable
private fun BarraTeclasTerminal(vista: VistaTerminal, teclas: EstadoTeclas) {
    BarraTeclas(
        modificadores = teclas.modificadores,
        mostrarDeshacer = false,
        alPulsar = { tecla ->
            if (tecla == Tecla.Ctrl || tecla == Tecla.Alt) {
                teclas.modificadores = teclas.modificadores.pulsar(tecla)
            } else {
                vista.teclaBarra(tecla)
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
    compacto: Boolean,
    panel: Panel,
    urlVista: String?,
    alAtras: () -> Unit,
    alExplorador: () -> Unit,
    alPuente: () -> Unit,
    alEjecutar: () -> Unit,
    alPanel: () -> Unit,
    alBuscar: () -> Unit,
    alDeshacer: () -> Unit,
    alRehacer: () -> Unit,
    alGuardar: () -> Unit,
    alVistaPrevia: () -> Unit,
    alGit: () -> Unit,
    problemas: List<Diagnostico>,
    esPython: Boolean,
    alFormatear: () -> Unit,
    alInformacion: () -> Unit,
    alDefinicion: () -> Unit,
    alOrdenarImports: () -> Unit,
    alArreglarTodo: () -> Unit,
    alProblemas: () -> Unit,
    alEntornoPython: () -> Unit,
    alAbrirRapido: () -> Unit,
    alBuscarProyecto: () -> Unit,
    alSimbolos: () -> Unit,
    alComentar: () -> Unit,
    alUsos: () -> Unit,
    alRenombrar: () -> Unit,
    alSimbolosProyecto: () -> Unit,
    agenteAbierto: Boolean,
    alAgente: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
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
        if (problemas.isNotEmpty()) {
            val hayErrores = problemas.any { it.severidad == Severidad.ERROR }
            BotonIcono(
                R.drawable.ic_warning,
                "Problemas: ${problemas.size}",
                tint = if (hayErrores) Colores.error else Colores.ambar,
                onClick = alProblemas,
            )
        }
        BotonIcono(R.drawable.ic_play_arrow, "Ejecutar", tint = Colores.exito, onClick = alEjecutar)
        BotonIcono(
            R.drawable.ic_terminal,
            when (panel) {
                Panel.OCULTO -> "Mostrar la terminal"
                Panel.MITAD -> "Terminal a pantalla completa"
                Panel.COMPLETO -> "Ocultar la terminal"
            },
            tint = if (panel == Panel.OCULTO) MaterialTheme.colorScheme.onSurface else Colores.ambar,
            onClick = alPanel,
        )
        if (!compacto) {
            BotonIcono(
                R.drawable.ic_smart_toy,
                if (agenteAbierto) "Cerrar ColmenAgent" else "Abrir ColmenAgent",
                tint = if (agenteAbierto) Colores.miel else MaterialTheme.colorScheme.onSurface,
                onClick = alAgente,
            )
        }
        if (!compacto) BotonIcono(R.drawable.ic_fork_right, "Git", onClick = alGit)
        if (!compacto && doc != null) {
            BotonIcono(R.drawable.ic_search, "Buscar y reemplazar", onClick = alBuscar)
            BotonIcono(R.drawable.ic_undo, "Deshacer", onClick = alDeshacer)
            BotonIcono(R.drawable.ic_redo, "Rehacer", onClick = alRehacer)
            BotonIcono(R.drawable.ic_save, "Guardar", enabled = doc.sucio && !doc.conflicto, onClick = alGuardar)
        }
        Box {
            BotonIcono(R.drawable.ic_more_vert, "Más opciones") { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Abrir archivo por nombre (Ctrl+P)") }, leadingIcon = { Icono(R.drawable.ic_draft, null) }, onClick = { menu = false; alAbrirRapido() })
                DropdownMenuItem(text = { Text("Buscar en el proyecto (Ctrl+Mayús+F)") }, leadingIcon = { Icono(R.drawable.ic_find_replace, null) }, onClick = { menu = false; alBuscarProyecto() })
                if (doc != null) {
                    DropdownMenuItem(text = { Text("Funciones y clases (Ctrl+Mayús+O)") }, leadingIcon = { Icono(R.drawable.ic_code, null) }, onClick = { menu = false; alSimbolos() })
                    DropdownMenuItem(text = { Text("Comentar o descomentar (Ctrl+/)") }, leadingIcon = { Icono(R.drawable.ic_code, null) }, onClick = { menu = false; alComentar() })
                }
                if (compacto && doc != null) {
                    DropdownMenuItem(text = { Text("Buscar y reemplazar") }, leadingIcon = { Icono(R.drawable.ic_search, null) }, onClick = { menu = false; alBuscar() })
                    DropdownMenuItem(text = { Text("Deshacer") }, leadingIcon = { Icono(R.drawable.ic_undo, null) }, onClick = { menu = false; alDeshacer() })
                    DropdownMenuItem(text = { Text("Rehacer") }, leadingIcon = { Icono(R.drawable.ic_redo, null) }, onClick = { menu = false; alRehacer() })
                    DropdownMenuItem(
                        text = { Text("Guardar") },
                        leadingIcon = { Icono(R.drawable.ic_save, null) },
                        enabled = doc.sucio && !doc.conflicto,
                        onClick = { menu = false; alGuardar() },
                    )
                }
                if (compacto) {
                    DropdownMenuItem(text = { Text("ColmenAgent (IA)") }, leadingIcon = { Icono(R.drawable.ic_smart_toy, null) }, onClick = { menu = false; alAgente() })
                    DropdownMenuItem(text = { Text("Git") }, leadingIcon = { Icono(R.drawable.ic_fork_right, null) }, onClick = { menu = false; alGit() })
                }
                DropdownMenuItem(
                    text = { Text(if (urlVista != null) "Vista previa ($urlVista)" else "Vista previa (no hay web en marcha)") },
                    leadingIcon = { Icono(R.drawable.ic_public, null) },
                    enabled = urlVista != null,
                    onClick = { menu = false; alVistaPrevia() },
                )
                if (esPython) {
                    DropdownMenuItem(text = { Text("Información del símbolo") }, leadingIcon = { Icono(R.drawable.ic_info, null) }, onClick = { menu = false; alInformacion() })
                    DropdownMenuItem(text = { Text("Ir a la definición (F12)") }, leadingIcon = { Icono(R.drawable.ic_open_in_browser, null) }, onClick = { menu = false; alDefinicion() })
                    DropdownMenuItem(text = { Text("Buscar usos (Mayús+F12)") }, leadingIcon = { Icono(R.drawable.ic_search, null) }, onClick = { menu = false; alUsos() })
                    DropdownMenuItem(text = { Text("Renombrar símbolo (F2)") }, leadingIcon = { Icono(R.drawable.ic_edit, null) }, onClick = { menu = false; alRenombrar() })
                    DropdownMenuItem(text = { Text("Ir a símbolo del proyecto (Ctrl+T)") }, leadingIcon = { Icono(R.drawable.ic_code, null) }, onClick = { menu = false; alSimbolosProyecto() })
                    DropdownMenuItem(text = { Text("Dar formato (Ruff)") }, leadingIcon = { Icono(R.drawable.ic_code, null) }, onClick = { menu = false; alFormatear() })
                    DropdownMenuItem(text = { Text("Ordenar imports") }, leadingIcon = { Icono(R.drawable.ic_code, null) }, onClick = { menu = false; alOrdenarImports() })
                    DropdownMenuItem(text = { Text("Arreglar todo (Ruff)") }, leadingIcon = { Icono(R.drawable.ic_check, null) }, onClick = { menu = false; alArreglarTodo() })
                }
                DropdownMenuItem(
                    text = { Text("Entorno de Python (uv)") },
                    leadingIcon = { Icono(R.drawable.ic_sync, null) },
                    onClick = { menu = false; alEntornoPython() },
                )
                DropdownMenuItem(text = { Text("Estado del puente") }, leadingIcon = { Icono(R.drawable.ic_hub, null) }, onClick = { menu = false; alPuente() })
            }
        }
        if (doc == null && !compacto) EstadoDelPuente(puente, alPuente)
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

/** Lista de problemas del archivo activo; tocar uno lleva el cursor a su sitio. */
@Composable
private fun DialogoProblemas(
    archivo: String,
    problemas: List<Diagnostico>,
    proyecto: String,
    delProyecto: Map<String, List<Diagnostico>>,
    alElegir: (Diagnostico) -> Unit,
    alElegirOtro: (String, Diagnostico) -> Unit,
    alCerrar: () -> Unit,
) {
    var todo by remember { mutableStateOf(false) }
    val total = delProyecto.values.sumOf { it.size }
    @Composable
    fun fila(d: Diagnostico, alPulsar: () -> Unit) {
        Column(Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(vertical = 8.dp)) {
            Text(
                "Línea ${d.linea + 1}: ${d.mensaje}",
                color = when (d.severidad) {
                    Severidad.ERROR -> Colores.error
                    Severidad.AVISO -> Colores.ambar
                    Severidad.INFO -> MaterialTheme.colorScheme.onSurface
                },
            )
            d.fuente?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text(if (todo) "Problemas del proyecto" else "Problemas en $archivo") },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !todo, onClick = { todo = false }, label = { Text("Este archivo (${problemas.size})") })
                    FilterChip(selected = todo, onClick = { todo = true }, label = { Text("Todo el proyecto ($total)") })
                }
                when {
                    !todo && problemas.isEmpty() -> Text("No hay problemas.", Modifier.padding(top = 8.dp))
                    todo && total == 0 -> Text("No hay problemas en el proyecto.", Modifier.padding(top = 8.dp))
                    !todo -> LazyColumn { items(problemas) { d -> fila(d) { alElegir(d) } } }
                    else -> LazyColumn {
                        delProyecto.toSortedMap().forEach { (ruta, lista) ->
                            item(key = "archivo:$ruta") {
                                Text(
                                    ruta.removePrefix("$proyecto/") + " (${lista.size})",
                                    fontWeight = FontWeight.Bold,
                                    color = Colores.miel,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                            items(lista) { d -> fila(d) { alElegirOtro(ruta, d) } }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

/**
 * Un problema con todo su mensaje, los arreglos que su servidor ofrece (se piden al abrir) y, si es
 * un paquete que falta, instalarlo con uv (el nombre se puede corregir antes).
 */
@Composable
private fun DialogoProblema(
    d: Diagnostico,
    cargarAcciones: suspend () -> List<Accion>?,
    alIrALinea: () -> Unit,
    alAplicar: (Accion) -> Unit,
    alInstalar: (String) -> Unit,
    alCerrar: () -> Unit,
) {
    var acciones by remember(d) { mutableStateOf<List<Accion>?>(null) }
    var cargando by remember(d) { mutableStateOf(true) }
    LaunchedEffect(d) {
        acciones = cargarAcciones()
        cargando = false
    }
    val modulo = moduloFaltante(d)
    var paquete by remember(d) { mutableStateOf(modulo?.let(::nombreDePaquete).orEmpty()) }
    val completo = d.crudo?.get("message")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: d.mensaje
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Línea ${d.linea + 1}" + (d.fuente?.let { " · $it" } ?: "") + (d.codigo?.let { " ($it)" } ?: "")) },
        text = {
            LazyColumn {
                item {
                    Text(
                        completo,
                        color = when (d.severidad) {
                            Severidad.ERROR -> Colores.error
                            Severidad.AVISO -> Colores.ambar
                            Severidad.INFO -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                if (modulo != null) {
                    item {
                        Column(Modifier.padding(top = 16.dp)) {
                            Text("Falta el paquete «$modulo»", fontWeight = FontWeight.Bold)
                            OutlinedTextField(
                                value = paquete,
                                onValueChange = { paquete = it.trim() },
                                label = { Text("Nombre en PyPI") },
                                singleLine = true,
                                isError = paquete.isNotEmpty() && !nombreValido(paquete),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (paquete.isNotEmpty() && !nombreValido(paquete)) {
                                Text("Solo letras, números, «.», «_» y «-».", style = MaterialTheme.typography.bodySmall, color = Colores.error)
                            }
                            Button(
                                onClick = { alInstalar(paquete) },
                                enabled = nombreValido(paquete),
                                modifier = Modifier.padding(top = 8.dp),
                            ) { Text("Instalar con uv") }
                            Text(
                                "Se instala en el .venv de este proyecto. Comprueba que el nombre es el que quieres.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                item {
                    Column(Modifier.padding(top = 16.dp)) {
                        Text("Arreglos", fontWeight = FontWeight.Bold)
                        when {
                            cargando -> Text("Buscando arreglos…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            acciones == null -> Text("La ayuda para Python no responde ahora.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            acciones.orEmpty().isEmpty() -> Text("Este problema no tiene arreglo automático.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else -> acciones.orEmpty().forEach { a ->
                                OutlinedButton(onClick = { alAplicar(a) }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                    Text(a.titulo + if (a.preferida) " ★" else "")
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alIrALinea) { Text("Ir a la línea") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}
