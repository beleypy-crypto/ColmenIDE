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

    @Test fun test_en_segundo_plano_no_se_vuelve_a_arrancar_el_puente_que_se_apago_por_reposo() {
        // Puente «por demanda»: si la app no está a la vista y el puente se apaga solo, no se le obliga a volver.
        assertFalse(necesitaReconectar(EstadoPuente.Listo("0.2.0"), EstadoConexion.Desconectado, primerPlano = false))
        assertTrue(necesitaReconectar(EstadoPuente.Listo("0.2.0"), EstadoConexion.Desconectado, primerPlano = true))
    }
}
