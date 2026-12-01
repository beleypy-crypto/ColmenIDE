package dev.colmenide.app.terminal

import com.termux.terminal.TerminalEmulator
import dev.colmenide.app.EstiloCursor
import org.junit.Assert.assertEquals
import org.junit.Test

class AspectoTerminalTest {
    @Test fun test_pellizcar_cambia_el_tamano_en_medios_puntos_y_con_limites() {
        assertEquals(14f, tamanoTrasPellizco(14f, 1.01f)) // un pellizco mínimo no cambia nada
        assertEquals(17.5f, tamanoTrasPellizco(14f, 1.25f))
        assertEquals(10f, tamanoTrasPellizco(14f, 0.7f))
        assertEquals(dev.colmenide.app.Ajustes.MINIMO_TERMINAL, tamanoTrasPellizco(9f, 0.1f))
        assertEquals(dev.colmenide.app.Ajustes.MAXIMO, tamanoTrasPellizco(20f, 5f))
    }

    @Test fun test_el_margen_resta_columnas() {
        // 400 px de ancho, 10 px por letra: sin margen 40 columnas; con 8 px a cada lado, 38.
        assertEquals(40 to 10, rejillaTerminal(400, 230, 0, 10f, 20, 20))
        assertEquals(38 to 10, rejillaTerminal(400, 230, 8, 10f, 20, 20))
        assertEquals(4 to 4, rejillaTerminal(10, 10, 8, 10f, 20, 20)) // nunca menos de 4×4
    }

    @Test fun test_estado_de_cada_pestana() {
        fun p(viva: Boolean, codigo: Int?) = PestanaTerminal("x", TipoSesion.PROCESO, "▶ python", viva, codigo)
        assertEquals(EstadoPestana.EN_MARCHA, estadoDe(p(true, null)))
        assertEquals(EstadoPestana.BIEN, estadoDe(p(false, 0)))
        assertEquals(EstadoPestana.ERROR, estadoDe(p(false, 1)))
        assertEquals(EstadoPestana.ERROR, estadoDe(p(false, null)))
    }

    @Test fun test_el_estilo_del_cursor_llega_al_emulador() {
        val m = MotorTerminal(20, 5) {}
        try {
            MotorTerminal.cambiarCursor(EstiloCursor.SUBRAYADO, parpadeo = false)
            assertEquals(TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE, m.emulador.cursorStyle)
            MotorTerminal.cambiarCursor(EstiloCursor.BARRA, parpadeo = true)
            assertEquals(TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR, m.emulador.cursorStyle)
            // Un emulador nuevo (al rehacer la pantalla) también lo toma.
            m.reiniciar(ByteArray(0))
            assertEquals(TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR, m.emulador.cursorStyle)
        } finally {
            MotorTerminal.cambiarCursor(EstiloCursor.BARRA, parpadeo = true)
        }
    }

    @Test fun test_un_emulador_nuevo_ensena_el_cursor_desde_el_principio() {
        MotorTerminal.cambiarCursor(EstiloCursor.BARRA, parpadeo = true)
        val m = MotorTerminal(20, 5) {}
        assertEquals(true, m.emulador.shouldCursorBeVisible())
        m.reiniciar(ByteArray(0))
        assertEquals(true, m.emulador.shouldCursorBeVisible())
    }

    @Test fun test_volver_a_poner_el_mismo_cursor_no_pisa_el_que_pidio_un_programa() {
        MotorTerminal.cambiarCursor(EstiloCursor.BARRA, parpadeo = true)
        val m = MotorTerminal(20, 5) {}
        m.recibir("\u001b[4 q".toByteArray()) // DECSCUSR 4: subrayado (lo hace vim, por ejemplo)
        assertEquals(TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE, m.emulador.cursorStyle)
        MotorTerminal.cambiarCursor(EstiloCursor.BARRA, parpadeo = true) // p. ej. al girar la pantalla
        assertEquals(TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE, m.emulador.cursorStyle)
    }
}
