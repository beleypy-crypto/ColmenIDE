package dev.colmenide.app.agente

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.colmenide.app.ui.Colores

private fun ayudaClave(p: Proveedor) = when (p.tipo) {
    TipoProveedor.OPENROUTER -> "Consigue una clave en openrouter.ai/keys"
    TipoProveedor.NVIDIA -> "Consigue una clave en build.nvidia.com (empieza por «nvapi-»)"
    TipoProveedor.OPENAI -> "Consigue una clave en platform.openai.com/api-keys"
    TipoProveedor.PERSONALIZADO -> "Sirve cualquier servicio compatible con OpenAI (Groq, DeepSeek…). Debe empezar por https:// (http solo para localhost, p. ej. Ollama en este teléfono). La clave es opcional."
}

/** Elegir proveedor, guardar su clave (cifrada en el teléfono) y fijar el límite de tokens por consulta. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogoConfigurarAgente(vm: AgenteViewModel, alCerrar: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // La clave que se escribe solo vive aquí, en memoria: nunca se guarda en el estado de la pantalla.
    var clave by remember { mutableStateOf("") }
    var url by remember { mutableStateOf(vm.urlPersonalizada()) }
    var tope by remember { mutableStateOf(ui.topeTokens.toString()) }
    val proveedor = PROVEEDORES.firstOrNull { it.id == ui.proveedorId } ?: PROVEEDORES.first()

    AlertDialog(
        onDismissRequest = alCerrar,
        title = { Text("Configurar ColmenAgent") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Proveedor", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PROVEEDORES.forEach { p ->
                        FilterChip(
                            selected = p.id == ui.proveedorId,
                            onClick = { clave = ""; vm.cambiarProveedor(p.id) },
                            label = { Text(p.nombre) },
                        )
                    }
                }
                Text(ayudaClave(proveedor), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (proveedor.tipo == TipoProveedor.PERSONALIZADO) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Dirección (termina en /v1)") },
                        placeholder = { Text("https://api.groq.com/openai/v1") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { vm.cambiarUrl(url) }, enabled = url.isNotBlank()) { Text("Usar esta dirección") }
                }
                OutlinedTextField(
                    value = clave,
                    onValueChange = { clave = it },
                    label = { Text(if (ui.hayClave) "Clave guardada (escribe otra para cambiarla)" else "Clave de API") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { if (vm.guardarClave(clave)) clave = "" }, enabled = clave.isNotBlank()) { Text("Guardar clave") }
                    if (ui.hayClave) TextButton(onClick = { vm.borrarClave() }) { Text("Borrar clave", color = Colores.error) }
                }
                Text(
                    "La clave se guarda cifrada en este teléfono y solo se envía a ${proveedor.nombre}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = tope,
                    onValueChange = { v -> tope = v.filter { it.isDigit() }.take(7) },
                    label = { Text("Tokens máximos de archivos por consulta") },
                    supportingText = { Text("Entre ${tokensCortos(AjustesIA.TOPE_MINIMO)} y ${tokensCortos(AjustesIA.TOPE_MAXIMO)}. Unos 4 caracteres por token.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Privacidad: los archivos que menciones con @ se envían a ${proveedor.nombre}. Los secretos (.env, claves, certificados), los binarios y lo que ignora .gitignore nunca se envían.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                tope.toIntOrNull()?.let { vm.cambiarTope(it) }
                alCerrar()
            }) { Text("Listo") }
        },
    )
}
