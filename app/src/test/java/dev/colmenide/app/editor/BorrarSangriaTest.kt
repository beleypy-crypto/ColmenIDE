package dev.colmenide.app.editor

import android.os.Looper
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

/** Borrar (⌫) dentro de la sangría quita un nivel, como en VS Code, y nunca la línea entera. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class BorrarSangriaTest {
    private fun editor(texto: String, linea: Int, columna: Int) =
        EditorCodigo(RuntimeEnvironment.getApplication()).apply {
            setText(texto)
            // Sora maqueta el texto en otro hilo; hasta entonces no deja mover el cursor ni editar.
            measure(800, 600)
            layout(0, 0, 800, 600)
            repeat(100) {
                org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idle()
                if (isEditable) return@repeat
                Thread.sleep(20)
            }
            setSelection(linea, columna)
        }

    @Test fun test_borrar_en_la_sangria_quita_un_nivel_y_no_la_linea() {
        val e = editor("def f():\n        ", 1, 8)
        e.deleteText()
        assertEquals("def f():\n    ", e.text.toString())
        e.deleteText()
        assertEquals("def f():\n", e.text.toString())
        e.deleteText()
        assertEquals("def f():", e.text.toString())
    }

    @Test fun test_el_teclado_del_telefono_tambien_quita_un_nivel() {
        val e = editor("def f():\n    \nx = 1", 1, 4)
        e.isDisableSoftKbdIfHardKbdAvailable = false // Robolectric simula un teclado físico
        e.measure(800, 600)
        e.layout(0, 0, 800, 600)
        repeat(100) { // Sora calcula el diseño del texto en otro hilo; hasta entonces no acepta teclas
            shadowOf(Looper.getMainLooper()).idle()
            if (e.isEditable) return@repeat
            Thread.sleep(20)
        }
        val conexion = checkNotNull(e.onCreateInputConnection(EditorInfo())) { "editable=${e.isEditable}" }
        conexion.deleteSurroundingText(1, 0)
        assertEquals("def f():\n\nx = 1", e.text.toString())
        assertEquals(1, e.cursor.leftLine)
        assertEquals(0, e.cursor.leftColumn)
    }

    @Test fun test_un_espacio_suelto_entre_palabras_se_borra_de_uno_en_uno() {
        val e = editor("a  b", 0, 3)
        e.deleteText()
        assertEquals("a b", e.text.toString())
    }
}
