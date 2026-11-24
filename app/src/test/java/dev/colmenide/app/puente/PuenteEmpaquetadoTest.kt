package dev.colmenide.app.puente

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PuenteEmpaquetadoTest {
    private val assets = mapOf(
        "puente/puente.pyz" to byteArrayOf(80, 75, 3, 4),
        "puente/version" to "0.1.0\n".toByteArray(),
    )
    private val empaquetado = PuenteEmpaquetado { ruta -> assets.getValue(ruta).inputStream() }

    @Test fun test_lee_el_pyz_de_los_assets() = assertArrayEquals(byteArrayOf(80, 75, 3, 4), empaquetado.pyz())

    @Test fun test_version_sin_espacios() = assertEquals("0.1.0", empaquetado.version())
}
