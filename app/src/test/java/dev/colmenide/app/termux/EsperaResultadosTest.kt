package dev.colmenide.app.termux

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class EsperaResultadosTest {
    private val espera = EsperaResultados()

    @Test fun test_resultado_entregado_despierta_al_que_espera() = runTest {
        val id = espera.nuevaEjecucion()
        val resultado = async { espera.esperar(id, 5.seconds) }
        espera.entregar(id, mapOf("exitCode" to 0, "stdout" to "listo", "err" to -1))
        assertEquals(ResultadoTermux.Terminado(0, "listo", ""), resultado.await())
    }

    @Test fun test_sin_resultado_da_tiempo_agotado_con_pista() = runTest {
        val id = espera.nuevaEjecucion()
        val resultado = espera.esperar(id, 100.milliseconds)
        assertEquals(ResultadoTermux.TiempoAgotado, resultado)
        assertTrue(pista(resultado).contains("allow-external-apps"))
    }

    @Test fun test_err_distinto_de_cero_es_fallo_de_termux() = runTest {
        val id = espera.nuevaEjecucion()
        espera.entregar(id, mapOf("err" to 2, "errmsg" to "allow-external-apps no está activado"))
        val resultado = espera.esperar(id, 1.seconds)
        assertEquals(ResultadoTermux.FalloTermux(2, "allow-external-apps no está activado"), resultado)
        assertTrue(pista(resultado).contains("allow-external-apps no está activado"))
    }

    @Test fun test_ids_unicos_y_resultado_de_otro_id_no_se_cruza() = runTest {
        val a = espera.nuevaEjecucion()
        val b = espera.nuevaEjecucion()
        assertFalse(a == b)
        val primero = async { espera.esperar(a, 200.milliseconds) }
        espera.entregar(b, mapOf("exitCode" to 0))
        assertEquals(ResultadoTermux.TiempoAgotado, primero.await())
        assertEquals(ResultadoTermux.Terminado(0, "", ""), espera.esperar(b, 1.seconds))
    }

    @Test fun test_resultado_antes_de_esperar_no_se_pierde() = runTest {
        val id = espera.nuevaEjecucion()
        espera.entregar(id, mapOf("exitCode" to 3, "stderr" to "ocupado", "err" to -1))
        assertEquals(ResultadoTermux.Terminado(3, "", "ocupado"), espera.esperar(id, 1.seconds))
    }

    @Test fun test_pista_de_codigo_distinto_de_cero_incluye_stderr() {
        val texto = pista(ResultadoTermux.Terminado(4, "", "línea 1\nEl archivo de token está vacío."))
        assertTrue(texto, texto.contains("4") && texto.contains("token está vacío"))
    }

    @Test fun test_ids_de_procesos_distintos_no_coinciden() {
        // Cada proceso de la app empieza en un id distinto: Android conserva los PendingIntent entre procesos.
        val primeros = (1..20).map { EsperaResultados().nuevaEjecucion() }.toSet()
        assertEquals(20, primeros.size)
    }
}
