package dev.colmenide.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [36])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.LEGACY)
class ColoresTerminalTest {
    @Test fun test_el_fondo_de_la_vista_sigue_al_tema() {
        val vista = VistaTerminal(org.robolectric.RuntimeEnvironment.getApplication())
        val motor = MotorTerminal(40, 10) {}
        vista.motor = motor
        MotorTerminal.aplicarEsquema(0xFF223344.toInt(), 0xFFEEEEEE.toInt(), 0xFFFFFFFF.toInt(), emptyList())
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0xFF223344.toInt(), (vista.background as android.graphics.drawable.ColorDrawable).color)
        MotorTerminal.aplicarEsquema(0xFFFFF3D1.toInt(), 0xFF22180C.toInt(), 0xFF000000.toInt(), emptyList())
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0xFFFFF3D1.toInt(), (vista.background as android.graphics.drawable.ColorDrawable).color)
    }

    @Test fun test_cambiar_el_tema_recolorea_las_terminales_abiertas() {
        val motor = MotorTerminal(40, 10) {}
        val ansi = List(16) { 0xFF000000.toInt() or (it * 0x101010) }
        MotorTerminal.aplicarEsquema(fondo = 0xFF102030.toInt(), texto = 0xFFEEDDCC.toInt(), cursor = 0xFF00FF00.toInt(), ansi = ansi)
        // Una terminal que ya estaba abierta toma los colores nuevos sin reiniciarse.
        assertEquals(0xFF102030.toInt(), motor.emulador.mColors.mCurrentColors[com.termux.terminal.TextStyle.COLOR_INDEX_BACKGROUND])
        assertEquals(0xFFEEDDCC.toInt(), motor.emulador.mColors.mCurrentColors[com.termux.terminal.TextStyle.COLOR_INDEX_FOREGROUND])
        assertEquals(ansi[1], motor.emulador.mColors.mCurrentColors[1])
        assertEquals(0xFF102030.toInt(), MotorTerminal.colorFondo)
        // Y una terminal nueva también.
        assertEquals(ansi[10], MotorTerminal(40, 10) {}.emulador.mColors.mCurrentColors[10])
    }
}
