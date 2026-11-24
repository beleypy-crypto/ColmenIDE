package dev.miapp.pruebaeditores.sora

import android.content.Context
import android.text.InputType
import io.github.rosemoe.sora.widget.CodeEditor

private const val CIERRES = ")]}\"'"

/**
 * Tipo de entrada que anuncian CodeMirror y Monaco (campo web multilínea sin
 * autocorrección), para que el teclado trate a Sora igual que a los editores web.
 */
const val TIPO_ENTRADA_CODIGO: Int =
    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE

/** Si al escribir [texto] solo hay que pasar por encima del cierre que ya está a la derecha. */
fun debeSaltarCierre(texto: CharSequence, siguiente: Char?, haySeleccion: Boolean): Boolean =
    !haySeleccion && texto.length == 1 && texto[0] in CIERRES && siguiente == texto[0]

/** CodeEditor de Sora que salta el cierre de paréntesis y comillas, como CodeMirror y Monaco. */
class EditorCodigo(context: Context) : CodeEditor(context) {
    init {
        inputType = TIPO_ENTRADA_CODIGO
    }

    override fun commitText(text: CharSequence, applyAutoIndent: Boolean, applySymbolCompletion: Boolean) {
        val cursor = cursor
        val linea = cursor.leftLine
        val columna = cursor.leftColumn
        val contenido = getText()
        val siguiente = if (columna < contenido.getColumnCount(linea)) contenido.charAt(linea, columna) else null
        if (debeSaltarCierre(text, siguiente, cursor.isSelected)) {
            setSelection(linea, columna + 1)
            return
        }
        super.commitText(text, applyAutoIndent, applySymbolCompletion)
    }
}
