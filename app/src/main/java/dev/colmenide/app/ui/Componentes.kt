package dev.colmenide.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

@Composable
fun Icono(@DrawableRes id: Int, descripcion: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    Icon(painterResource(id), contentDescription = descripcion, modifier = modifier.size(24.dp), tint = tint)
}

/** Botón de icono de 48 dp con su descripción para lectores de pantalla. */
@Composable
fun BotonIcono(@DrawableRes id: Int, descripcion: String, enabled: Boolean = true, tint: Color = LocalContentColor.current, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icono(id, descripcion, tint = if (enabled) tint else tint.copy(alpha = 0.38f))
    }
}

/** Diálogo con un campo de texto validado (crear, renombrar). [validar] devuelve el error o `null`. */
@Composable
fun DialogoTexto(
    titulo: String,
    etiqueta: String,
    inicial: String = "",
    confirmar: String,
    validar: (String) -> String?,
    alCancelar: () -> Unit,
    alConfirmar: (String) -> Unit,
    extra: @Composable () -> Unit = {},
) {
    var valor by remember { mutableStateOf(TextFieldValue(inicial, TextRange(0, inicial.substringBeforeLast('.').ifEmpty { inicial }.length))) }
    val error = if (valor.text.isEmpty()) null else validar(valor.text)
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { foco.requestFocus() }
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = {
            Column {
                OutlinedTextField(
                    value = valor,
                    onValueChange = { valor = it },
                    label = { Text(etiqueta) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = { if (error != null) Text(error) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().focusRequester(foco),
                )
                extra()
            }
        },
        confirmButton = {
            TextButton(onClick = { alConfirmar(valor.text) }, enabled = valor.text.isNotEmpty() && error == null) { Text(confirmar) }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** Confirmación de una acción que no se puede deshacer. */
@Composable
fun DialogoConfirmar(titulo: String, mensaje: String, confirmar: String, alCancelar: () -> Unit, alConfirmar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text(titulo) },
        text = { Text(mensaje) },
        confirmButton = {
            TextButton(onClick = alConfirmar) { Text(confirmar, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}
