package dev.colmenide.app.teclas

/** Teclas de la barra que va encima del teclado del teléfono (editor y terminal). */
sealed interface Tecla {
    data class Texto(val texto: String) : Tecla
    data object Tab : Tecla
    data object Esc : Tecla
    data object Ctrl : Tecla
    data object Alt : Tecla
    data object Izquierda : Tecla
    data object Derecha : Tecla
    data object Arriba : Tecla
    data object Abajo : Tecla
    data object Inicio : Tecla
    data object Fin : Tecla
    data object Deshacer : Tecla
    data object Rehacer : Tecla
}

/** Ctrl y Alt de la barra: se encienden con un toque y se apagan tras la siguiente tecla. */
data class Modificadores(val ctrl: Boolean = false, val alt: Boolean = false) {
    val activo: Boolean get() = ctrl || alt

    /** Estado después de pulsar [tecla]: Ctrl y Alt se alternan; cualquier otra los apaga. */
    fun pulsar(tecla: Tecla): Modificadores = when (tecla) {
        Tecla.Ctrl -> copy(ctrl = !ctrl)
        Tecla.Alt -> copy(alt = !alt)
        else -> Modificadores()
    }
}

/** Acciones del editor con Ctrl + letra. */
enum class Atajo { DESHACER, REHACER, GUARDAR, BUSCAR, SELECCIONAR_TODO, COPIAR, CORTAR, PEGAR }

/** Atajo de Ctrl + [caracter] en el editor (`Z` mayúscula = Ctrl+Mayús+Z), o `null`. */
fun atajoEditor(caracter: Char): Atajo? = when (caracter) {
    'z' -> Atajo.DESHACER
    'Z', 'y', 'Y' -> Atajo.REHACER
    's', 'S' -> Atajo.GUARDAR
    'f', 'F' -> Atajo.BUSCAR
    'a', 'A' -> Atajo.SELECCIONAR_TODO
    'c', 'C' -> Atajo.COPIAR
    'x', 'X' -> Atajo.CORTAR
    'v', 'V' -> Atajo.PEGAR
    else -> null
}

data class TeclaBarra(val etiqueta: String, val tecla: Tecla, val descripcion: String)

/** Orden de la barra: primero lo que más se usa al programar en el teléfono. */
val TECLAS_BARRA: List<TeclaBarra> = buildList {
    add(TeclaBarra("Tab", Tecla.Tab, "Tabulador"))
    add(TeclaBarra("Esc", Tecla.Esc, "Escape"))
    add(TeclaBarra("Ctrl", Tecla.Ctrl, "Control"))
    add(TeclaBarra("Alt", Tecla.Alt, "Alt"))
    add(TeclaBarra("←", Tecla.Izquierda, "Izquierda"))
    add(TeclaBarra("→", Tecla.Derecha, "Derecha"))
    add(TeclaBarra("↑", Tecla.Arriba, "Arriba"))
    add(TeclaBarra("↓", Tecla.Abajo, "Abajo"))
    listOf("{", "}", "(", ")", "[", "]", "<", ">", ";", ":", "\"", "'", "=", "/", "\\", "|", "_", "-")
        .forEach { add(TeclaBarra(it, Tecla.Texto(it), it)) }
    add(TeclaBarra("Inicio", Tecla.Inicio, "Inicio de la línea"))
    add(TeclaBarra("Fin", Tecla.Fin, "Final de la línea"))
    add(TeclaBarra("↶", Tecla.Deshacer, "Deshacer"))
    add(TeclaBarra("↷", Tecla.Rehacer, "Rehacer"))
}
