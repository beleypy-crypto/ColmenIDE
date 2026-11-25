package dev.colmenide.app.terminal

import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.termux.terminal.KeyHandler
import dev.colmenide.app.teclas.Modificadores
import dev.colmenide.app.teclas.Tecla

/** Convierte teclas y texto (con Ctrl y Alt de la barra) en los bytes que entiende la terminal. */
object TeclasTerminal {
    private const val ESC: Byte = 0x1B

    /** Texto del teclado. Con Ctrl, una sola letra o símbolo se convierte en su carácter de control. */
    fun texto(texto: String, m: Modificadores): ByteArray {
        val normal = texto.replace("\r\n", "\r").replace('\n', '\r')
        val control = if (m.ctrl && normal.length == 1) control(normal[0]) else null
        val cuerpo = control?.let { byteArrayOf(it) } ?: normal.toByteArray(Charsets.UTF_8)
        return if (m.alt) byteArrayOf(ESC) + cuerpo else cuerpo
    }

    /** Bytes de una tecla de la barra, o `null` si no manda nada (Ctrl, Alt, Deshacer…). */
    fun tecla(t: Tecla, m: Modificadores, cursorAplicacion: Boolean, tecladoAplicacion: Boolean = false): ByteArray? {
        val codigo = when (t) {
            is Tecla.Texto -> return texto(t.texto, m)
            Tecla.Tab -> KeyEvent.KEYCODE_TAB
            Tecla.Esc -> KeyEvent.KEYCODE_ESCAPE
            Tecla.Izquierda -> KeyEvent.KEYCODE_DPAD_LEFT
            Tecla.Derecha -> KeyEvent.KEYCODE_DPAD_RIGHT
            Tecla.Arriba -> KeyEvent.KEYCODE_DPAD_UP
            Tecla.Abajo -> KeyEvent.KEYCODE_DPAD_DOWN
            Tecla.Inicio -> KeyEvent.KEYCODE_MOVE_HOME
            Tecla.Fin -> KeyEvent.KEYCODE_MOVE_END
            Tecla.Ctrl, Tecla.Alt, Tecla.Deshacer, Tecla.Rehacer -> return null
        }
        return KeyHandler.getCode(codigo, mascara(m), cursorAplicacion, tecladoAplicacion)?.toByteArray(Charsets.UTF_8)
    }

    /**
     * Teclas muertas de un teclado físico (´ ` ^ ¨ en distribución española): la tecla de acento no
     * escribe nada y se combina con la siguiente (´ + e → é). Devuelve (texto a mandar o `null`,
     * acento pendiente). [combinarMuerta] es `KeyEvent.getDeadChar`.
     */
    fun combinar(unicode: Int, pendiente: Int, combinarMuerta: (Int, Int) -> Int): Pair<String?, Int> {
        if (unicode and KeyCharacterMap.COMBINING_ACCENT != 0) {
            return null to (unicode and KeyCharacterMap.COMBINING_ACCENT_MASK)
        }
        if (!Character.isValidCodePoint(unicode)) return null to 0
        val letra = String(Character.toChars(unicode))
        if (pendiente == 0 || !Character.isValidCodePoint(pendiente)) return letra to 0
        val junto = combinarMuerta(pendiente, unicode)
        return (if (junto != 0) String(Character.toChars(junto)) else String(Character.toChars(pendiente)) + letra) to 0
    }

    fun mascara(m: Modificadores): Int =
        (if (m.ctrl) KeyHandler.KEYMOD_CTRL else 0) or (if (m.alt) KeyHandler.KEYMOD_ALT else 0)

    /** Carácter de control de Ctrl + [c] (como en una terminal de verdad), o `null`. */
    fun control(c: Char): Byte? = when (c) {
        in 'a'..'z' -> (c - 'a' + 1).toByte()
        in 'A'..'Z' -> (c - 'A' + 1).toByte()
        ' ', '@', '2' -> 0
        '[', '3' -> 27
        '\\', '4' -> 28
        ']', '5' -> 29
        '^', '6' -> 30
        '_', '-', '7' -> 31
        '?', '8' -> 127
        else -> null
    }
}
