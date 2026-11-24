package dev.colmenide.app.puente

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconexionTest {
    @Test fun test_reconecta_si_estaba_listo_y_se_perdio_la_conexion() {
        assertTrue(necesitaReconectar(EstadoPuente.Listo("0.1.0"), EstadoConexion.Desconectado))
        assertTrue(necesitaReconectar(EstadoPuente.Listo("0.1.0"), EstadoConexion.Error("x")))
    }

    @Test fun test_no_reconecta_si_esta_conectado_o_trabajando() {
        assertFalse(necesitaReconectar(EstadoPuente.Listo("0.1.0"), EstadoConexion.Conectado))
        assertFalse(necesitaReconectar(EstadoPuente.Trabajando("x"), EstadoConexion.Desconectado))
        assertFalse(necesitaReconectar(EstadoPuente.Fallo("m", "p"), EstadoConexion.Desconectado))
    }
}
