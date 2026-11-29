package dev.colmenide.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MotorTerminalTest {
    private val enviado = ByteArrayOutputStream()
    private val motor = MotorTerminal(40, 10) { enviado.write(it) }

    @Test fun test_texto_y_saltos_de_linea() {
        motor.recibir("hola\r\nmundo".toByteArray())
        val texto = motor.texto()
        assertTrue(texto, texto.contains("hola"))
        assertTrue(texto, texto.contains("mundo"))
    }

    @Test fun test_colores_ansi_no_ensucian_el_texto() {
        motor.recibir("\u001b[31mrojo\u001b[0m normal".toByteArray())
        val texto = motor.texto()
        assertTrue(texto, texto.contains("rojo normal"))
        assertFalse(texto, texto.contains("[31m"))
    }

    @Test fun test_utf8_partido_entre_eventos() {
        val bytes = "ñ😀".toByteArray(Charsets.UTF_8)
        motor.recibir(bytes.copyOfRange(0, 1))
        motor.recibir(bytes.copyOfRange(1, 4))
        motor.recibir(bytes.copyOfRange(4, bytes.size))
        assertTrue(motor.texto(), motor.texto().contains("ñ😀"))
    }

    @Test fun test_redimensionar() {
        assertTrue(motor.redimensionar(50, 12))
        assertFalse(motor.redimensionar(50, 12))
        assertEquals(50, motor.emulador.mColumns)
        assertEquals(12, motor.emulador.mRows)
    }

    @Test fun test_reiniciar_con_historial() {
        motor.recibir("viejo".toByteArray())
        motor.reiniciar("nuevo\r\n".toByteArray())
        assertTrue(motor.texto().contains("nuevo"))
        assertFalse(motor.texto().contains("viejo"))
    }

    @Test fun test_respuestas_del_emulador_van_al_puente() {
        motor.recibir("\u001b[6n".toByteArray())
        assertEquals("\u001b[1;1R", enviado.toString(Charsets.UTF_8))
    }

    @Test fun test_avisa_de_cambios() {
        var cambios = 0
        motor.alCambiar = { cambios++ }
        motor.recibir("x".toByteArray())
        assertEquals(1, cambios)
    }

    @Test fun test_reiniciar_no_repite_respuestas() {
        // El historial tiene una pregunta de cursor que ya se contestó: no se vuelve a contestar.
        motor.reiniciar("hola\u001b[6n".toByteArray())
        assertEquals("", enviado.toString(Charsets.UTF_8))
        motor.recibir("\u001b[6n".toByteArray())
        assertTrue(enviado.toString(Charsets.UTF_8).startsWith("\u001b["))
    }

    @Test fun test_secuencia_rara_no_rompe() {
        motor.recibir(ByteArray(4096) { (it % 256).toByte() })
        motor.redimensionar(5, 2)
        motor.recibir("\u001b[999;999H\u001b[?1049h\u001b[r\u001b[1;1r".toByteArray())
        motor.texto()
    }

    @Test fun test_linea_de_una_fila_y_lineas_partidas() {
        motor.recibir("uno\r\ndos\r\n".toByteArray())
        assertEquals("uno", motor.linea(0))
        assertEquals("dos", motor.linea(1))
        val larga = "File \"/data/data/com.termux/files/home/proyectos/demo/main.py\", line 12"
        motor.recibir((larga + "\r\n").toByteArray())
        // 40 columnas: la línea ocupa dos filas; tocar cualquiera de las dos da la línea entera.
        assertEquals(larga, motor.linea(2))
        assertEquals(larga, motor.linea(3))
        assertEquals("", motor.linea(99))
    }
}
