package dev.colmenide.app.agente

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatoAgenteTest {
    @Test fun test_tokens_cortos() {
        assertEquals("0", tokensCortos(0))
        assertEquals("850", tokensCortos(850))
        assertEquals("1k", tokensCortos(1_000))
        assertEquals("8,5k", tokensCortos(8_500))
        assertEquals("12k", tokensCortos(12_345))
        assertEquals("128k", tokensCortos(128_000))
        assertEquals("1M", tokensCortos(1_000_000))
        assertEquals("1,5M", tokensCortos(1_500_000))
    }

    @Test fun test_etiquetas_del_modelo() {
        assertEquals(listOf("razona", "herramientas", "128k"), etiquetasModelo(ModeloIA("a", "A", 128_000, true, true)))
        assertEquals(emptyList<String>(), etiquetasModelo(ModeloIA("a", "A", null, false, null)))
        assertEquals(listOf("8k"), etiquetasModelo(ModeloIA("a", "A", 8_000, false, false)))
    }

    @Test fun test_linea_de_omitido() {
        assertEquals(".env: puede tener claves o secretos", lineaOmitido(Omitido(".env", MotivoExclusion.SECRETO)))
    }
}
