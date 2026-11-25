package dev.colmenide.app.editor

import dev.colmenide.app.lsp.EdicionTexto
import dev.colmenide.app.lsp.Sugerencia
import dev.colmenide.app.lsp.TipoSugerencia
import io.github.rosemoe.sora.text.Content
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class EdicionesTest {
    private val importar = EdicionTexto(0, 0, 0, 0, "from pathlib import Path\n")

    @Test fun test_aplicar_ediciones_en_orden_inverso() {
        val texto = Content("import os\n\nx = Pa\n")
        // Las posiciones son las del texto original: la de arriba no desplaza a la de abajo.
        aplicarEdiciones(texto, listOf(importar, EdicionTexto(2, 4, 2, 6, "Path")))
        assertEquals("from pathlib import Path\nimport os\n\nx = Path\n", texto.toString())
    }

    @Test fun test_ediciones_en_la_misma_linea() {
        val texto = Content("abcdef")
        aplicarEdiciones(texto, listOf(EdicionTexto(0, 0, 0, 1, "X"), EdicionTexto(0, 4, 0, 6, "YY")))
        assertEquals("XbcdYY", texto.toString())
    }

    @Test fun test_ediciones_fuera_de_rango_se_recortan() {
        val texto = Content("ab\ncd")
        aplicarEdiciones(texto, listOf(EdicionTexto(9, 9, 9, 9, "!"), EdicionTexto(0, 0, 0, 99, "Z")))
        assertEquals("Z\ncd!", texto.toString())
    }

    @Test fun test_el_import_y_la_palabra_en_la_misma_posicion() {
        // Pyrefly pone el import en (0,0) y la palabra que se escribe puede empezar justo ahí.
        val texto = Content("Pat")
        aplicarEdiciones(texto, listOf(importar, EdicionTexto(0, 0, 0, 3, "Path")))
        assertEquals("from pathlib import Path\nPath", texto.toString())
        val otra = Content("Pat")
        aplicarEdiciones(otra, listOf(EdicionTexto(0, 0, 0, 3, "Path"), importar))
        assertEquals("from pathlib import Path\nPath", otra.toString())
    }

    private fun sugerencia(vararg extra: EdicionTexto) =
        Sugerencia("Path", "Path", null, TipoSugerencia.CLASE, "1", "Path", extra.toList())

    /** Sora maqueta el texto en otro hilo y hasta entonces no deja mover el cursor ni editar. */
    private fun editor(texto: String): EditorCodigo {
        val e = EditorCodigo(RuntimeEnvironment.getApplication())
        e.setText(texto)
        e.measure(800, 600)
        e.layout(0, 0, 800, 600)
        repeat(100) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (e.isEditable) return@repeat
            Thread.sleep(20)
        }
        return e
    }

    @Test fun test_elegir_una_sugerencia_importa_y_deja_el_cursor_al_final() {
        val e = editor("import os\n\nx = Pa")
        e.setSelection(2, 6)
        elegirSugerencia(e, sugerencia(importar), prefijo = 2)
        assertEquals("from pathlib import Path\nimport os\n\nx = Path", e.text.toString())
        assertEquals(3, e.cursor.leftLine)
        assertEquals(8, e.cursor.leftColumn)
    }

    @Test fun test_elegir_en_la_primera_linea_con_el_import_en_la_misma_posicion() {
        val e = editor("Pat")
        e.setSelection(0, 3)
        elegirSugerencia(e, sugerencia(importar), prefijo = 3)
        assertEquals("from pathlib import Path\nPath", e.text.toString())
        assertEquals(1, e.cursor.leftLine)
        assertEquals(4, e.cursor.leftColumn)
    }

    @Test fun test_deshacer_revierte_todo_de_una_vez() {
        val e = editor("import os\n\nx = Pa")
        e.setSelection(2, 6)
        val original = e.text.toString()
        elegirSugerencia(e, sugerencia(importar), prefijo = 2)
        e.undo()
        assertEquals(original, e.text.toString())
    }
}
