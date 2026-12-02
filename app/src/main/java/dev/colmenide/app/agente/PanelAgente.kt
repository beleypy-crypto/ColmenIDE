package dev.colmenide.app.agente

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.R
import dev.colmenide.app.ui.Colores
import dev.colmenide.app.ui.Icono
import dev.colmenide.app.ui.BotonIcono

/** Los colores del azul de las menciones, claro u oscuro según el tema. */
private class AzulMencion(val texto: Color, val fondo: Color)

@Composable
private fun azulMencion(): AzulMencion {
    val oscuro = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (oscuro) AzulMencion(Color(0xFF8CC4FF), Color(0xFF4DA3FF).copy(alpha = 0.22f))
    else AzulMencion(Color(0xFF0B57B0), Color(0xFF1565C0).copy(alpha = 0.12f))
}

/** Pinta de azul las menciones reales (archivos o carpetas que existen) mientras se escribe; no cambia el texto. */
private class ResaltarMenciones(private val indice: List<String>, private val azul: AzulMencion) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val trozos = trozosDeMensaje(text.text, indice)
        val pintado = buildAnnotatedString {
            for (t in trozos) {
                if (t.esMencion) withStyle(SpanStyle(color = azul.texto, background = azul.fondo, fontWeight = FontWeight.Medium)) { append(t.texto) }
                else append(t.texto)
            }
        }
        return TransformedText(pintado, OffsetMapping.Identity)
    }
}

/** El texto de un mensaje con las menciones en azul (como chips). */
@Composable
private fun TextoConMenciones(texto: String, indice: List<String>, modifier: Modifier = Modifier) {
    val azul = azulMencion()
    val pintado = remember(texto, indice, azul) { ResaltarMenciones(indice, azul).filter(AnnotatedString(texto)).text }
    Text(pintado, modifier, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp))
}

