package dev.colmenide.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

class MuestraTemaTest {
    private val base = File("build/generated/assets/copiarGramaticas/textmate/themes")
    private fun leer(ruta: String) = File(base, ruta.removePrefix("textmate/themes/")).takeIf { it.isFile }?.readText()

    @Test fun test_saca_los_colores_del_codigo_de_un_tema() {
        val json = """{"colors":{"editor.background":"#282A36","editor.foreground":"#F8F8F2"},
            "tokenColors":[
              {"scope":"comment","settings":{"foreground":"#6272A4"}},
              {"scope":["keyword","storage.type"],"settings":{"foreground":"#FF79C6"}},
              {"scope":"string","settings":{"foreground":"#F1FA8C"}},
              {"scope":"entity.name.function, support.function","settings":{"foreground":"#50FA7B"}},
              {"scope":"constant.numeric","settings":{"foreground":"#BD93F9"}}]}"""
        val m = muestraDeTema(TemaApp("x", "X", true)) { json }
        assertEquals(leerColor("#282A36"), m.fondo)
        assertEquals(leerColor("#F8F8F2"), m.texto)
        assertEquals(leerColor("#FF79C6"), m.palabra)
        assertEquals(leerColor("#F1FA8C"), m.cadena)
        assertEquals(leerColor("#50FA7B"), m.funcion)
        assertEquals(leerColor("#6272A4"), m.comentario)
        assertEquals(leerColor("#BD93F9"), m.numero)
        assertEquals(m.palabra, m.marca) // sin colores propios, la marca del círculo es el color de las palabras clave
    }

    @Test fun test_colmena_usa_el_ambar_de_la_marca_en_su_circulo() {
        val t = temaPorId("colmena-oscuro")!!
        val m = muestraDeTema(t, ::leer)
        assertEquals(leerColor("#F5A800"), m.marca)
        assertEquals(leerColor("#1E1E1E"), m.fondo)
    }

    @Test fun test_todos_los_temas_dan_una_muestra_con_colores_distintos() {
        TEMAS.forEach { t ->
            val m = muestraDeTema(t, ::leer)
            assertNotEquals("${t.id}: palabra clave", m.fondo, m.palabra)
            assertNotEquals("${t.id}: cadena", m.fondo, m.cadena)
            assertNotEquals("${t.id}: función", m.fondo, m.funcion)
        }
    }

    @Test fun test_una_regla_posterior_manda_como_en_textmate() {
        val dark = muestraDeTema(temaPorId("dark-plus")!!, ::leer)
        assertEquals("for/return se ven morados en el editor", leerColor("#C586C0"), dark.palabra)
        val json = """{"tokenColors":[{"scope":"string","settings":{"foreground":"#111111"}},{"scope":"string","settings":{"foreground":"#222222"}}]}"""
        assertEquals(leerColor("#222222"), muestraDeTema(TemaApp("y", "Y", true)) { json }.cadena)
    }

    @Test fun test_si_no_se_pudo_leer_el_tema_no_se_queda_en_la_cache() {
        val t = TemaApp("sin-cache-${System.nanoTime()}", "Z", true, editorId = "dracula")
        val fallida = muestraDeTemaConCache(t) { null }
        val buena = muestraDeTemaConCache(t, ::leer)
        assertEquals(leerColor("#FF79C6"), buena.palabra)
        assertNotEquals(fallida, buena)
    }
}
