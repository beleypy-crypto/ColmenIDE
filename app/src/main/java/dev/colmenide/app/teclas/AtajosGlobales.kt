package dev.colmenide.app.teclas

import android.view.KeyEvent

/** Atajos de un teclado físico en el espacio de trabajo (como en VS Code). */
enum class AtajoGlobal {
    GUARDAR, ABRIR_RAPIDO, BUSCAR, BUSCAR_PROYECTO, SIMBOLOS, CERRAR_PESTANA,
    SIGUIENTE_PESTANA, ANTERIOR_PESTANA, DEFINICION, USOS, RENOMBRAR, SIMBOLOS_PROYECTO, COMENTAR, EJECUTAR, TERMINAL,
}

/**
 * Qué atajo es la tecla [codigo] con esos modificadores, o `null`. Con el foco en la terminal
 * ([enTerminal]) Ctrl+letra es de bash (Ctrl+W borra una palabra, Ctrl+P es el historial…):
 * allí solo valen los atajos con Mayús, las teclas F y Ctrl+`.
 */
fun atajoGlobal(codigo: Int, ctrl: Boolean, mayus: Boolean, alt: Boolean, enTerminal: Boolean, caracter: Char? = null): AtajoGlobal? {
    if (alt) return null
    // «/» se mira por el carácter: en el teclado español es Mayús+7, no la tecla de «/» inglesa.
    if (ctrl && (caracter == '/' || codigo == KeyEvent.KEYCODE_NUMPAD_DIVIDE)) return if (enTerminal) null else AtajoGlobal.COMENTAR
    val atajo = when {
        !ctrl && !mayus && codigo == KeyEvent.KEYCODE_F12 -> AtajoGlobal.DEFINICION
        !ctrl && mayus && codigo == KeyEvent.KEYCODE_F12 -> AtajoGlobal.USOS
        !ctrl && !mayus && codigo == KeyEvent.KEYCODE_F2 -> AtajoGlobal.RENOMBRAR
        !ctrl && !mayus && codigo == KeyEvent.KEYCODE_F5 -> AtajoGlobal.EJECUTAR
        !ctrl -> null
        mayus -> when (codigo) {
            KeyEvent.KEYCODE_F -> AtajoGlobal.BUSCAR_PROYECTO
            KeyEvent.KEYCODE_O -> AtajoGlobal.SIMBOLOS
            KeyEvent.KEYCODE_TAB -> AtajoGlobal.ANTERIOR_PESTANA
            else -> null
        }
        else -> when (codigo) {
            KeyEvent.KEYCODE_S -> AtajoGlobal.GUARDAR
            KeyEvent.KEYCODE_P -> AtajoGlobal.ABRIR_RAPIDO
            KeyEvent.KEYCODE_F -> AtajoGlobal.BUSCAR
            KeyEvent.KEYCODE_W -> AtajoGlobal.CERRAR_PESTANA
            KeyEvent.KEYCODE_TAB -> AtajoGlobal.SIGUIENTE_PESTANA
            KeyEvent.KEYCODE_T -> AtajoGlobal.SIMBOLOS_PROYECTO
            KeyEvent.KEYCODE_SLASH -> AtajoGlobal.COMENTAR
            KeyEvent.KEYCODE_ENTER -> AtajoGlobal.EJECUTAR
            KeyEvent.KEYCODE_GRAVE -> AtajoGlobal.TERMINAL
            else -> null
        }
    }
    if (atajo != null && enTerminal && ctrl && !mayus && atajo != AtajoGlobal.TERMINAL) return null
    // F2 y Mayús+F12 son de programas como mc o htop: en la terminal siguen su camino.
    if (enTerminal && (atajo == AtajoGlobal.RENOMBRAR || atajo == AtajoGlobal.USOS)) return null
    return atajo
}

/** Quién atiende los atajos ahora (la pantalla del espacio lo pone y lo quita). */
object ReceptorAtajos {
    @Volatile var receptor: ((AtajoGlobal) -> Boolean)? = null
}

/**
 * Reglas del despacho de atajos en la Activity: el atajo se atiende una vez al pulsar (mantener
 * la tecla no lo repite) y su «soltar» no llega a la vista. Lo que nadie atiende sigue su camino.
 */
class DespachoAtajos {
    private val pulsadas = mutableSetOf<Int>()

    /** `true` si la pulsación se consumió. */
    fun pulsar(codigo: Int, repeticion: Int, atajo: AtajoGlobal?, receptor: ((AtajoGlobal) -> Boolean)?): Boolean {
        if (repeticion > 0) return codigo in pulsadas
        // Una pulsación nueva: si el «soltar» anterior se lo quedó un diálogo, la marca ya no vale.
        pulsadas.remove(codigo)
        if (atajo == null || receptor == null || !receptor(atajo)) return false
        pulsadas += codigo
        return true
    }

    /** `true` si el «soltar» era de un atajo (y hay que tragárselo). */
    fun soltar(codigo: Int): Boolean = pulsadas.remove(codigo)
}
