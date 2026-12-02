package dev.colmenide.app.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.R
import dev.colmenide.app.espacio.EstadoTeclas
import dev.colmenide.app.teclas.Modificadores
import dev.colmenide.app.ui.BotonIcono
import dev.colmenide.app.ui.Colores

/** Las terminales y procesos del proyecto, con pestañas. [alVista] da la vista activa (para la barra de teclas). */
@Composable
fun PanelTerminales(
    vm: TerminalesViewModel,
    teclas: EstadoTeclas,
    tamanoLetra: Float,
    tipografia: android.graphics.Typeface = android.graphics.Typeface.MONOSPACE,
    alVista: (VistaTerminal?) -> Unit,
    /** Al pellizcar la terminal: el tamaño de letra nuevo (para guardarlo). */
    alPellizcar: (Float) -> Unit = {},
    /** «Explicar el error»: recibe el texto de la terminal activa para preguntárselo a ColmenAgent. */
    alExplicar: ((String) -> Unit)? = null,
    alEnfocar: (Boolean) -> Unit,
    alOcultar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pestanas by vm.pestanas.collectAsStateWithLifecycle()
    val activa by vm.activa.collectAsStateWithLifecycle()
    val revision by vm.revision.collectAsStateWithLifecycle()
    val aviso by vm.aviso.collectAsStateWithLifecycle()
    val contexto = LocalContext.current
    val actual = pestanas.firstOrNull { it.id == activa }
    var enHistorial by remember { mutableStateOf(false) }
    var vistaActual by remember { mutableStateOf<VistaTerminal?>(null) }
    var renombrando by remember { mutableStateOf<PestanaTerminal?>(null) }

    Column(modifier.fillMaxSize().background(Color(MotorTerminal.colorFondo))) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    pestanas.forEach { p ->
                        PestanaDeTerminal(
                            p, p.id == activa,
                            alActivar = { vm.activar(p.id) },
                            alRenombrar = { renombrando = p },
                            alCerrar = { vm.cerrar(p.id) },
                        )
                    }
                }
                BotonIcono(R.drawable.ic_add, "Nueva terminal") { vm.nuevaTerminal() }
                if (actual != null) {
                    if (actual.viva && actual.tipo == TipoSesion.PROCESO) {
                        BotonIcono(R.drawable.ic_stop, "Detener", tint = Colores.error) { vm.detener(actual.id) }
                    }
                    if (alExplicar != null) {
                        BotonIcono(R.drawable.ic_smart_toy, "Explicar el error con ColmenAgent", tint = Colores.miel) {
                            vm.motor(actual.id)?.texto()?.let(alExplicar)
                        }
                    }
                    BotonIcono(R.drawable.ic_content_copy, "Copiar todo el texto") {
                        val texto = vm.motor(actual.id)?.texto().orEmpty()
                        contexto.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Terminal", texto))
                        Toast.makeText(contexto, "Texto de la terminal copiado.", Toast.LENGTH_SHORT).show()
                    }
                    BotonIcono(R.drawable.ic_content_paste, "Pegar") {
                        val clip = contexto.getSystemService(ClipboardManager::class.java).primaryClip
                        val texto = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(contexto)?.toString()
                        if (!texto.isNullOrEmpty()) vm.motor(actual.id)?.pegar(texto)
                    }
                }
                // Solo oculta el panel: las terminales y los procesos siguen vivos.
                BotonIcono(R.drawable.ic_close, "Cerrar el panel de la terminal") { alOcultar() }
            }
        }
        aviso?.let {
            Row(Modifier.fillMaxWidth().background(Colores.error.copy(alpha = 0.2f)).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = vm::descartarAviso) { Text("Cerrar") }
            }
        }
        if (actual != null && !actual.viva) {
            val ok = actual.codigoSalida == 0
            Text(
                if (ok) "Terminó bien (código 0)." else "Terminó con el código ${actual.codigoSalida ?: "?"}.",
                color = if (ok) Colores.exito else Colores.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (actual == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No hay terminales abiertas en este proyecto.", color = Color(MotorTerminal.colorTexto))
                    OutlinedButton(onClick = vm::nuevaTerminal, modifier = Modifier.padding(top = 12.dp)) { Text("Nueva terminal") }
                }
                alVista(null)
            } else {
                AndroidView(
                    factory = { ctx ->
                        VistaTerminal(ctx).apply {
                            setOnFocusChangeListener { _, foco -> alEnfocar(foco) }
                        }.also { vistaActual = it }
                    },
                    update = { vista ->
                        revision.let { }
                        val id = actual.id
                        // Primero los avisos de esta pestaña y luego el motor: al cambiarlo, el
                        // tamaño nuevo va al PTY de esta sesión y no al de la anterior.
                        vista.alEscribir = { vm.escribir(id, it) }
                        vista.alRedimensionar = { c, f -> vm.redimensionar(id, c, f) }
                        vista.modificadores = { teclas.modificadores }
                        vista.alConsumirModificadores = { teclas.modificadores = Modificadores() }
                        vista.alPellizcar = alPellizcar
                        vista.alCambiarHistorial = { enHistorial = it }
                        vista.tipografia(tipografia)
                        vista.tamanoLetra(tamanoLetra)
                        val motor = vm.motor(id)
                        if (vista.motor !== motor) vista.motor = motor
                        alVista(vista)
                    },
                    onRelease = { alVista(null); vistaActual = null },
                    modifier = Modifier.fillMaxSize(),
                )
                // Mirando el historial: un botón para volver a lo último.
                if (enHistorial) {
                    androidx.compose.material3.SmallFloatingActionButton(
                        onClick = { vistaActual?.irAlFinal() },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                            .semantics { contentDescription = "Ir al final de la terminal" },
                    ) { dev.colmenide.app.ui.Icono(R.drawable.ic_arrow_downward, null) }
                }
            }
        }
    }
    renombrando?.let { p ->
        dev.colmenide.app.ui.DialogoTexto(
            titulo = "Nombre de la pestaña",
            etiqueta = "Nombre",
            inicial = p.titulo.removePrefix("▶ "),
            confirmar = "Guardar",
            validar = { if (it.isBlank()) "Escribe un nombre." else if (it.length > 40) "Como mucho 40 letras." else null },
            alCancelar = { renombrando = null },
            alConfirmar = { vm.renombrar(p.id, it); renombrando = null },
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PestanaDeTerminal(p: PestanaTerminal, activa: Boolean, alActivar: () -> Unit, alRenombrar: () -> Unit, alCerrar: () -> Unit) {
    val estado = estadoDe(p)
    val (colorEstado, textoEstado) = when (estado) {
        EstadoPestana.EN_MARCHA -> Colores.exito to "en marcha"
        EstadoPestana.BIEN -> MaterialTheme.colorScheme.onSurfaceVariant to "terminó bien"
        EstadoPestana.ERROR -> Colores.error to "terminó con error${p.codigoSalida?.let { " (código $it)" } ?: ""}"
    }
    Row(
        Modifier.height(48.dp)
            .background(if (activa) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .combinedClickable(onClickLabel = "Ver ${p.titulo}", onLongClickLabel = "Renombrar", onClick = alActivar, onLongClick = alRenombrar)
            .semantics(mergeDescendants = true) { stateDescription = textoEstado }
            .padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dev.colmenide.app.ui.Icono(
            if (p.tipo == TipoSesion.PROCESO) R.drawable.ic_play_arrow else R.drawable.ic_terminal,
            null,
            tint = if (activa) Colores.miel else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        // Punto de estado: verde en marcha, gris si terminó bien, rojo si terminó con error.
        Box(Modifier.padding(start = 6.dp, end = 6.dp).size(8.dp).background(colorEstado, androidx.compose.foundation.shape.CircleShape))
        Text(
            p.titulo.removePrefix("▶ "),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (activa) Colores.miel else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (activa) FontWeight.Bold else FontWeight.Normal,
        )
        BotonIcono(R.drawable.ic_close, "Cerrar ${p.titulo.removePrefix("▶ ")}", onClick = alCerrar)
    }
}
