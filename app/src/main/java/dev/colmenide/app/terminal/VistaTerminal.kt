package dev.colmenide.app.terminal

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.termux.terminal.KeyHandler
import com.termux.view.TerminalRenderer
import dev.colmenide.app.teclas.Modificadores
import dev.colmenide.app.teclas.Tecla
import kotlin.math.ceil
import kotlin.math.max

/**
 * Vista de una terminal del puente: dibuja el [MotorTerminal] con el renderizador de Termux y
 * manda lo que se teclea a [alEscribir]. Arrastrar en vertical recorre el historial.
 */
@SuppressLint("ViewConstructor")
class VistaTerminal(context: Context) : View(context) {
    var alEscribir: (ByteArray) -> Unit = {}
    var alRedimensionar: (columnas: Int, filas: Int) -> Unit = { _, _ -> }
    /** Ctrl y Alt encendidos en la barra de teclas (se apagan con [alConsumirModificadores]). */
    var modificadores: () -> Modificadores = { Modificadores() }
    var alConsumirModificadores: () -> Unit = {}
    /**
     * Al tocar una línea de la terminal recibe su texto; si devuelve `true` (era un error con
     * archivo y línea y se va a abrir), el toque no abre el teclado.
     */
    var alTocarLinea: ((String) -> Boolean)? = null

    var motor: MotorTerminal? = null
        set(valor) {
            field?.alCambiar = {}
            field = valor
            valor?.alCambiar = alCambiarMotor
            filaSuperior = 0
            ajustarTamano()
            invalidate()
        }

    /** El fondo que ve el renderizador de Termux es el de la vista: se pone al cambiar de tema. */
    private var fondoPuesto = 0
    private fun ponerFondo() {
        val f = MotorTerminal.colorFondo
        if (f != fondoPuesto) {
            fondoPuesto = f
            setBackgroundColor(f)
        }
    }

    private val alCambiarMotor: () -> Unit = {
        ponerFondo()
        postInvalidate()
    }

    private var tamanoSp = 14f
    private var tamanoPx = sp(14f)
    private var renderizador = TerminalRenderer(tamanoPx, Typeface.MONOSPACE)
    private var ascensoYEspacio = calcularAscenso(tamanoPx)

    /** Acento de una tecla muerta esperando a la siguiente letra. */
    private var acentoPendiente = 0

    /** 0 = abajo del todo; negativo = mirando el historial. */
    private var filaSuperior = 0
    private var desplazamientoAcumulado = 0f

