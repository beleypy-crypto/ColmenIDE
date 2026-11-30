package dev.colmenide.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Todos los temas que lleva la app: existen, se leen y se ven bien (los assets los genera copiarGramaticas). */
class TemasIncluidosTest {
    private val base = File("build/generated/assets/copiarGramaticas/textmate/themes")

    @Test fun test_hay_temas_oscuros_y_claros_de_sobra() {
        assertTrue(TEMAS.count { it.oscuro } >= 12)
        assertTrue(TEMAS.count { !it.oscuro } >= 8)
        assertEquals(TEMAS.size, TEMAS.map { it.id }.toSet().size)
        assertTrue(TEMAS.any { it.id == TEMA_OSCURO_POR_DEFECTO && it.oscuro })
        assertTrue(TEMAS.any { it.id == TEMA_CLARO_POR_DEFECTO && !it.oscuro })
        // Monokai y VS Code están (los que pidió el dueño).
        listOf("monokai", "dark-plus", "light-plus").forEach { id -> assertTrue(id, TEMAS.any { it.id == id }) }
    }

    @Test fun test_cada_tema_existe_y_se_lee_bien() {
        TEMAS.forEach { t ->
            val e = esquemaDeTema(t) { ruta -> File(base, ruta.removePrefix("textmate/themes/")).takeIf { it.isFile }?.readText() }
            assertEquals("${t.id}: oscuro/claro según su fondo", t.oscuro, luminancia(e.fondo) < 0.5)
            ColoresTemaTest.revisar(e, t.id)
        }
    }

    @Test fun test_un_tema_se_lee_una_sola_vez() {
        var lecturas = 0
        val t = TEMAS.first { it.id == "monokai" }
        val leer = { ruta: String -> lecturas++; File(base, ruta.removePrefix("textmate/themes/")).readText() }
        val a = esquemaDeTemaConCache(t, leer)
        val b = esquemaDeTemaConCache(t, leer)
        assertEquals(1, lecturas)
        assertTrue(a === b)
    }

    @Test fun test_un_tema_que_no_se_pudo_leer_no_se_queda_en_la_cache() {
        val t = TEMAS.first { it.id == "nord" }
        var lecturas = 0
        val fallar = { _: String -> lecturas++; null }
        esquemaDeTemaConCache(t, fallar) // sin archivo: colores de repuesto
        val bien = { ruta: String -> lecturas++; File(base, ruta.removePrefix("textmate/themes/")).readText() }
        val e = esquemaDeTemaConCache(t, bien) // se vuelve a intentar y ya no es el de repuesto
        assertEquals(2, lecturas)
        assertEquals(e, esquemaDeTemaConCache(t, bien)) // y ahora sí se guarda
        assertEquals(2, lecturas)
    }

    @Test fun test_los_archivos_del_editor_existen() {
        TEMAS.map { it.editorId }.toSet().forEach { id -> assertTrue("falta themes/$id.json", File(base, "$id.json").isFile) }
    }
}
