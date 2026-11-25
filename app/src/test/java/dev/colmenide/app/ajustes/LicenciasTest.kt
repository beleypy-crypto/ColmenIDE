package dev.colmenide.app.ajustes

import org.junit.Assert.assertTrue
import org.junit.Test

class LicenciasTest {
    @Test fun test_ninguna_licencia_gpl() {
        assertTrue(LICENCIAS.none { it.licencia.startsWith("GPL") })
        assertTrue(LICENCIAS.any { it.nombre.contains("Sora") && it.licencia == "LGPL-2.1" })
        assertTrue(LICENCIAS.any { it.nombre.contains("Termux") && it.licencia == "Apache-2.0" })
        assertTrue(LICENCIAS.all { it.web.startsWith("https://") })
    }
}
