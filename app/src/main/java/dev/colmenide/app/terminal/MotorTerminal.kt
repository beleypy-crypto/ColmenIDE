package dev.colmenide.app.terminal

import com.termux.terminal.TerminalColors
import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import com.termux.terminal.TextStyle

/** Filas de historial que guarda cada terminal en la app. */
private const val FILAS_HISTORIAL = 5000

/**
 * Emulador de terminal de Termux alimentado con la salida que llega del puente. Lo que el
 * emulador tiene que contestar (p. ej. la posición del cursor) va a [alEnviar].
 * Se usa siempre desde el hilo principal.
 */
class MotorTerminal(columnas: Int, filas: Int, private val alEnviar: (ByteArray) -> Unit) {
    private var columnas = columnas
    private var filas = filas
    private var anchoCelda = 10
    private var altoCelda = 20

    /** Se llama cada vez que cambia la pantalla (para redibujar). */
    var alCambiar: () -> Unit = {}

    /** Al rehacer la pantalla con el historial no se contesta nada: esas preguntas ya se contestaron. */
    private var silencio = false

    private val salida = object : TerminalOutput() {
        override fun write(data: ByteArray, offset: Int, count: Int) {
            if (!silencio) alEnviar(data.copyOfRange(offset, offset + count))
        }
        override fun titleChanged(oldTitle: String?, newTitle: String?) = Unit
        override fun onCopyTextToClipboard(text: String?) = Unit
        override fun onPasteTextFromClipboard() = Unit
        override fun onBell() = Unit
        override fun onColorsChanged() = alCambiar()
    }

    var emulador: TerminalEmulator = nuevo()
        private set

    /**
     * Añade salida. Devuelve `false` si el emulador falló con una secuencia rara: entonces queda en
     * blanco y hay que rehacerlo con el historial del puente.
     */
    fun recibir(datos: ByteArray): Boolean {
        if (datos.isEmpty()) return true
        return try {
            emulador.append(datos, datos.size)
            alCambiar()
            true
        } catch (e: RuntimeException) {
            emulador = nuevo()
            alCambiar()
            false
        }
    }

    /**
     * El texto de la línea que pasa por la fila [fila] de la pantalla (0 = la primera; negativas =
     * historial). Si la línea era más larga que la pantalla y se partió, se junta entera.
     */
    fun linea(fila: Int): String {
        val pantalla = emulador.screen
        val primera = -pantalla.activeTranscriptRows
        if (fila < primera || fila >= filas) return ""
        var inicio = fila
        while (inicio > primera && pantalla.getLineWrap(inicio - 1)) inicio--
        var fin = fila
        while (fin < filas - 1 && pantalla.getLineWrap(fin)) fin++
        return pantalla.getSelectedText(0, inicio, columnas, fin).trimEnd()
    }

    /** Empieza de cero con la salida guardada por el puente (al adjuntar o resincronizar). */
    fun reiniciar(historial: ByteArray) {
        emulador = nuevo()
        silencio = true
        try {
            recibir(historial)
        } finally {
            silencio = false
        }
        alCambiar()
    }

    /** Cambia el tamaño en caracteres; devuelve si cambió (hay que avisar al puente). */
    fun redimensionar(columnas: Int, filas: Int, anchoCelda: Int = this.anchoCelda, altoCelda: Int = this.altoCelda): Boolean {
        this.anchoCelda = anchoCelda
        this.altoCelda = altoCelda
        if (columnas == this.columnas && filas == this.filas) return false
        this.columnas = columnas
        this.filas = filas
        emulador.resize(columnas, filas, anchoCelda, altoCelda)
        alCambiar()
        return true
    }

    /** Todo el texto (historial y pantalla), para copiarlo. */
    fun texto(): String = emulador.screen.transcriptText

    /** Pega texto como lo hace Termux (con «bracketed paste» si el programa lo pidió). */
    fun pegar(texto: String) = emulador.paste(texto)

    private fun nuevo() = TerminalEmulator(salida, columnas, filas, anchoCelda, altoCelda, FILAS_HISTORIAL, ClienteMudo).also {
        it.setCursorStyle()
        it.setCursorBlinkingEnabled(parpadeo)
        it.setCursorBlinkState(true) // si no, el cursor arranca escondido hasta el primer parpadeo
    }

    /** Toca el parpadeo: se llama cada medio segundo desde la vista mientras se ve la terminal. */
    fun parpadear(visible: Boolean) {
        emulador.setCursorBlinkState(visible)
    }

