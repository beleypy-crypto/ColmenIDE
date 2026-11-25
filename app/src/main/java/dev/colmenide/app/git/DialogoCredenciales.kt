package dev.colmenide.app.git

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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

/** Usuario y token personal para push, pull y clonar por HTTPS. El token no se vuelve a mostrar. */
@Composable
fun DialogoCredenciales(actual: Credenciales?, alCancelar: () -> Unit, alGuardar: (Credenciales) -> Unit, alBorrar: () -> Unit) {
    var usuario by remember { mutableStateOf(actual?.usuario.orEmpty()) }
    var servidor by remember { mutableStateOf(actual?.host ?: "github.com") }
    var token by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("Cuenta de Git") },
        text = {
            Column {
                Text(
                    "Para subir y bajar cambios por HTTPS (GitHub, GitLab…) se usa tu usuario y un token personal " +
                        "en lugar de la contraseña. Se guarda cifrado en este teléfono y solo se envía a ese servidor.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = servidor,
                    onValueChange = { servidor = it.trim().lowercase() },
                    label = { Text("Servidor (por ejemplo, github.com)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                OutlinedTextField(
                    value = usuario,
                    onValueChange = { usuario = it.trim() },
                    label = { Text("Usuario") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it.trim() },
                    label = { Text(if (actual != null) "Token nuevo (vacío = el mismo)" else "Token personal") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                if (actual != null) {
                    TextButton(onClick = alBorrar, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Borrar la cuenta guardada", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            val tokenFinal = token.ifEmpty { actual?.token.orEmpty() }
            TextButton(
                onClick = { alGuardar(Credenciales(usuario, tokenFinal, servidor.removePrefix("https://").trimEnd('/'))) },
                enabled = usuario.isNotEmpty() && tokenFinal.isNotEmpty() && servidor.isNotEmpty(),
            ) {
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}
