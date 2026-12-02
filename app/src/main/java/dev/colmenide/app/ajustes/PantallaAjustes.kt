package dev.colmenide.app.ajustes

import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.Ajustes
import dev.colmenide.app.FuenteCodigo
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
    /** «Buscar actualizaciones» (sin él no se ofrece). */
    versiones: dev.colmenide.app.comunidad.ComprobadorVersiones? = null,
    alAbrirWeb: (String) -> Unit = {},
    /** «Reportar un fallo»: los datos del teléfono y el registro (con la versión del puente si se sabe). */
    datosInforme: ((String?) -> dev.colmenide.app.comunidad.DatosInforme)? = null,
) {
    val contexto = LocalContext.current
    var verDiagnostico by remember { mutableStateOf(false) }
    val tamano by ajustes.tamanoLetra.collectAsStateWithLifecycle()
    val python by ajustes.python.collectAsStateWithLifecycle()
    val fuente by ajustes.fuente.collectAsStateWithLifecycle()
    val estadoPuente by puente.estado.collectAsStateWithLifecycle()
    var cuenta by remember { mutableStateOf(credenciales()) }
    var verCuenta by remember { mutableStateOf(false) }
    var repetir by remember { mutableStateOf(false) }
    var filtro by rememberSaveable { mutableStateOf("") }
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
                OutlinedTextField(
                    value = filtro,
                    onValueChange = { filtro = it },
                    placeholder = { Text("Buscar en los ajustes") },
                    leadingIcon = { Icono(R.drawable.ic_search, null) },
                    trailingIcon = { if (filtro.isNotEmpty()) BotonIcono(R.drawable.ic_close, "Borrar la búsqueda") { filtro = "" } },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (SECCIONES_AJUSTES.none { coincideAjuste(filtro, it) }) {
                    Text("Nada coincide con «$filtro».", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                }
                TituloGrupo("Personalizar", filtro)
                Seccion("Apariencia", filtro) {
                    Text(
                        "Cada tema cambia la interfaz, el editor y la terminal. En «Automático» sigue el modo oscuro o claro del teléfono.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    dev.colmenide.app.configuracion.EleccionTema(ajustes)
                }
                Seccion("Editor", filtro) {
                    Text("Tamaño de letra: ${"%.1f".format(tamano).removeSuffix(",0").removeSuffix(".0")}")
                    Slider(
                        value = tamano,
                        onValueChange = ajustes::cambiarTamano,
                        valueRange = Ajustes.MINIMO..Ajustes.MAXIMO,
                        steps = ((Ajustes.MAXIMO - Ajustes.MINIMO) * 2).toInt() - 1,
                    )
                    Text("Letra del código", fontWeight = FontWeight.Bold)
                    FuenteCodigo.entries.forEach { f ->
                        Opcion(f.nombre + if (Fuentes.conLigaduras(f)) " (con ligaduras: -> != >=)" else "", fuente == f) { ajustes.cambiarFuente(f) }
                    }
                    val tipografia = remember(fuente) { Fuentes.tipografia(contexto, fuente) }
                    Text(
                        "def hola(a, b):  # a != b  ->  Así se verá",
                        style = androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily(tipografia), fontSize = tamano.sp),
                    )
                }
                Seccion("Terminal", filtro) {
                    SeccionTerminal(ajustes)
                }
                TituloGrupo("Programar", filtro)
                Seccion("Lenguajes", filtro) {
                    Fila(R.drawable.ic_code, "Instalar o quitar lenguajes", "Python, JavaScript, Java, C++ y Rust.", alLenguajes)
                }
                Seccion("Python", filtro) {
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
                Seccion("Cuenta de Git", filtro) {
                    Fila(
                        icono = R.drawable.ic_fork_right,
                        titulo = cuenta?.let { "Usuario: ${it.usuario}" } ?: "Sin cuenta guardada",
                        detalle = "Usuario y token personal para push, pull y clonar por HTTPS.",
                    ) { verCuenta = true }
                }
                TituloGrupo("Sistema", filtro)
                Seccion("Puente y Termux", filtro) {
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
                Seccion("Acerca de", filtro) {
                    Text("ColmenIDE $versionApp" + ((estadoPuente as? EstadoPuente.Listo)?.let { " · puente ${it.version}" } ?: ""))
                    SeccionComunidad(versiones, alAbrirWeb, datosInforme?.let { f -> { f((estadoPuente as? EstadoPuente.Listo)?.version) } })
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
private fun TituloGrupo(grupo: String, filtro: String) {
    if (SECCIONES_AJUSTES.none { it.grupo == grupo && coincideAjuste(filtro, it) }) return
    Text(
        grupo.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp, top = 6.dp).semantics { heading() },
    )
}

/** Una sección; con algo escrito en el buscador, solo sale si coincide. */
@Composable
private fun Seccion(titulo: String, filtro: String, contenido: @Composable () -> Unit) {
    val datos = SECCIONES_AJUSTES.firstOrNull { it.titulo == titulo }
    if (datos != null && !coincideAjuste(filtro, datos)) return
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