    init {
        synchronized(vivos) { vivos.add(this) }
    }

    private fun actualizarCursor() {
        emulador.setCursorStyle()
        emulador.setCursorBlinkingEnabled(parpadeo)
        emulador.setCursorBlinkState(true)
        alCambiar()
    }

    /** Vuelve a leer los colores del esquema actual (al cambiar de tema con la terminal abierta). */
    private fun actualizarColores() {
        emulador.mColors.reset()
        alCambiar()
    }

    companion object {
        private val vivos: MutableSet<MotorTerminal> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

        // Estado de Compose: el panel de terminales se repinta solo al cambiar de tema.
        private val fondo = androidx.compose.runtime.mutableIntStateOf(0xFF1A1209.toInt())
        private val texto = androidx.compose.runtime.mutableIntStateOf(0xFFFFF3D1.toInt())

        /** Forma del cursor de todas las terminales (la que el emulador pide a [ClienteMudo]). */
        internal var estiloCursor: Int = TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR
            private set

        /** Si el cursor parpadea. */
        var parpadeo: Boolean = true
            private set

        /** Cambia el cursor de todas las terminales, también las abiertas. Se llama desde el hilo principal. */
        fun cambiarCursor(estilo: dev.colmenide.app.EstiloCursor, parpadeo: Boolean) {
            val nuevo = when (estilo) {
                dev.colmenide.app.EstiloCursor.BLOQUE -> TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK
                dev.colmenide.app.EstiloCursor.BARRA -> TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR
                dev.colmenide.app.EstiloCursor.SUBRAYADO -> TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE
            }
            // Sin cambios (p. ej. al girar la pantalla) no se toca nada: se respeta el cursor que pidió un programa.
            if (nuevo == estiloCursor && parpadeo == this.parpadeo) return
            estiloCursor = nuevo
            this.parpadeo = parpadeo
            synchronized(vivos) { vivos.toList() }.forEach { it.actualizarCursor() }
        }

        /** Fondo de las terminales (el del tema). */
        val colorFondo: Int get() = fondo.intValue
        val colorTexto: Int get() = texto.intValue

        init {
            aplicarEsquema(0xFF1A1209.toInt(), 0xFFFFF3D1.toInt(), 0xFFF5A800.toInt(), emptyList())
        }

        /**
         * Pone los colores de las terminales: [fondo], [texto], [cursor] y los 16 [ansi] (vacío = los de
         * Termux). Las terminales ya abiertas los toman al momento. Se llama desde el hilo principal.
         */
        fun aplicarEsquema(fondo: Int, texto: Int, cursor: Int, ansi: List<Int>) {
            val m = TerminalColors.COLOR_SCHEME.mDefaultColors
            ansi.take(16).forEachIndexed { i, c -> m[i] = c }
            m[TextStyle.COLOR_INDEX_BACKGROUND] = fondo
            m[TextStyle.COLOR_INDEX_FOREGROUND] = texto
            m[TextStyle.COLOR_INDEX_CURSOR] = cursor
            this.fondo.intValue = fondo
            this.texto.intValue = texto
            synchronized(vivos) { vivos.toList() }.forEach { it.actualizarColores() }
        }

        /** El fondo con el que arrancan (el de la marca). */
        const val COLOR_FONDO: Int = 0xFF1A1209.toInt()
    }
}

/** El emulador pide un cliente para avisos y registros; aquí no se necesitan. */
private object ClienteMudo : TerminalSessionClient {
    override fun onTextChanged(changedSession: TerminalSession) = Unit
    override fun onTitleChanged(changedSession: TerminalSession) = Unit
    override fun onSessionFinished(finishedSession: TerminalSession) = Unit
    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) = Unit
    override fun onPasteTextFromClipboard(session: TerminalSession?) = Unit
    override fun onBell(session: TerminalSession) = Unit
    override fun onColorsChanged(session: TerminalSession) = Unit
    override fun onTerminalCursorStateChange(state: Boolean) = Unit
    override fun getTerminalCursorStyle(): Int = MotorTerminal.estiloCursor
    override fun logError(tag: String?, message: String?) = Unit
    override fun logWarn(tag: String?, message: String?) = Unit
    override fun logInfo(tag: String?, message: String?) = Unit
    override fun logDebug(tag: String?, message: String?) = Unit
    override fun logVerbose(tag: String?, message: String?) = Unit
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) = Unit
    override fun logStackTrace(tag: String?, e: Exception?) = Unit
}
