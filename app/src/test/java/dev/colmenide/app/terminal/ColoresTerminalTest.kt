package dev.colmenide.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Test

class ColoresTerminalTest {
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
