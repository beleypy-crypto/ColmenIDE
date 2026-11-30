package dev.colmenide.app.termux

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EnlaceTermuxTest {
    private val contexto: Context get() = RuntimeEnvironment.getApplication()

    @Test fun test_enlazar_une_la_app_a_un_servicio_de_termux() {
        val enlace = EnlaceTermux(contexto)
        enlace.enlazar()
        assertTrue(enlace.enlazado)
        assertEquals(1, shadowOf(RuntimeEnvironment.getApplication()).boundServiceConnections.size)
    }

    @Test fun test_enlazar_dos_veces_no_duplica_y_desenlazar_suelta() {
        val enlace = EnlaceTermux(contexto)
        enlace.enlazar()
        enlace.enlazar()
        assertEquals(1, shadowOf(RuntimeEnvironment.getApplication()).boundServiceConnections.size)
        enlace.desenlazar()
        assertFalse(enlace.enlazado)
        assertEquals(0, shadowOf(RuntimeEnvironment.getApplication()).boundServiceConnections.size)
        enlace.desenlazar() // soltar de nuevo no falla
    }

    @Test fun test_si_termux_no_esta_o_no_deja_no_pasa_nada() {
        val enlace = EnlaceTermux(contexto, permitido = { false })
        enlace.enlazar()
        assertFalse(enlace.enlazado)
        enlace.desenlazar()
    }

    @Test fun test_deja_en_el_registro_si_el_enlace_funciono() {
        val lineas = mutableListOf<String>()
        EnlaceTermux(contexto, alRegistrar = { lineas += it }).enlazar()
        assertTrue(lineas.toString(), lineas.any { it.contains("Enlace con Termux: sí") })
        val sin = mutableListOf<String>()
        EnlaceTermux(contexto, permitido = { false }, alRegistrar = { sin += it }).enlazar()
        assertTrue(sin.toString(), sin.any { it.contains("Enlace con Termux: no") })
    }
}