/**
 * El chat de ColmenAgent: conversaciones del proyecto, modelo y esfuerzo, mensajes con Markdown, y una caja
 * con autocompletado de `@archivo`. En la tableta va a un lado del editor; en el teléfono ocupa la pantalla.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PanelAgente(
    vm: AgenteViewModel,
    tokenizador: Tokenizador,
    tema: TemaCodigo,
    alCerrar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val indice by vm.indice.collectAsStateWithLifecycle()
    // La caja de texto refleja el borrador del ViewModel: así no se pierde al cambiar de pestaña, y
    // «Explicar el error» puede dejar ahí una pregunta preparada.
    // Lo que se escribe va al ViewModel en el mismo momento (sin esperas que pierdan letras); solo una pregunta
    // preparada desde fuera (contador «preparadas») reemplaza el texto de la caja.
    var entradaEstado by remember { mutableStateOf(TextFieldValue(vm.borrador.value, TextRange(vm.borrador.value.length))) }
    val entrada = entradaEstado
    fun ponerEntrada(v: TextFieldValue) {
        entradaEstado = v
        if (v.text != vm.borrador.value) vm.cambiarBorrador(v.text)
    }
    val preparadas by vm.preparadas.collectAsStateWithLifecycle()
    LaunchedEffect(preparadas) {
        val t = vm.borrador.value
        if (t != entradaEstado.text) entradaEstado = TextFieldValue(t, TextRange(t.length))
    }
    var verConfig by rememberSaveable { mutableStateOf(false) }
    var verModelos by rememberSaveable { mutableStateOf(false) }
    var confirmarProyecto by rememberSaveable { mutableStateOf(false) }
    var proyectoAceptado by rememberSaveable { mutableStateOf(false) }
    var menuSesiones by remember { mutableStateOf(false) }
    val azul = azulMencion()
    val lista = rememberLazyListState()
    val puedeUsarse = ui.proveedor != null && (ui.hayClave || ui.proveedor?.tipo == TipoProveedor.PERSONALIZADO)

    val total = ui.sesion.mensajes.size + if (ui.respuesta != null) 1 else 0
    LaunchedEffect(total, ui.sesion.id) { if (total > 0) lista.scrollToItem(total - 1, 100_000) }
    LaunchedEffect(ui.respuesta?.length) {
        if (ui.respuesta != null && !lista.canScrollForward) lista.scrollToItem(total.coerceAtLeast(1) - 1, 100_000)
    }
    LaunchedEffect(Unit) { vm.refrescarIndice() }
    val escribiendoArroba = entrada.selection.collapsed && terminoActivo(entrada.text, entrada.selection.end) != null
    // Si la lista de archivos no se pudo leer (el puente iba mal), se vuelve a intentar al escribir una @.
    LaunchedEffect(escribiendoArroba) {
        if (escribiendoArroba && (ui.indiceEstado == EstadoIndice.ERROR || ui.indiceEstado == EstadoIndice.SIN_CARGAR)) vm.refrescarIndice()
    }

    fun enviar() {
        val t = entrada.text
        if (t.isBlank()) return
        if (vm.enviar(t)) ponerEntrada(TextFieldValue("")) // si no se pudo enviar, la pregunta se queda en la caja
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()) {
            // --- Cabecera ---
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icono(R.drawable.ic_smart_toy, null, tint = Colores.miel)
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text("ColmenAgent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Solo lee: no cambia tus archivos",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                BotonIcono(R.drawable.ic_settings, "Configurar ColmenAgent") { verConfig = true }
                BotonIcono(R.drawable.ic_close, "Cerrar ColmenAgent", onClick = alCerrar)
            }
            // --- Conversaciones ---
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextButton(onClick = { menuSesiones = true }, enabled = !ui.enCurso) {
                        Text(ui.sesion.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Icono(R.drawable.ic_keyboard_arrow_down, null)
                    }
                    DropdownMenu(expanded = menuSesiones, onDismissRequest = { menuSesiones = false }) {
                        DropdownMenuItem(
                            text = { Text("Nueva conversación") },
                            leadingIcon = { Icono(R.drawable.ic_add, null) },
                            onClick = { menuSesiones = false; vm.nuevaSesion() },
                        )
                        if (ui.sesiones.isNotEmpty()) HorizontalDivider()
                        ui.sesiones.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(s.titulo, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (s.id == ui.sesion.id) FontWeight.Bold else FontWeight.Normal) },
                                trailingIcon = {
                                    BotonIcono(R.drawable.ic_delete, "Borrar la conversación «${s.titulo}»") { menuSesiones = false; vm.borrarSesion(s.id) }
                                },
                                onClick = { menuSesiones = false; vm.abrirSesion(s.id) },
                            )
                        }
                    }
                }
            }
            // --- Modelo, esfuerzo y contexto ---
            if (puedeUsarse) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AssistChip(
                        onClick = { verModelos = true },
                        label = { Text(ui.modelo?.nombre ?: if (ui.cargandoModelos) "Cargando modelos…" else "Elegir modelo", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp)) },
                        trailingIcon = { Icono(R.drawable.ic_keyboard_arrow_down, null) },
                        modifier = Modifier.semantics { contentDescription = "Elegir modelo" },
                    )
                    if (ui.admiteEsfuerzo) {
                        Esfuerzo.entries.forEach { e ->
                            FilterChip(
                                selected = ui.esfuerzo == e,
                                onClick = { vm.cambiarEsfuerzo(if (ui.esfuerzo == e) null else e) },
                                label = { Text(e.etiqueta) },
                            )
                        }
                    }
                }
                ui.modelo?.contexto?.let { max ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(progress = { (ui.tokensUsados.toFloat() / max).coerceIn(0f, 1f) }, modifier = Modifier.weight(1f))
                        Text(
                            "${tokensCortos(ui.tokensUsados)} / ${tokensCortos(max)}",
                            modifier = Modifier.padding(start = 8.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                ui.errorModelos?.let { e ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(e, style = MaterialTheme.typography.bodySmall, color = Colores.error, modifier = Modifier.weight(1f))
                        TextButton(onClick = vm::cargarModelos) { Text("Reintentar") }
                    }
                }
            }
            HorizontalDivider()
            // --- Mensajes ---
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!puedeUsarse) {
                    Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Conecta un proveedor de IA", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Necesitas la clave de API de OpenRouter, NVIDIA NIM, OpenAI u otro servicio compatible. ColmenAgent lee tus archivos y responde tus dudas; no los modifica.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { verConfig = true }) { Text("Configurar") }
                    }
                } else if (ui.sesion.mensajes.isEmpty() && ui.respuesta == null) {
                    Column(Modifier.align(Alignment.Center).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Pregunta sobre tu proyecto", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Escribe @ para adjuntar un archivo o una carpeta (por ejemplo @src/app.py), o usa «Seleccionado» para lo que tienes marcado en el editor. Prueba: «¿Qué errores ves en @main.py?»",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(state = lista, modifier = Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(ui.sesion.mensajes.size, key = { it }) { i ->
                            val m = ui.sesion.mensajes[i]
                            MensajeVista(
                                m, indice, tokenizador, tema,
                                alReintentar = if (m.error && i == ui.sesion.mensajes.lastIndex && !ui.enCurso) vm::reintentar else null,
                            )
                        }
                        if (ui.preparando) {
                            item(key = "preparando") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(if (ui.proyectoCompleto) "Preparando el mapa del proyecto…" else "Leyendo los archivos…", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        val parcial = ui.respuesta
                        if (parcial != null) {
                            if (ui.pasos.isNotEmpty()) {
                                item(key = "pasos") { PasosVista(ui.pasos, enCurso = true) }
                            }
                            item(key = "respuesta") {
                                if (parcial.isEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text(if (ui.pasos.isNotEmpty()) "Mirando el proyecto…" else "Pensando…", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    MarkdownVista(parcial, tokenizador, tema)
                                }
                            }
                        }
                    }
                }
            }
            ui.aviso?.let { a ->
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(a, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    TextButton(onClick = vm::descartarAviso) { Text("Entendido") }
                }
            }
            // --- Autocompletado de @ ---
            val termino = if (entrada.selection.collapsed) terminoActivo(entrada.text, entrada.selection.end) else null
            val sugeridas = remember(termino?.consulta, indice, ui.sesion.id) { termino?.let { vm.sugerir(it.consulta) }.orEmpty() }
            if (termino != null) {
                HorizontalDivider()
                Column(Modifier.fillMaxWidth().heightIn(max = 280.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    when {
                        sugeridas.isNotEmpty() -> sugeridas.forEach { s ->
                            SugerenciaFila(s) {
                                val (texto, cursor) = aplicarSugerencia(entrada.text, termino, s)
                                ponerEntrada(TextFieldValue(texto, TextRange(cursor)))
                            }
                        }
                        ui.indiceEstado == EstadoIndice.CARGANDO && indice.isEmpty() -> Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Leyendo los archivos del proyecto…", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                        }
                        ui.indiceEstado == EstadoIndice.ERROR && indice.isEmpty() -> Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "No pude leer los archivos del proyecto: ${ui.indiceError ?: "el puente no responde"}",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = Colores.error,
                            )
                            TextButton(onClick = vm::refrescarIndice) { Text("Reintentar") }
                        }
                        else -> Text("Ningún archivo coincide con «${termino.consulta}»", Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider()
            // --- Caja de texto ---
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = {
                            val t = entrada.text
                            val c = entrada.selection.end.coerceIn(0, t.length)
                            val sep = if (c > 0 && !t[c - 1].isWhitespace()) " " else ""
                            ponerEntrada(TextFieldValue(t.substring(0, c) + sep + "@" + t.substring(c), TextRange(c + sep.length + 1)))
                        },
                        label = { Text("@ Archivo") },
                        modifier = Modifier.semantics { contentDescription = "Adjuntar un archivo" },
                    )
                    AssistChip(
                        onClick = {
                            val t = entrada.text
                            val c = entrada.selection.end.coerceIn(0, t.length)
                            val sep = if (c > 0 && !t[c - 1].isWhitespace()) " " else ""
                            val ins = "$sep@Seleccionado "
                            ponerEntrada(TextFieldValue(t.substring(0, c) + ins + t.substring(c), TextRange(c + ins.length)))
                        },
                        label = { Text("Seleccionado") },
                        modifier = Modifier.semantics { contentDescription = "Adjuntar lo seleccionado en el editor" },
                    )
                    FilterChip(
                        selected = ui.proyectoCompleto,
                        onClick = {
                            when {
                                ui.proyectoCompleto -> vm.cambiarProyectoCompleto(false)
                                proyectoAceptado -> vm.cambiarProyectoCompleto(true)
                                else -> confirmarProyecto = true
                            }
                        },
                        label = { Text("Proyecto completo") },
                        leadingIcon = { Icono(R.drawable.ic_search, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.semantics { contentDescription = "Dejar que ColmenAgent mire el proyecto por su cuenta" },
                    )
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    OutlinedTextField(
                        value = entrada,
                        onValueChange = { ponerEntrada(it) },
                        modifier = Modifier.weight(1f).onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && it.isCtrlPressed) { enviar(); true } else false
                        },
                        placeholder = { Text("Pregunta algo… usa @ para adjuntar archivos") },
                        minLines = 1,
                        maxLines = 6,
                        visualTransformation = remember(indice, azul) { ResaltarMenciones(indice, azul) },
                        shape = RoundedCornerShape(16.dp),
                    )
                    if (ui.enCurso) {
                        FilledIconButton(onClick = vm::detener, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)) {
                            Icono(R.drawable.ic_stop, "Detener la respuesta")
                        }
                    } else {
                        FilledIconButton(onClick = ::enviar, enabled = entrada.text.isNotBlank(), modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)) {
                            Icono(R.drawable.ic_send, "Enviar")
                        }
                    }
                }
            }
        }
    }

    if (verConfig) DialogoConfigurarAgente(vm, alCerrar = { verConfig = false })
    if (verModelos) SelectorModelos(vm, alCerrar = { verModelos = false })
    if (confirmarProyecto) {
        DialogoProyectoCompleto(
            ui.topeTokens,
            ui.proveedor?.nombre ?: "el proveedor",
            alActivar = { proyectoAceptado = true; confirmarProyecto = false; vm.cambiarProyectoCompleto(true) },
            alCancelar = { confirmarProyecto = false },
        )
    }
    ui.confirmar?.let { plan -> DialogoConfirmarEnvio(plan, ui.proveedor?.nombre ?: "el proveedor", alEnviar = vm::confirmarEnvio, alCancelar = { vm.cancelarEnvio()?.let { t -> if (entrada.text.isBlank()) ponerEntrada(TextFieldValue(t, TextRange(t.length))) } }) }
}

@Composable
private fun SugerenciaFila(s: Sugerencia, alElegir: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = alElegir).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (s) {
            Sugerencia.Seleccionado -> {
                Icono(R.drawable.ic_edit, null, tint = Colores.miel)
                Column(Modifier.padding(start = 10.dp)) {
                    Text("Seleccionado", fontWeight = FontWeight.Medium)
                    Text("Lo marcado en el editor (o el archivo abierto)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            is Sugerencia.Ruta -> {
                Icono(if (s.esCarpeta) R.drawable.ic_folder else R.drawable.ic_draft, null, tint = azulMencion().texto)
                val sinBarra = s.ruta.trimEnd('/')
                val nombre = sinBarra.substringAfterLast('/') + if (s.esCarpeta) "/" else ""
                val padre = sinBarra.substringBeforeLast('/', "")
                Column(Modifier.padding(start = 10.dp)) {
                    Text(nombre, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, maxLines = 1)
                    if (padre.isNotEmpty()) Text(padre, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun MensajeVista(
    m: MensajeChat,
    indice: List<String>,
    tokenizador: Tokenizador,
    tema: TemaCodigo,
    alReintentar: (() -> Unit)?,
) {
    when {
        m.rol == "user" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.widthIn(max = 520.dp),
            ) {
                SelectionContainer { TextoConMenciones(m.texto, indice, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
            }
        }
        m.error -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (m.pasos.isNotEmpty()) PasosVista(m.pasos, enCurso = false)
            Text(m.texto, color = Colores.error, style = MaterialTheme.typography.bodyMedium)
            if (alReintentar != null) TextButton(onClick = alReintentar) { Text("Reintentar") }
        }
        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (m.pasos.isNotEmpty()) PasosVista(m.pasos, enCurso = false)
            m.archivosLeidos?.let { n ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icono(R.drawable.ic_draft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Text(
                        "Leyó $n ${if (n == 1) "archivo" else "archivos"}",
                        modifier = Modifier.padding(start = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SelectionContainer { MarkdownVista(m.texto, tokenizador, tema) }
        }
    }
}

/** Lo que hizo ColmenAgent con sus herramientas: abierto mientras trabaja, plegado en las respuestas guardadas. */
@Composable
private fun PasosVista(pasos: List<String>, enCurso: Boolean) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    val visible = enCurso || abierto
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.clickable(enabled = !enCurso) { abierto = !abierto }.semantics { contentDescription = if (visible) "Ocultar los pasos" else "Ver los pasos" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icono(
                if (visible) R.drawable.ic_keyboard_arrow_down else R.drawable.ic_keyboard_arrow_right,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                "${pasos.size} ${if (pasos.size == 1) "paso" else "pasos"} mirando el proyecto",
                modifier = Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (visible) {
            pasos.forEach { p ->
                Text("· $p", Modifier.padding(start = 20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Una vez por sesión de la pantalla: qué hace «Proyecto completo» y cuánto puede gastar. */
@Composable
private fun DialogoProyectoCompleto(tope: Int, proveedor: String, alActivar: () -> Unit, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("¿Dejar que mire el proyecto?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ColmenAgent podrá listar carpetas, buscar y leer archivos del proyecto por su cuenta para contestar. Solo lee: nunca cambia nada.")
                Text("Lo que lea se envía a $proveedor. Lee como mucho ~${tokensCortos(tope)} tokens por pregunta (lo cambias en la configuración), pero cada paso reenvía la conversación, así que el gasto total puede ser varias veces mayor.")
                Text("Nunca lee secretos (.env, claves), binarios, carpetas generadas ni lo que ignora Git.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = alActivar) { Text("Activar") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** Antes de mandar muchos archivos (o si se dejó algo fuera) se enseña qué va a salir del teléfono. */
@Composable
private fun DialogoConfirmarEnvio(plan: PlanContexto, proveedor: String, alEnviar: () -> Unit, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("¿Enviar estos archivos?") },
        text = {
            Column(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(resumenContexto(plan) ?: "No se enviará ningún archivo, solo tu pregunta.", fontWeight = FontWeight.Medium)
                Text("Irán a $proveedor.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.heightIn(max = 230.dp)) {
                    items(plan.archivos.size) { i ->
                        val a = plan.archivos[i]
                        Text("${a.ruta}  (~${tokensCortos(a.tokens)})", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (plan.omitidos.isNotEmpty()) {
                        item {
                            Text("No se enviará:", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                        }
                        items(plan.omitidos.size) { i ->
                            Text(lineaOmitido(plan.omitidos[i]), style = MaterialTheme.typography.bodySmall, color = Colores.ambar)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = alEnviar) { Text(if (plan.archivos.isEmpty()) "Enviar la pregunta" else "Enviar") } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** Los modelos que ofrece el proveedor (se leen de su API); un toque cambia de modelo. */
@Composable
private fun SelectorModelos(vm: AgenteViewModel, alCerrar: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var busqueda by remember { mutableStateOf("") }
    var manual by remember { mutableStateOf("") }
    val filtrados = remember(ui.modelos, busqueda) {
        val q = busqueda.trim().lowercase()
        if (q.isEmpty()) ui.modelos else ui.modelos.filter { q in it.id.lowercase() || q in it.nombre.lowercase() }
    }
    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Modelos de ${ui.proveedor?.nombre ?: "IA"}") },
        text = {
            Column(Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = busqueda,
                    onValueChange = { busqueda = it },
                    placeholder = { Text("Buscar modelo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                when {
                    ui.cargandoModelos -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Leyendo la lista…", Modifier.padding(start = 8.dp))
                    }
                    ui.errorModelos != null -> Text(ui.errorModelos!!, color = Colores.error, style = MaterialTheme.typography.bodySmall)
                    ui.modelos.isEmpty() -> Text("El proveedor no devolvió modelos. Escribe el id de uno abajo.", style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(filtrados.size, key = { filtrados[it].id }) { i ->
                        val m = filtrados[i]
                        Column(
                            Modifier.fillMaxWidth().clickable { vm.elegirModelo(m.id); alCerrar() }.padding(vertical = 8.dp),
                        ) {
                            Text(m.nombre, fontWeight = if (m.id == ui.modeloId) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (listOf(m.id) + etiquetasModelo(m)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it },
                        placeholder = { Text("Otro id de modelo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.elegirModelo(manual.trim()); alCerrar() }, enabled = manual.isNotBlank()) { Text("Usar") }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::cargarModelos) { Text("Actualizar lista") } },
        dismissButton = { TextButton(onClick = alCerrar) { Text("Cerrar") } },
    )
}
