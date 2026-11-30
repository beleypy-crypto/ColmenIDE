package dev.colmenide.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColoresTemaTest {
    @Test fun test_leer_colores_hex() {
        assertEquals(0xFF112233.toInt(), leerColor("#112233"))
        assertEquals(0xFFAABBCC.toInt(), leerColor("#abc"))
        assertEquals(0x80112233.toInt(), leerColor("#11223380")) // el alfa va delante
        assertNull(leerColor("rojo"))
        assertNull(leerColor(null))
        assertNull(leerColor("#12"))
    }

    @Test fun test_contraste() {
        assertEquals(21.0, contraste(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, contraste(0xFF336699.toInt(), 0xFF336699.toInt()), 0.001)
    }

    @Test fun test_ajustar_contraste_acerca_al_extremo_contrario() {
        val fondoOscuro = 0xFF101010.toInt()
        val gris = 0xFF181818.toInt()
        val ajustado = ajustarContraste(gris, fondoOscuro, 4.5)
        assertTrue(contraste(ajustado, fondoOscuro) >= 4.5)
        val fondoClaro = 0xFFF0F0F0.toInt()
        assertTrue(contraste(ajustarContraste(0xFFE8E8E8.toInt(), fondoClaro, 4.5), fondoClaro) >= 4.5)
        // Si ya cumple, no se toca.
        assertEquals(0xFFFFFFFF.toInt(), ajustarContraste(0xFFFFFFFF.toInt(), fondoOscuro, 4.5))
    }

    @Test fun test_esquema_con_casi_nada_usa_valores_por_defecto() {
        val e = esquemaDe(mapOf("editor.background" to "#1e1e1e"), oscuro = true)
        assertEquals(0xFF1E1E1E.toInt(), e.fondo)
        revisar(e)
    }

    @Test fun test_texto_igual_al_fondo_se_corrige() {
        val e = esquemaDe(mapOf("editor.background" to "#202020", "editor.foreground" to "#202020"), oscuro = true)
        assertTrue(contraste(e.texto, e.fondo) >= 4.5)
        revisar(e)
    }

    @Test fun test_colores_con_alfa_se_mezclan_con_el_fondo() {
        val e = esquemaDe(mapOf("editor.background" to "#000000", "sideBar.background" to "#ffffff10", "editor.foreground" to "#ffffff"), oscuro = true)
        assertTrue("la barra lateral se ve casi negra, no blanca", luminancia(e.superficie) < 0.1)
    }

    @Test fun test_terminal_toma_ansi_del_tema_y_corrige_los_ilegibles() {
        val e = esquemaDe(
            mapOf("editor.background" to "#ffffff", "editor.foreground" to "#222222", "terminal.ansiYellow" to "#ffffe0", "terminal.ansiRed" to "#cc0000"),
            oscuro = false,
        )
        assertEquals(16, e.ansi.size)
        assertTrue(contraste(e.ansi[3], e.terminalFondo) >= 3.0) // el amarillo claro sobre blanco se oscurece
        assertTrue(contraste(e.ansi[1], e.terminalFondo) >= 3.0)
    }

    companion object {
        /** Lo que debe cumplir cualquier tema para que la interfaz se lea. */
        fun revisar(e: EsquemaColores, nombre: String = "") {
            fun ok(motivo: String, a: Int, b: Int, minimo: Double) =
                assertTrue("$nombre: $motivo (${"%.2f".format(contraste(a, b))} < $minimo)", contraste(a, b) >= minimo)
            ok("texto sobre fondo", e.texto, e.fondo, 4.5)
            ok("texto sobre superficie", e.textoSuperficie, e.superficie, 4.5)
            ok("texto sobre variante", e.textoVariante, e.variante, 4.5)
            ok("acento (títulos) sobre fondo", e.acentoTexto, e.fondo, 4.5)
            ok("texto de botón sobre acento", e.sobreAcento, e.acento, 4.5)
            ok("secundario sobre fondo", e.secundario, e.fondo, 4.5)
            ok("terciario sobre fondo", e.terciario, e.fondo, 4.5)
            ok("éxito sobre fondo", e.exito, e.fondo, 4.5)
            ok("error sobre fondo", e.error, e.fondo, 4.5)
            ok("texto de terminal", e.terminalTexto, e.terminalFondo, 4.5)
            e.ansi.forEachIndexed { i, c -> ok("ANSI $i", c, e.terminalFondo, 3.0) }
        }
    }
}
