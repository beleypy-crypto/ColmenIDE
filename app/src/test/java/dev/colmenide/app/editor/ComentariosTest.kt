package dev.colmenide.app.editor

import io.github.rosemoe.sora.text.Content
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class ComentariosTest {
    @Test fun test_prefijo_segun_el_archivo() {
        assertEquals("#", prefijoComentario("p/a.py"))
        assertEquals("#", prefijoComentario("p/pyproject.toml"))
        assertEquals("//", prefijoComentario("p/src/main.rs"))
        assertEquals("//", prefijoComentario("p/App.KT"))
        assertNull(prefijoComentario("p/notas.txt"))
    }

    @Test fun test_comentar_en_la_sangria_minima_sin_tocar_vacias() {
        assertEquals(
            listOf("    # if x:", "", "    #     y()"),
            alternarComentario(listOf("    if x:", "", "        y()"), "#"),
        )
    }

    @Test fun test_descomentar_si_todas_lo_estan() {
        assertEquals(listOf("if x:", "    y()", ""), alternarComentario(listOf("# if x:", "#     y()", ""), "#"))
        assertEquals(listOf("  a", "b"), alternarComentario(listOf("  //a", "// b"), "//"))
    }

    @Test fun test_mezcla_se_comenta_entera() {
        assertEquals(listOf("# # ya", "# no"), alternarComentario(listOf("# ya", "no"), "#"))
    }

    @Test fun test_solo_vacias_no_cambia() {
        assertEquals(listOf("", "  "), alternarComentario(listOf("", "  "), "#"))
    }

    @Test fun test_en_el_texto_y_un_solo_deshacer() {
        val texto = Content("a = 1\nb = 2\nc = 3")
        texto.isUndoEnabled = true
        alternarComentario(texto, 0, 1, "#")
        assertEquals("# a = 1\n# b = 2\nc = 3", texto.toString())
        texto.undo()
        assertEquals("a = 1\nb = 2\nc = 3", texto.toString())
    }
}