    private val gestos = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val m = motor
            val fila = filaTocada(e.y, renderizador.fontLineSpacing, filaSuperior)
            if (m != null && fila != null) {
                val texto = m.linea(fila)
                if (texto.isNotBlank() && alTocarLinea?.invoke(texto) == true) return true
            }
            requestFocus()
            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this@VistaTerminal, 0)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            val m = motor ?: return false
            desplazamientoAcumulado += distanceY
            val alto = renderizador.fontLineSpacing.toFloat()
            val filas = (desplazamientoAcumulado / alto).toInt()
            if (filas != 0) {
                desplazamientoAcumulado -= filas * alto
                val minimo = -m.emulador.screen.activeTranscriptRows
                filaSuperior = (filaSuperior + filas).coerceIn(minimo, 0)
                invalidate()
            }
            return true
        }
    })

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        ponerFondo()
    }

    private var tipografia: Typeface = Typeface.MONOSPACE

    /** La letra de la terminal (la del sistema o Fira Code). */
    fun tipografia(t: Typeface) {
        if (t === tipografia) return
        tipografia = t
        renderizador = TerminalRenderer(tamanoPx, tipografia)
        ascensoYEspacio = calcularAscenso(tamanoPx)
        ajustarTamano()
        invalidate()
    }

    fun tamanoLetra(sp: Float) {
        if (sp == tamanoSp) return
        tamanoSp = sp
        tamanoPx = sp(sp)
        renderizador = TerminalRenderer(tamanoPx, tipografia)
        ascensoYEspacio = calcularAscenso(tamanoPx)
        ajustarTamano()
        invalidate()
    }

    /** Una tecla de la barra (flechas, Tab, Esc, símbolos) con los modificadores activos. */
    fun teclaBarra(t: Tecla) {
        val m = motor ?: return
        val mods = modificadores()
        if (mods.activo) alConsumirModificadores()
        TeclasTerminal.tecla(t, mods, m.emulador.isCursorKeysApplicationMode, m.emulador.isKeypadApplicationMode)?.let(::enviar)
    }

    fun pegar(texto: String) {
        motor?.pegar(texto)
        filaSuperior = 0
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean = gestos.onTouchEvent(event) || super.onTouchEvent(event)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        ajustarTamano()
    }

    override fun onDraw(canvas: Canvas) {
        val m = motor ?: return
        filaSuperior = filaSuperior.coerceAtLeast(-m.emulador.screen.activeTranscriptRows)
        renderizador.render(m.emulador, canvas, filaSuperior, -1, -1, -1, -1)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // El motor vive en el ViewModel: que no siga apuntando a esta vista (y a su Activity).
        motor?.alCambiar = {}
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        motor?.alCambiar = alCambiarMotor
    }

    override fun onCheckIsTextEditor() = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        // Como Termux: sin sugerencias ni autocorrección, y sin pantalla completa en horizontal.
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        return Entrada()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val m = motor ?: return super.onKeyDown(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_BACK) return super.onKeyDown(keyCode, event)
        val barra = modificadores()
        if (barra.activo) alConsumirModificadores()
        when (keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> enviar(TeclasTerminal.texto("\r", Modificadores(alt = barra.alt || event.isAltPressed)))
            KeyEvent.KEYCODE_DEL -> enviar(if (barra.alt || event.isAltPressed) byteArrayOf(0x1B, 0x7F) else byteArrayOf(0x7F))
            else -> {
                var mascara = TeclasTerminal.mascara(barra)
                if (event.isCtrlPressed) mascara = mascara or KeyHandler.KEYMOD_CTRL
                if (event.isAltPressed) mascara = mascara or KeyHandler.KEYMOD_ALT
                if (event.isShiftPressed) mascara = mascara or KeyHandler.KEYMOD_SHIFT
                val codigo = KeyHandler.getCode(keyCode, mascara, m.emulador.isCursorKeysApplicationMode, m.emulador.isKeypadApplicationMode)
                if (codigo != null) {
                    enviar(codigo.toByteArray(Charsets.UTF_8))
                } else {
                    val unicode = event.getUnicodeChar(event.metaState and (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_MASK).inv())
                    if (unicode == 0) return super.onKeyDown(keyCode, event)
                    val (texto, pendiente) = TeclasTerminal.combinar(unicode, acentoPendiente) { a, c -> KeyEvent.getDeadChar(a, c) }
                    acentoPendiente = pendiente
                    val mods = Modificadores(ctrl = barra.ctrl || event.isCtrlPressed, alt = barra.alt || event.isAltPressed)
                    if (texto != null) enviar(TeclasTerminal.texto(texto, mods))
                }
            }
        }
        return true
    }

    private fun enviarTexto(texto: CharSequence) {
        if (texto.isEmpty()) return
        val mods = modificadores()
        if (mods.activo) alConsumirModificadores()
        enviar(TeclasTerminal.texto(texto.toString(), mods))
    }

    private fun enviar(datos: ByteArray) {
        filaSuperior = 0
        alEscribir(datos)
    }

    private fun ajustarTamano() {
        val m = motor ?: return
        if (width <= 0 || height <= 0) return
        // Sin medidas de la letra todavía (o en pruebas sin gráficos reales) no se puede calcular.
        if (renderizador.fontWidth <= 0f || renderizador.fontLineSpacing <= 0) return
        val columnas = max(4, (width / renderizador.fontWidth).toInt())
        val filas = max(4, (height - ascensoYEspacio) / renderizador.fontLineSpacing)
        if (m.redimensionar(columnas, filas, renderizador.fontWidth.toInt().coerceAtLeast(1), renderizador.fontLineSpacing)) {
            alRedimensionar(columnas, filas)
        }
    }

    /** Lo mismo que calcula el renderizador de Termux: interlineado + ascenso (negativo). */
    private fun calcularAscenso(px: Int): Int {
        val pintura = Paint().apply {
            typeface = Typeface.MONOSPACE
            textSize = px.toFloat()
        }
        return ceil(pintura.fontSpacing).toInt() + ceil(pintura.ascent()).toInt()
    }

    private fun sp(valor: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, valor, resources.displayMetrics).toInt().coerceAtLeast(6)

    /** Conexión con el teclado: todo lo escrito se manda al momento y el campo se vacía. */
    private inner class Entrada : BaseInputConnection(this@VistaTerminal, true) {
        override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
            super.commitText(text, newCursorPosition)
            vaciar()
            return true
        }

        override fun finishComposingText(): Boolean {
            super.finishComposingText()
            vaciar()
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            // El Teclado Samsung con corrección puede pedir borrar varios caracteres de golpe.
            repeat(beforeLength.coerceAtLeast(0)) { enviar(byteArrayOf(0x7F)) }
            return super.deleteSurroundingText(beforeLength, afterLength)
        }

        private fun vaciar() {
            val editable = editable ?: return
            enviarTexto(editable.toString())
            editable.clear()
        }
    }
}
