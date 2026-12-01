package dev.colmenide.app.editor

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import io.github.rosemoe.sora.widget.CodeEditor

private const val CIERRES = ")]}\"'"

/**
 * Tipo de entrada multilínea para código: sin autocorrección ni sugerencias del teclado (solo dentro
 * del editor; el resto del teléfono sigue igual). Algunos teclados ignoran la petición.
 */
const val TIPO_ENTRADA_CODIGO: Int =
    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

/** Si al escribir [texto] solo hay que pasar por encima del cierre que ya está a la derecha. */
fun debeSaltarCierre(texto: CharSequence, siguiente: Char?, haySeleccion: Boolean): Boolean =
    !haySeleccion && texto.length == 1 && texto[0] in CIERRES && siguiente == texto[0]

/** Editor Sora de ColmenIDE: salta cierres de paréntesis y comillas, y deja interceptar teclas (Ctrl). */
class EditorCodigo(context: Context) : CodeEditor(context) {
    /** Si devuelve `true`, el texto no se escribe (lo consumió, p. ej., un atajo con Ctrl). */
    var interceptor: ((CharSequence) -> Boolean)? = null

    init {
        inputType = TIPO_ENTRADA_CODIGO
        typefaceText = Typeface.MONOSPACE
        typefaceLineNumber = Typeface.MONOSPACE
        tabWidth = 4
        // ⌫ en la sangría quita un nivel (tabWidth espacios), como en VS Code; Sora, por defecto,
        // borraba la línea entera si solo tenía espacios.
        props.deleteEmptyLineFast = false
        props.deleteMultiSpaces = -1
    }

    override fun commitText(text: CharSequence, applyAutoIndent: Boolean, applySymbolCompletion: Boolean) {
        if (interceptor?.invoke(text) == true) return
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
