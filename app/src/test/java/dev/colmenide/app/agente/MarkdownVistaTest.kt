package dev.colmenide.app.agente

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import dev.colmenide.app.ui.Tema
import org.junit.Assert.assertEquals
import org.junit.Rule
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
class MarkdownVistaTest {
    @get:Rule val regla = createComposeRule()

    private val tokenizador = TokenizadorTextMate(RuntimeEnvironment.getApplication())
    private val tema get() = TemasCodigo.de(RuntimeEnvironment.getApplication(), "dark-plus")

    private fun mostrar(texto: String) = regla.setContent {
        Tema { MarkdownVista(texto, tokenizador, tema) }
    }

    @Test fun test_se_ven_titulo_lista_tabla_y_codigo() {
        mostrar("# Resumen\n\n- uno\n- dos\n\n| A | B |\n|---|---|\n| x | y |\n\n```python\nprint('hola')\n```")
        regla.onNodeWithText("Resumen").assertExists()
        regla.onNodeWithText("uno").assertExists()
        regla.onNodeWithText("dos").assertExists()
        regla.onNodeWithText("y").assertExists()
        regla.onNodeWithText("python").assertExists()
        regla.onNodeWithContentDescription("Copiar el código").assertExists()
    }

    @Test fun test_copiar_pone_el_codigo_en_el_portapapeles_y_cambia_el_boton() {
        mostrar("```python\nx = 1\nprint(x)\n```")
        regla.onNodeWithContentDescription("Copiar el código").performClick()
        regla.onNodeWithText("Copiado").assertExists()
        val cm = RuntimeEnvironment.getApplication().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        assertEquals("x = 1\nprint(x)", cm.primaryClip!!.getItemAt(0).text.toString())
    }

    @Test fun test_texto_a_medias_y_raro_no_rompe_la_pantalla() {
        mostrar("Mira **esto\n\n```js\nconst a = ")
        regla.onAllNodesWithText("Copiar", substring = true).assertCountEquals(1)
    }

    @Test fun test_texto_vacio_no_pinta_nada_ni_rompe() {
        mostrar("")
        regla.onAllNodesWithText("Copiar", substring = true).assertCountEquals(0)
    }
}
