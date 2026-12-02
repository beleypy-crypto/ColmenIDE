package dev.colmenide.app.comunidad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActualizacionesTest {
    @Test fun test_comparar_versiones() {
        assertTrue(compararVersiones("1.9.0", "2.0.0") < 0)
        assertTrue(compararVersiones("v2.0.1", "2.0.0") > 0)
        assertEquals(0, compararVersiones("v1.9.0", "1.9"))
        assertTrue(compararVersiones("1.10.0", "1.9.9") > 0) // no es orden alfabético
        assertTrue(compararVersiones("2.0.0-beta", "2.0.0") <= 0)
    }

    @Test fun test_lee_la_ultima_version_de_github() {
        val json = """{"tag_name":"v2.1.0","html_url":"https://github.com/beleypy-crypto/ColmenIDE/releases/tag/v2.1.0","draft":false,"prerelease":false,
            "assets":[{"name":"notas.md","browser_download_url":"https://x/notas.md"},{"name":"ColmenIDE-2.1.0.apk","browser_download_url":"https://github.com/beleypy-crypto/ColmenIDE/releases/download/v2.1.0/ColmenIDE-2.1.0.apk"}]}"""
        val v = leerVersionPublicada(json)!!
        assertEquals("2.1.0", v.version)
        assertEquals("https://github.com/beleypy-crypto/ColmenIDE/releases/download/v2.1.0/ColmenIDE-2.1.0.apk", v.apk)
        assertTrue(v.pagina.endsWith("/v2.1.0"))
        assertNull(leerVersionPublicada("""{"tag_name":"v3","draft":true}"""))
        assertNull(leerVersionPublicada("no es json"))
    }

    @Test fun test_hay_novedad_solo_si_es_mas_nueva() {
        val v = VersionPublicada("2.0.0", "https://p", null)
        assertTrue(hayNovedad("1.9.0", v))
        assertFalse(hayNovedad("2.0.0", v))
        assertFalse(hayNovedad("2.0.1", v))
        assertFalse(hayNovedad("1.9.0", null))
    }

    @Test fun test_se_comprueba_como_mucho_una_vez_al_dia() {
        val dia = 24L * 60 * 60 * 1000
        assertTrue(tocaComprobar(ultima = null, ahora = 1_000))
        assertFalse(tocaComprobar(ultima = 1_000, ahora = 1_000 + dia - 1))
        assertTrue(tocaComprobar(ultima = 1_000, ahora = 1_000 + dia))
        assertTrue(tocaComprobar(ultima = 5_000, ahora = 1_000)) // el reloj fue hacia atrás
    }

    private fun respuesta(v: String) = """{"tag_name":"v$v","html_url":"https://github.com/x/releases/tag/v$v","assets":[]}"""

    @Test fun test_el_comprobador_avisa_una_vez_al_dia_y_respeta_ahora_no() = kotlinx.coroutines.runBlocking {
        val almacen = dev.colmenide.app.AlmacenMemoria()
        var ahora = 1_000L
        var consultas = 0
        var publicada = "2.0.0"
        val c = ComprobadorVersiones(almacen, instalada = "1.9.0", reloj = { ahora }) { consultas++; respuesta(publicada) }
        c.comprobar()
        assertEquals("2.0.0", c.novedad.value?.version)
        c.comprobar() // el mismo día: no vuelve a preguntar
        assertEquals(1, consultas)
        c.ahoraNo()
        assertNull(c.novedad.value)
        // Otro día, la misma versión descartada: no se vuelve a avisar.
        ahora += 25L * 60 * 60 * 1000
        assertNull(ComprobadorVersiones(almacen, "1.9.0", { ahora }) { consultas++; respuesta(publicada) }.also { it.comprobar() }.novedad.value)
        // Sale otra más nueva: sí se avisa.
        publicada = "2.1.0"
        ahora += 25L * 60 * 60 * 1000
        assertEquals("2.1.0", ComprobadorVersiones(almacen, "1.9.0", { ahora }) { respuesta(publicada) }.also { it.comprobar() }.novedad.value?.version)
    }

    @Test fun test_sin_internet_no_pasa_nada_y_buscar_a_mano_siempre_pregunta() = kotlinx.coroutines.runBlocking {
        val almacen = dev.colmenide.app.AlmacenMemoria()
        var consultas = 0
        val c = ComprobadorVersiones(almacen, "2.0.0", { 1_000L }) { consultas++; null }
        c.comprobar()
        assertNull(c.novedad.value)
        assertEquals(ResultadoComprobacion.SIN_CONEXION, c.comprobar(forzar = true))
        assertEquals(2, consultas)
    }

    @Test fun test_etiquetas_raras_y_compilaciones() {
        assertTrue(compararVersiones("release-2.1.0", "2.0.0") > 0)
        assertEquals(0, compararVersiones("2.0.0+build-7", "2.0.0")) // «+…» no es una versión previa
    }

    @Test fun test_el_aviso_sigue_tras_reabrir_la_app_el_mismo_dia() = kotlinx.coroutines.runBlocking {
        val almacen = dev.colmenide.app.AlmacenMemoria()
        ComprobadorVersiones(almacen, "1.9.0", { 1_000L }) { respuesta("2.0.0") }.comprobar()
        val otraVez = ComprobadorVersiones(almacen, "1.9.0", { 2_000L }) { error("no debe preguntar") }
        assertEquals(ResultadoComprobacion.NO_TOCA, otraVez.comprobar())
        assertEquals("2.0.0", otraVez.novedad.value?.version)
        // Si ya se instaló esa versión, no se avisa.
        assertNull(ComprobadorVersiones(almacen, "2.0.0", { 3_000L }) { error("no") }.also { it.comprobar() }.novedad.value)
    }

    @Test fun test_si_github_limita_se_espera_una_hora_y_se_dice_claro() = kotlinx.coroutines.runBlocking {
        val almacen = dev.colmenide.app.AlmacenMemoria()
        var ahora = 1_000L
        var consultas = 0
        val c = ComprobadorVersiones(almacen, "1.9.0", { ahora }) { consultas++; "" } // "" = GitHub contestó con error (p. ej. 403)
        assertEquals(ResultadoComprobacion.GITHUB_NO_RESPONDE, c.comprobar())
        ahora += 30L * 60 * 1000
        assertEquals(ResultadoComprobacion.NO_TOCA, c.comprobar())
        ahora += 31L * 60 * 1000
        c.comprobar()
        assertEquals(2, consultas)
    }
}
