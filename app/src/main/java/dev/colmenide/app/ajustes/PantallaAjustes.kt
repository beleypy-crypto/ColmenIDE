package dev.colmenide.app.ajustes

import androidx.compose.ui.graphics.Color as ColorCompose
import dev.colmenide.app.ui.esquemaDeTemaConCache
import dev.colmenide.app.ui.EsquemaColores
import dev.colmenide.app.ui.TemaApp
import dev.colmenide.app.ui.TEMAS
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.produceState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import dev.colmenide.app.lsp.MotorTipos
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
import androidx.compose.material3.TextButton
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
import dev.colmenide.app.FuenteCodigo
import dev.colmenide.app.ModoTema
import dev.colmenide.app.ui.Fuentes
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
    /** Para «Comprobar la instalación» de Python (sin canal no se ofrece). */
    canal: dev.colmenide.app.puente.CanalPuente? = null,
) {
    val contexto = LocalContext.current
    var verDiagnostico by remember { mutableStateOf(false) }
    val tamano by ajustes.tamanoLetra.collectAsStateWithLifecycle()
    val tema by ajustes.tema.collectAsStateWithLifecycle()
    val python by ajustes.python.collectAsStateWithLifecycle()
    val fuente by ajustes.fuente.collectAsStateWithLifecycle()
    val temaOscuro by ajustes.temaOscuro.collectAsStateWithLifecycle()
    val temaClaro by ajustes.temaClaro.collectAsStateWithLifecycle()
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
                    Text("Letra del código", fontWeight = FontWeight.Bold)
                    listOf(
                        FuenteCodigo.SISTEMA to "La del teléfono",
                        FuenteCodigo.FIRA_CODE to "Fira Code (con ligaduras: -> != >=)",
                    ).forEach { (f, nombre) -> Opcion(nombre, fuente == f) { ajustes.cambiarFuente(f) } }
                    val tipografia = remember(fuente) { Fuentes.tipografia(contexto, fuente) }
                    Text(
                        "def hola(a, b):  # a != b  ->  Así se verá",
                        style = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily(tipografia), fontSize = tamano.sp),
                    )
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
                Seccion("Colores de la app") {
                    Text(
                        "Cada tema cambia la interfaz, el editor y la terminal. Se usa el oscuro o el claro según el modo de arriba.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SelectorTema("Tema oscuro", TEMAS.filter { it.oscuro }, temaOscuro, ajustes::cambiarTemaOscuro)
                    SelectorTema("Tema claro", TEMAS.filter { !it.oscuro }, temaClaro, ajustes::cambiarTemaClaro)
                }
                Seccion("Python") {
                    Text("Motor de tipos y sugerencias", fontWeight = FontWeight.Bold)
                    listOf(
                        MotorTipos.PYRIGHT to "Pyright (recomendado: el estándar, el de VS Code)",
                        MotorTipos.PYREFLY to "Pyrefly (más ligero, sin Node)",
                    ).forEach { (motor, nombre) ->
                        Opcion(nombre, python.motor == motor) { ajustes.cambiarPython(python.copy(motor = motor)) }
                    }
                    Text("Si el elegido no está instalado se usa el otro.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Nivel de comprobación de tipos (Pyright)", fontWeight = FontWeight.Bold)
                    listOf(
                        "off" to "Desactivado: solo errores de sintaxis y nombres",
                        "basic" to "Básico",
                        "standard" to "Estándar (recomendado)",
                        "strict" to "Estricto: avisa de todo lo que no tenga tipos",
                    ).forEach { (nivel, nombre) ->
                        Opcion(nombre, python.nivel == nivel) { ajustes.cambiarPython(python.copy(nivel = nivel)) }
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(value = python.todoElProyecto, role = Role.Switch) { ajustes.cambiarPython(python.copy(todoElProyecto = it)) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Revisar todo el proyecto")
                            Text(
                                "Pyright lee todos los archivos y avisa de problemas aunque no estén abiertos. Gasta algo más de batería.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = python.todoElProyecto, onCheckedChange = null)
                    }
                    if (canal != null) {
                        TextButton(onClick = { verDiagnostico = true }) { Text("Comprobar la instalación") }
                    }
                    Text(
                        "Un pyrightconfig.json o [tool.pyright] en pyproject.toml del proyecto manda sobre esto. Si ahí pones «exclude», acuérdate de incluir .venv.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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

    if (verDiagnostico && canal != null) {
        DialogoDiagnostico(
            comprobar = { dev.colmenide.app.lenguajes.Lenguajes(canal).diagnostico() },
            versionApp = versionApp,
            versionPuente = (estadoPuente as? EstadoPuente.Listo)?.version,
            alCerrar = { verDiagnostico = false },
        )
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

/** Lista de temas con una muestra de sus colores (fondo, barra, acento y texto). */
@Composable
private fun SelectorTema(titulo: String, temas: List<TemaApp>, elegido: String, alElegir: (String) -> Unit) {
    val contexto = LocalContext.current
    var abierto by remember { mutableStateOf(false) }
    val actual = temas.firstOrNull { it.id == elegido } ?: temas.first()
    Text(titulo, fontWeight = FontWeight.Bold)
    FilaTema(actual, contexto, seleccionado = true, alPulsar = { abierto = !abierto }, flecha = true)
    if (abierto) {
        temas.forEach { t ->
            FilaTema(t, contexto, seleccionado = t.id == elegido, alPulsar = { alElegir(t.id); abierto = false }, flecha = false)
        }
    }
}

@Composable
private fun FilaTema(tema: TemaApp, contexto: android.content.Context, seleccionado: Boolean, alPulsar: () -> Unit, flecha: Boolean) {
    val colores by produceState<EsquemaColores?>(null, tema.id) {
        value = withContext(Dispatchers.Default) {
            esquemaDeTemaConCache(tema) { ruta -> runCatching { contexto.assets.open(ruta).bufferedReader().use { it.readText() } }.getOrNull() }
        }
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = seleccionado && !flecha, role = if (flecha) Role.DropdownList else Role.RadioButton, onClick = alPulsar),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!flecha) RadioButton(selected = seleccionado, onClick = null)
        if (!flecha) Spacer(Modifier.width(8.dp))
        Text(tema.nombre, Modifier.weight(1f))
        colores?.let { c ->
            Row(
                Modifier.background(ColorCompose(c.fondo), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(c.superficie, c.acento, c.error, c.exito, c.texto).forEach { color ->
                    Box(Modifier.size(12.dp).background(ColorCompose(color), RoundedCornerShape(6.dp)))
                }
            }
        }
        if (flecha) Icono(R.drawable.ic_keyboard_arrow_down, null)
    }
}

@Composable
private fun Opcion(texto: String, elegida: Boolean, alElegir: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = elegida, role = Role.RadioButton, onClick = alElegir),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = elegida, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(texto)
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
