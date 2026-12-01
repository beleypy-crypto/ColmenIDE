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

    /** Al pellizcar: el tamaño de letra nuevo en sp (para guardarlo en los ajustes). */
    var alPellizcar: (Float) -> Unit = {}

    /** `true` mientras se mira el historial (no se ve lo último): la pantalla enseña «Ir al final». */
    var alCambiarHistorial: (Boolean) -> Unit = {}
    private var enHistorialAvisado = false

    /** Margen a izquierda y derecha para que el texto no vaya pegado al borde. */
    private val margen = (8 * resources.displayMetrics.density).toInt()

    var motor: MotorTerminal? = null
        set(valor) {
            field?.alCambiar = {}
            field = valor
            valor?.alCambiar = alCambiarMotor
            filaSuperior = 0
            avisarHistorial()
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

    private fun avisarHistorial() {
        val ahora = filaSuperior < 0
        if (ahora != enHistorialAvisado) {
            enHistorialAvisado = ahora
            alCambiarHistorial(ahora)
        }
    }

    /** Vuelve a lo último que escribió la terminal. */
    fun irAlFinal() {
        filaSuperior = 0
        desplazamientoAcumulado = 0f
        avisarHistorial()
        invalidate()
    }

    // Pellizcar con dos dedos cambia el tamaño de la letra (mientras dura, no se desplaza el historial).
    private var pellizcando = false
    private var tamanoAlEmpezar = 14f
    private var factorAcumulado = 1f
    private val pellizco: android.view.ScaleGestureDetector = android.view.ScaleGestureDetector(context, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: android.view.ScaleGestureDetector): Boolean {
            pellizcando = true
            tamanoAlEmpezar = tamanoSp
            factorAcumulado = 1f
            return true
        }

        override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
            factorAcumulado *= detector.scaleFactor
            val nuevo = tamanoTrasPellizco(tamanoAlEmpezar, factorAcumulado)
            if (nuevo != tamanoSp) tamanoLetra(nuevo)
            return true
        }

        override fun onScaleEnd(detector: android.view.ScaleGestureDetector) {
            pellizcando = false
            if (tamanoSp != tamanoAlEmpezar) alPellizcar(tamanoSp)
        }
    }).apply {
        // Como Termux: tocar dos veces y arrastrar no hace zoom (se confundía con desplazar tras abrir el teclado).
        isQuickScaleEnabled = false
    }

    // Parpadeo del cursor: medio segundo encendido y medio apagado, solo mientras la vista está en pantalla.
    private var cursorVisible = true
    private val parpadeo = object : Runnable {
        override fun run() {
            val m = motor
            // Sin redibujar para nada: ni con el cursor escondido por el programa ni mirando el historial.
            if (m != null && MotorTerminal.parpadeo && m.emulador.isCursorEnabled && filaSuperior == 0) {
                cursorVisible = !cursorVisible
                m.parpadear(cursorVisible)
                invalidate()
            }
            postDelayed(this, 530)
        }
    }

    private fun arrancarParpadeo() {
        removeCallbacks(parpadeo)
        postDelayed(parpadeo, 530)
    }

    private var tipografia: Typeface = Typeface.MONOSPACE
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
            if (pellizcando || e2.pointerCount > 1) return true
            desplazamientoAcumulado += distanceY
            val alto = renderizador.fontLineSpacing.toFloat()
            val filas = (desplazamientoAcumulado / alto).toInt()
            if (filas != 0) {
                desplazamientoAcumulado -= filas * alto
                val minimo = -m.emulador.screen.activeTranscriptRows
                filaSuperior = (filaSuperior + filas).coerceIn(minimo, 0)
                avisarHistorial()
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

    /** La letra de la terminal (la del sistema o una de las que lleva la app). */
    fun tipografia(t: Typeface) {
        if (t === tipografia) return
        tipografia = t
        renderizador = TerminalRenderer(tamanoPx, tipografia)
        ascensoYEspacio = calcularAscenso(tamanoPx)
        ajustarTamano()
        invalidate()
    }

    /** Tamaño de letra actual en sp. */
    val tamanoActual: Float get() = tamanoSp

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
        avisarHistorial()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        pellizco.onTouchEvent(event)
        if (pellizcando || pellizco.isInProgress) return true
        return gestos.onTouchEvent(event) || super.onTouchEvent(event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        ajustarTamano()
    }

    override fun onDraw(canvas: Canvas) {
        val m = motor ?: return
        val antes = filaSuperior
        filaSuperior = filaSuperior.coerceAtLeast(-m.emulador.screen.activeTranscriptRows)
        // El historial se vació (p. ej. con «clear»): se avisa fuera del dibujo.
        if (antes != filaSuperior) post { avisarHistorial() }
        canvas.save()
        canvas.translate(margen.toFloat(), 0f)
        renderizador.render(m.emulador, canvas, filaSuperior, -1, -1, -1, -1)
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // El motor vive en el ViewModel: que no siga apuntando a esta vista (y a su Activity).
        motor?.alCambiar = {}
        removeCallbacks(parpadeo)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        motor?.alCambiar = alCambiarMotor
        if (windowVisibility == VISIBLE) arrancarParpadeo()
    }

    // El parpadeo solo corre con la vista a la vista (no con la app en segundo plano).
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && isAttachedToWindow) arrancarParpadeo() else removeCallbacks(parpadeo)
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
        avisarHistorial()
        // Al escribir, el cursor se ve siempre (el parpadeo vuelve a empezar).
        cursorVisible = true
        motor?.parpadear(true)
        if (windowVisibility == VISIBLE) arrancarParpadeo()
        alEscribir(datos)
    }

    private fun ajustarTamano() {
        val m = motor ?: return
        if (width <= 0 || height <= 0) return
        // Sin medidas de la letra todavía (o en pruebas sin gráficos reales) no se puede calcular.
        if (renderizador.fontWidth <= 0f || renderizador.fontLineSpacing <= 0) return
        val (columnas, filas) = rejillaTerminal(width, height, margen, renderizador.fontWidth, renderizador.fontLineSpacing, ascensoYEspacio)
        if (m.redimensionar(columnas, filas, renderizador.fontWidth.toInt().coerceAtLeast(1), renderizador.fontLineSpacing)) {
            alRedimensionar(columnas, filas)
        }
    }

    /** Lo mismo que calcula el renderizador de Termux: interlineado + ascenso (negativo). */
    private fun calcularAscenso(px: Int): Int {
        val pintura = Paint().apply {
            typeface = tipografia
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
