package dev.miapp.pruebaeditores.sora

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntradaCodigoTest {
    @Test
    fun saltaElCierreIgualAlSiguienteCaracter() {
        listOf(")", "]", "}", "\"", "'").forEach {
            assertTrue(it, debeSaltarCierre(it, it[0], haySeleccion = false))
        }
    }

    @Test
    fun noSaltaSiElSiguienteEsOtroOHaySeleccionOEsTextoLargo() {
        assertFalse(debeSaltarCierre(")", ']', haySeleccion = false))
        assertFalse(debeSaltarCierre(")", null, haySeleccion = false))
        assertFalse(debeSaltarCierre(")", ')', haySeleccion = true))
        assertFalse(debeSaltarCierre("))", ')', haySeleccion = false))
        assertFalse(debeSaltarCierre("a", 'a', haySeleccion = false))
    }

    @Test
    fun tipoDeEntradaEsComoElDeUnEditorWebSinAutocorreccion() {
        assertEquals(InputType.TYPE_CLASS_TEXT, TIPO_ENTRADA_CODIGO and InputType.TYPE_MASK_CLASS)
        assertEquals(InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT, TIPO_ENTRADA_CODIGO and InputType.TYPE_MASK_VARIATION)
        assertTrue(TIPO_ENTRADA_CODIGO and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0)
        assertEquals(0, TIPO_ENTRADA_CODIGO and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
    }
}
