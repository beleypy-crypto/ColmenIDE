package dev.colmenide.app.espacio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.colmenide.app.archivos.Busqueda
import dev.colmenide.app.archivos.Indice
import dev.colmenide.app.archivos.OpcionesBusqueda
import dev.colmenide.app.archivos.Resultado
import dev.colmenide.app.lsp.SimboloProyecto
import dev.colmenide.app.lsp.Ubicacion
import dev.colmenide.app.editor.Interruptor
import dev.colmenide.app.editor.Simbolo
import dev.colmenide.app.ui.Colores
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ALTO_LISTA = 420.dp

@Composable
private fun CampoConFoco(valor: String, alCambiar: (String) -> Unit, pista: String, alEnviar: () -> Unit, error: Boolean = false) {
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        placeholder = { Text(pista) },
        singleLine = true,
        isError = error,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onGo = { alEnviar() }),
        modifier = Modifier.fillMaxWidth().focusRequester(foco),
    )
}

/** Nombre del archivo en grande y su carpeta (sin el proyecto) debajo. */
@Composable
private fun FilaRuta(ruta: String, proyecto: String, alPulsar: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = alPulsar).padding(vertical = 8.dp)) {
        Text(ruta.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
        val carpeta = ruta.removePrefix("$proyecto/").substringBeforeLast('/', "")
        if (carpeta.isNotEmpty()) {
            Text(carpeta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** «Abrir archivo por nombre» (Ctrl+P): se escriben unas letras y se elige el archivo. */
@Composable
fun DialogoAbrirRapido(proyecto: String, cargar: suspend () -> Indice, alAbrir: (String) -> Unit, alCerrar: () -> Unit) {
    var rutas by remember { mutableStateOf<List<String>?>(null) }
    var truncado by remember { mutableStateOf(false) }
    var consulta by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val indice = cargar()
        truncado = indice.truncado
        rutas = indice.archivos
    }
    val lista = rutas?.let { filtrarRutas(consulta, it) }.orEmpty()
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Abrir archivo") },
        text = {
            Column {
                CampoConFoco(consulta, { consulta = it }, "Nombre del archivo", alEnviar = { lista.firstOrNull()?.let(alAbrir) })
                if (truncado) {
                    Text(
                        "El proyecto tiene muchísimos archivos: solo se buscan los ${rutas?.size} primeros.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Colores.ambar,
                    )
                }
                when {
                    rutas == null -> CircularProgressIndicator(Modifier.padding(16.dp).align(Alignment.CenterHorizontally))
                    lista.isEmpty() -> Text("Ningún archivo se llama así.", Modifier.padding(top = 12.dp))
                    else -> LazyColumn(Modifier.heightIn(max = ALTO_LISTA)) {
                        items(lista) { r -> FilaRuta(r, proyecto) { alAbrir(r) } }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

/** Buscar (y reemplazar) en todos los archivos del proyecto (Ctrl+Mayús+F). */
@Composable
fun DialogoBuscarProyecto(
    proyecto: String,
    inicial: String,
    buscar: suspend (String, OpcionesBusqueda) -> Result<Busqueda>,
    reemplazar: suspend (String, String, OpcionesBusqueda) -> Result<Int>,
    alAbrir: (Resultado) -> Unit,
    alCerrar: () -> Unit,
) {
    var consulta by rememberSaveable { mutableStateOf(inicial) }
    var reemplazo by rememberSaveable { mutableStateOf("") }
    var conReemplazo by rememberSaveable { mutableStateOf(false) }
    var mayusculas by rememberSaveable { mutableStateOf(false) }
    var palabra by rememberSaveable { mutableStateOf(false) }
    var regex by rememberSaveable { mutableStateOf(false) }
    var busqueda by remember { mutableStateOf<Busqueda?>(null) }
    var buscando by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }
    var hecho by remember { mutableStateOf<String?>(null) }
    var errorPuente by remember { mutableStateOf<String?>(null) }
    var reemplazando by remember { mutableStateOf(false) }
    var vuelta by remember { mutableStateOf(0) }
    val alcance = rememberCoroutineScope()
    val opciones = OpcionesBusqueda(mayusculas, palabra, regex)
    // La expresión regular la comprueba el puente (es la sintaxis de Python, no la de Java).
    val error = errorPuente

    // Se busca solo al dejar de escribir un momento, para no recorrer el proyecto con cada letra.
    LaunchedEffect(consulta, opciones, vuelta) {
        busqueda = null
        errorPuente = null
        if (consulta.isEmpty()) return@LaunchedEffect
        delay(350)
        buscando = true
        try {
            buscar(consulta, opciones).onSuccess { busqueda = it }.onFailure { errorPuente = it.message ?: "No se pudo buscar." }
        } finally {
            buscando = false
        }
    }
    val resultados = busqueda?.resultados.orEmpty()
    val archivos = resultados.map { it.ruta }.distinct().size

    AlertDialog(
        // Mientras se reemplaza no se cierra: así el trabajo termina y se ve cómo acabó.
        onDismissRequest = { if (!reemplazando) alCerrar() },
        title = { Text("Buscar en el proyecto") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        CampoConFoco(consulta, { if (!reemplazando) { consulta = it; hecho = null } }, "Buscar", alEnviar = { vuelta++ }, error = error != null)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Interruptor("Aa", "Distinguir mayúsculas", mayusculas) { mayusculas = !mayusculas }
                    Interruptor("ab", "Palabra completa", palabra) { palabra = !palabra }
                    Interruptor(".*", "Expresión regular", regex) { regex = !regex }
                    TextButton(onClick = { conReemplazo = !conReemplazo }) { Text(if (conReemplazo) "Sin reemplazar" else "Reemplazar…") }
                }
                if (conReemplazo) {
                    OutlinedTextField(
                        value = reemplazo,
                        onValueChange = { reemplazo = it },
                        placeholder = { Text(if (regex) "Reemplazar por (\\1 = grupo 1)" else "Reemplazar por") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { confirmar = true }, enabled = resultados.isNotEmpty() && !buscando && !reemplazando) {
                        Text(if (reemplazando) "Reemplazando…" else "Reemplazar en todos los archivos")
                    }
                }
                Text(
                    when {
                        error != null -> error
                        reemplazando -> "Reemplazando…"
                        hecho != null -> hecho!!
                        consulta.isEmpty() -> "Escribe lo que buscas."
                        buscando -> "Buscando…"
                        busqueda == null -> ""
                        resultados.isEmpty() -> "Sin resultados."
                        busqueda!!.truncado -> "Se muestran los primeros ${resultados.size} resultados (${cuantos(archivos, "archivo", "archivos")})."
                        else -> "${cuantos(resultados.size, "resultado", "resultados")} en ${cuantos(archivos, "archivo", "archivos")}."
                    },
                    color = if (error != null) Colores.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
                LazyColumn(Modifier.heightIn(max = ALTO_LISTA)) {
                    var anterior: String? = null
                    resultados.forEach { r ->
                        if (r.ruta != anterior) {
                            anterior = r.ruta
                            item(key = "archivo:${r.ruta}") {
                                Text(
                                    r.ruta.removePrefix("$proyecto/"),
                                    fontWeight = FontWeight.Bold,
                                    color = Colores.miel,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                        item(key = "${r.ruta}:${r.linea}:${r.columna}") {
                            Row(Modifier.fillMaxWidth().clickable { alAbrir(r) }.padding(vertical = 6.dp)) {
                                Text("${r.linea + 1}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 8.dp))
                                Text(r.texto.trim(), fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar, enabled = !reemplazando) { Text("Cerrar") } },
    )

    if (confirmar) {
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("¿Reemplazar en todo el proyecto?") },
            text = {
                Text(
                    "Se cambiará «$consulta» por «$reemplazo» en ${cuantos(archivos, "archivo", "archivos")}" +
                        (if (busqueda?.truncado == true) " (y quizá en más que no se muestran)" else "") +
                        ". Lo que tengas sin guardar se guarda antes. Se puede deshacer con Git, no con el botón de deshacer.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmar = false
                    if (reemplazando) return@TextButton
                    reemplazando = true
                    alcance.launch {
                        try {
                            reemplazar(consulta, reemplazo, opciones)
                                .onSuccess { total ->
                                    hecho = "Hecho: ${cuantos(total, "cambio", "cambios")}."
                                    vuelta++
                                }
                                .onFailure { hecho = it.message ?: "No se pudo reemplazar." }
                        } finally {
                            reemplazando = false
                        }
                    }
                }) { Text("Reemplazar") }
            },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar") } },
        )
    }
}

/** «Funciones y clases» del archivo: se toca una para ir a ella. */
@Composable
fun DialogoSimbolos(archivo: String, cargar: suspend () -> List<Simbolo>, alElegir: (Simbolo) -> Unit, alCerrar: () -> Unit) {
    var simbolos by remember { mutableStateOf<List<Simbolo>?>(null) }
    var filtro by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { simbolos = cargar() }
    val lista = simbolos.orEmpty().filter { filtro.isBlank() || it.nombre.contains(filtro.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Funciones y clases de $archivo") },
        text = {
            Column {
                CampoConFoco(filtro, { filtro = it }, "Filtrar", alEnviar = { lista.firstOrNull()?.let(alElegir) })
                when {
                    simbolos == null -> CircularProgressIndicator(Modifier.padding(16.dp).align(Alignment.CenterHorizontally))
                    lista.isEmpty() -> Text(
                        if (simbolos!!.isEmpty()) "No encontré funciones ni clases en este archivo." else "Ninguna se llama así.",
                        Modifier.padding(top = 12.dp),
                    )
                    else -> LazyColumn(Modifier.heightIn(max = ALTO_LISTA)) {
                        items(lista) { s ->
                            Row(
                                Modifier.fillMaxWidth().clickable { alElegir(s) }.padding(start = (s.nivel * 16).dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(s.nombre, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${s.tipo} · línea ${s.linea + 1}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

/** «1 archivo», «3 archivos». */
private fun cuantos(n: Int, uno: String, varios: String) = "$n ${if (n == 1) uno else varios}"

/** Dónde se usa un símbolo en el proyecto. */
@Composable
fun DialogoUsos(simbolo: String, usos: List<Ubicacion.EnProyecto>, proyecto: String, alElegir: (Ubicacion.EnProyecto) -> Unit, alCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Usos de «$simbolo»") },
        text = {
            if (usos.isEmpty()) {
                Text("No encontré usos.")
            } else {
                Column {
                    Text(
                        cuantos(usos.size, "uso", "usos") + " en " + cuantos(usos.map { it.ruta }.distinct().size, "archivo", "archivos") + ".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyColumn(Modifier.heightIn(max = ALTO_LISTA)) {
                        items(usos) { u ->
                            Row(Modifier.fillMaxWidth().clickable { alElegir(u) }.padding(vertical = 8.dp)) {
                                Text(u.ruta.removePrefix("$proyecto/"), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("línea ${u.linea + 1}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}

/** Pide el nombre nuevo de un símbolo. */
@Composable
fun DialogoRenombrar(actual: String, alAceptar: (String) -> Unit, alCerrar: () -> Unit) {
    var nuevo by rememberSaveable { mutableStateOf(actual) }
    val valido = nuevo.isNotEmpty() && nuevo != actual && nuevo.all { it.isLetterOrDigit() || it == '_' } && !nuevo.first().isDigit()
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Renombrar «$actual»") },
        text = {
            Column {
                CampoConFoco(nuevo, { nuevo = it }, "Nombre nuevo", alEnviar = { if (valido) alAceptar(nuevo) }, error = nuevo.isNotEmpty() && !valido && nuevo != actual)
                Text(
                    "Se cambia en todos los archivos del proyecto donde se usa. Los archivos abiertos se pueden deshacer.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { alAceptar(nuevo) }, enabled = valido) { Text("Renombrar") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cancelar") } },
    )
}

/** «Ir a símbolo del proyecto» (Ctrl+T): se escribe y salen funciones y clases de cualquier archivo. */
@Composable
fun DialogoSimbolosProyecto(proyecto: String, buscar: suspend (String) -> List<SimboloProyecto>?, alElegir: (SimboloProyecto) -> Unit, alCerrar: () -> Unit) {
    var consulta by rememberSaveable { mutableStateOf("") }
    var lista by remember { mutableStateOf<List<SimboloProyecto>?>(null) }
    var fallo by remember { mutableStateOf(false) }
    LaunchedEffect(consulta) {
        delay(250)
        val r = buscar(consulta)
        fallo = r == null
        lista = r
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Ir a un símbolo del proyecto") },
        text = {
            Column {
                CampoConFoco(consulta, { consulta = it }, "Nombre de una función o clase", alEnviar = { lista?.firstOrNull()?.let(alElegir) })
                when {
                    fallo -> Text("Hace falta Pyright o Pyrefly (Ajustes → Lenguajes → Python).", Modifier.padding(top = 12.dp))
                    lista == null -> CircularProgressIndicator(Modifier.padding(16.dp).align(Alignment.CenterHorizontally))
                    lista!!.isEmpty() -> Text("No hay símbolos con ese nombre.", Modifier.padding(top = 12.dp))
                    else -> LazyColumn(Modifier.heightIn(max = ALTO_LISTA)) {
                        items(lista!!) { s ->
                            Column(Modifier.fillMaxWidth().clickable { alElegir(s) }.padding(vertical = 8.dp)) {
                                Text(s.nombre, fontFamily = FontFamily.Monospace)
                                Text(
                                    "${s.tipo} · ${s.ruta.removePrefix("$proyecto/")}:${s.linea + 1}" + (s.contenedor?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}
