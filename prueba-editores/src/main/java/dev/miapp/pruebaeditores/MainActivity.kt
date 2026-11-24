package dev.miapp.pruebaeditores

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Navegacion()
                }
            }
        }
    }
}

/** Rutas: "inicio", "sora/{lenguaje}/{grande}", "web/{editor}/{lenguaje}/{grande}". */
@Composable
private fun Navegacion() {
    var ruta by rememberSaveable { mutableStateOf("inicio") }
    BackHandler(enabled = ruta != "inicio") { ruta = "inicio" }
    val partes = ruta.split("/")
    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
        when (partes[0]) {
            "sora" -> PantallaEditor(Lenguaje.valueOf(partes[1]), partes[2].toBoolean()) { l, g ->
                Pendiente("Sora (${l.nombre}${if (g) ", grande" else ""})")
            }
            "web" -> PantallaEditor(Lenguaje.valueOf(partes[2]), partes[3].toBoolean()) { l, g ->
                Pendiente("${partes[1]} (${l.nombre}${if (g) ", grande" else ""})")
            }
            else -> Inicio(alAbrir = { ruta = it })
        }
    }
}

@Composable
private fun PantallaEditor(
    lenguaje: Lenguaje,
    grande: Boolean,
    contenido: @Composable (Lenguaje, Boolean) -> Unit,
) = contenido(lenguaje, grande)

@Composable
private fun Pendiente(nombre: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Pendiente: $nombre")
    }
}

@Composable
private fun Inicio(alAbrir: (String) -> Unit) {
    var lenguaje by rememberSaveable { mutableStateOf(Lenguaje.PYTHON) }
    var grande by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Prueba de editores", style = MaterialTheme.typography.headlineMedium)
        Text("Elige un lenguaje y prueba cada editor con tu teclado.")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Lenguaje.entries.take(3).forEach { l ->
                FilterChip(selected = l == lenguaje, onClick = { lenguaje = l }, label = { Text(l.nombre) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Lenguaje.entries.drop(3).forEach { l ->
                FilterChip(selected = l == lenguaje, onClick = { lenguaje = l }, label = { Text(l.nombre) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = grande, onCheckedChange = { grande = it })
            Text("  Archivo grande (5 000 líneas)")
        }
        BotonEditor("Sora (nativo)") { alAbrir("sora/${lenguaje.name}/$grande") }
        BotonEditor("CodeMirror 6") { alAbrir("web/codemirror/${lenguaje.name}/$grande") }
        BotonEditor("Monaco (VS Code)") { alAbrir("web/monaco/${lenguaje.name}/$grande") }
    }
}

@Composable
private fun BotonEditor(texto: String, alPulsar: () -> Unit) {
    Button(onClick = alPulsar, modifier = Modifier.fillMaxWidth().height(64.dp)) {
        Text(texto, style = MaterialTheme.typography.titleMedium)
    }
}
