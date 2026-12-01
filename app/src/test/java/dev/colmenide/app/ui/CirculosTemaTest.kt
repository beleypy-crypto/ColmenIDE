package dev.colmenide.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CirculosTemaTest {
    @get:Rule val regla = createComposeRule()

    private val oscuros = TEMAS.filter { it.oscuro }

    @Test fun test_tocar_un_circulo_elige_ese_tema() {
        var elegido by mutableStateOf("colmena-oscuro")
        regla.setContent { Tema { CirculosTema(oscuros, elegido, { elegido = it }) } }
        regla.onNodeWithContentDescription("Tema Dracula").performClick()
        regla.waitForIdle()
        assertEquals("dracula", elegido)
        regla.onNodeWithContentDescription("Tema Dracula").assertIsSelected()
    }

    @Test fun test_se_ven_ocho_y_ver_todos_muestra_el_resto() {
        regla.setContent { Tema { CirculosTema(oscuros, "colmena-oscuro", {}) } }
        assertEquals(8, regla.onAllNodesWithContentDescription("Tema ", substring = true).fetchSemanticsNodes().size)
        regla.onNodeWithText("Ver todos los temas (${oscuros.size})", substring = true).performClick()
        regla.waitForIdle()
        assertEquals(oscuros.size, regla.onAllNodesWithContentDescription("Tema ", substring = true).fetchSemanticsNodes().size)
    }

    @Test fun test_el_elegido_se_ve_aunque_no_este_entre_los_primeros() {
        val ultimo = oscuros.last()
        regla.setContent { Tema { CirculosTema(oscuros, ultimo.id, {}) } }
        regla.onNodeWithContentDescription("Tema ${ultimo.nombre}").assertIsSelected()
    }
}
