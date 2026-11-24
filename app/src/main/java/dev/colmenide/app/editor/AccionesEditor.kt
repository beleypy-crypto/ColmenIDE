package dev.colmenide.app.editor

import dev.colmenide.app.teclas.Atajo
import dev.colmenide.app.teclas.Tecla
import io.github.rosemoe.sora.widget.SelectionMovement
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** Lo que hace cada tecla de la barra en el editor (el texto pasa por el mismo camino que el teclado). */
fun EditorCodigo.aplicar(tecla: Tecla) {
    when (tecla) {
        is Tecla.Texto -> commitText(tecla.texto)
        Tecla.Tab -> indentOrCommitTab()
        Tecla.Izquierda -> moveSelection(SelectionMovement.LEFT)
        Tecla.Derecha -> moveSelection(SelectionMovement.RIGHT)
        Tecla.Arriba -> moveSelection(SelectionMovement.UP)
        Tecla.Abajo -> moveSelection(SelectionMovement.DOWN)
        Tecla.Inicio -> moveSelection(SelectionMovement.LINE_START)
        Tecla.Fin -> moveSelection(SelectionMovement.LINE_END)
        Tecla.Deshacer -> if (canUndo()) undo()
        Tecla.Rehacer -> if (canRedo()) redo()
        Tecla.Esc -> getComponent(EditorAutoCompletion::class.java).hide()
        Tecla.Ctrl, Tecla.Alt -> Unit
    }
}

fun EditorCodigo.aplicar(atajo: Atajo, alGuardar: () -> Unit, alBuscar: () -> Unit) {
    when (atajo) {
        Atajo.DESHACER -> if (canUndo()) undo()
        Atajo.REHACER -> if (canRedo()) redo()
        Atajo.GUARDAR -> alGuardar()
        Atajo.BUSCAR -> alBuscar()
        Atajo.SELECCIONAR_TODO -> selectAll()
        Atajo.COPIAR -> copyText()
        Atajo.CORTAR -> cutText()
        Atajo.PEGAR -> pasteText()
    }
}

/** Motivo por el que la búsqueda no se puede hacer (expresión regular mal escrita), o `null`. */
fun validarBusqueda(texto: String, regex: Boolean): String? {
    if (!regex || texto.isEmpty()) return null
    return try {
        Pattern.compile(texto)
        null
    } catch (e: PatternSyntaxException) {
        "La expresión regular no es válida."
    }
}
