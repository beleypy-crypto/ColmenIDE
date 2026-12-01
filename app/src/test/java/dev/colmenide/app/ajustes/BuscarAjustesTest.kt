package dev.colmenide.app.ajustes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuscarAjustesTest {
    @Test fun test_sin_filtro_se_ve_todo() = assertTrue(coincideAjuste("  ", SECCIONES_AJUSTES.first()))

    @Test fun test_busca_en_el_titulo_y_las_palabras_sin_mayusculas_ni_tildes() {
        val terminal = SECCIONES_AJUSTES.first { it.titulo == "Terminal" }
        assertTrue(coincideAjuste("TERM", terminal))
        assertTrue(coincideAjuste("cursor", terminal))
        val apariencia = SECCIONES_AJUSTES.first { it.titulo == "Apariencia" }
        assertTrue(coincideAjuste("aparíencia", apariencia))
        assertTrue(coincideAjuste("oscuro", apariencia))
        assertFalse(coincideAjuste("token", apariencia))
    }

    @Test fun test_las_secciones_van_por_grupos_en_orden() {
        assertEquals(listOf("Personalizar", "Programar", "Sistema"), SECCIONES_AJUSTES.map { it.grupo }.distinct())
        assertEquals(
            listOf("Apariencia", "Editor", "Terminal", "Lenguajes", "Python", "Cuenta de Git", "Puente y Termux", "Acerca de"),
            SECCIONES_AJUSTES.map { it.titulo },
        )
    }
}
