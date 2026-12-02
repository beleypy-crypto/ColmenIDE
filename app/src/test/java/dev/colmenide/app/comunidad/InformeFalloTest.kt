package dev.colmenide.app.comunidad

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class InformeFalloTest {
    private val datos = DatosInforme(
        fabricante = "TECNO", modelo = "LH8n", android = "14", sdk = 34,
        versionApp = "2.0.0", versionPuente = "0.2.0",
        registro = "10:00 Puente listo\n10:01 Error: no responde\n10:02 token ghp_abcdefghijklmnopqrstuvwxyz0123456789 usado\nAuthorization: Bearer sk-or-v1-1234567890abcdef1234567890\nclave nvapi-ABCDEFGHIJKLMNOPQRSTUVWX",
    )

    @Test fun test_el_informe_lleva_el_telefono_y_las_versiones() {
        val t = textoInforme(datos)
        assertTrue(t, t.contains("TECNO LH8n") && t.contains("Android 14") && t.contains("2.0.0") && t.contains("0.2.0"))
        assertTrue(t.contains("Error: no responde"))
    }

    @Test fun test_nunca_lleva_tokens_ni_claves() {
        val t = textoInforme(datos)
        listOf("ghp_abcdef", "sk-or-v1-1234", "nvapi-ABCDEF").forEach { assertFalse(it, t.contains(it)) }
        assertTrue(t.contains("[oculto]"))
    }

    @Test fun test_la_direccion_abre_la_plantilla_de_fallos_y_no_es_enorme() {
        val largo = datos.copy(registro = (1..3000).joinToString("\n") { "línea de registro número $it" })
        val url = urlInforme(textoInforme(largo))
        assertTrue(url.startsWith("https://github.com/beleypy-crypto/ColmenIDE/issues/new?"))
        assertTrue(url.contains("template=fallo.md"))
        assertTrue("las direcciones muy largas fallan en el navegador", url.length <= 7_000)
        val cuerpo = URLDecoder.decode(url.substringAfter("body="), "UTF-8")
        assertTrue(cuerpo.contains("línea de registro número 3000")) // se queda con lo último, lo más útil
    }
}
