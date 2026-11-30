package dev.colmenide.app.ui

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// Colores como enteros ARGB (0xAARRGGBB): así la lógica se prueba sin Android ni Compose.

/** `#RGB`, `#RRGGBB` o `#RRGGBBAA` (como los de VS Code) → ARGB; `null` si no es un color. */
internal fun leerColor(texto: String?): Int? {
    val t = texto?.trim()?.removePrefix("#") ?: return null
    if (t.isEmpty() || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return when (t.length) {
        3 -> {
            val r = t.substring(0, 1).repeat(2).toInt(16)
            val g = t.substring(1, 2).repeat(2).toInt(16)
            val b = t.substring(2, 3).repeat(2).toInt(16)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        6 -> (0xFF000000L or t.toLong(16)).toInt()
        8 -> {
            val v = t.toLong(16)
            val rgb = (v shr 8).toInt() and 0xFFFFFF
            ((v and 0xFF).toInt() shl 24) or rgb
        }
        else -> null
    }
}

private fun canal(c: Int, desplazamiento: Int) = (c shr desplazamiento) and 0xFF
private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

/** Pone [c] (con su alfa) encima de [fondo]; el resultado es opaco. */
internal fun sobre(c: Int, fondo: Int): Int {
    val a = canal(c, 24) / 255.0
    if (a >= 1.0) return c or (0xFF shl 24)
    fun mezcla(d: Int) = (canal(c, d) * a + canal(fondo, d) * (1 - a)).roundToInt()
    return argb(0xFF, mezcla(16), mezcla(8), mezcla(0))
}

/** Luminancia relativa (0 negro … 1 blanco) según WCAG. */
internal fun luminancia(c: Int): Double {
    fun lineal(d: Int): Double {
        val v = canal(c, d) / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * lineal(16) + 0.7152 * lineal(8) + 0.0722 * lineal(0)
}

/** Relación de contraste entre dos colores (de 1 a 21). */
internal fun contraste(a: Int, b: Int): Double {
    val la = luminancia(a)
    val lb = luminancia(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

/** Mezcla [a] con [b]: 0 = a, 1 = b. */
internal fun mezclar(a: Int, b: Int, t: Double): Int {
    fun m(d: Int) = (canal(a, d) * (1 - t) + canal(b, d) * t).roundToInt()
    return argb(0xFF, m(16), m(8), m(0))
}

private const val BLANCO = 0xFFFFFFFF.toInt()
private const val NEGRO = 0xFF000000.toInt()

/** Acerca [c] al blanco (fondo oscuro) o al negro (fondo claro) hasta tener al menos [minimo] de contraste con [fondo]. */
internal fun ajustarContraste(c: Int, fondo: Int, minimo: Double): Int {
    val opaco = c or (0xFF shl 24)
    if (contraste(opaco, fondo) >= minimo) return opaco
    val extremo = if (luminancia(fondo) < 0.5) BLANCO else NEGRO
    var t = 0.05
    while (t <= 1.0) {
        val m = mezclar(opaco, extremo, t)
        if (contraste(m, fondo) >= minimo) return m
        t += 0.05
    }
    return extremo
}

/** Negro o blanco, el que más se lee sobre [fondo]. */
internal fun textoSobre(fondo: Int): Int = if (contraste(NEGRO, fondo) >= contraste(BLANCO, fondo)) NEGRO else BLANCO

/** Los colores de un tema ya corregidos para que se lean (todos ARGB opacos). */
data class EsquemaColores(
    val oscuro: Boolean,
    val fondo: Int,
    val texto: Int,
    val superficie: Int,
    val textoSuperficie: Int,
    val variante: Int,
    val textoVariante: Int,
    /** Color de los botones y lo marcado. */
    val acento: Int,
    val sobreAcento: Int,
    /** El acento como color de texto (títulos). */
    val acentoTexto: Int,
    val secundario: Int,
    val terciario: Int,
    val exito: Int,
    val error: Int,
    val terminalFondo: Int,
    val terminalTexto: Int,
    val terminalCursor: Int,
    /** Los 16 colores ANSI. */
    val ansi: List<Int>,
)

private val ANSI_OSCURO = listOf(
    0x000000, 0xCD3131, 0x0DBC79, 0xE5E510, 0x2472C8, 0xBC3FBC, 0x11A8CD, 0xE5E5E5,
    0x666666, 0xF14C4C, 0x23D18B, 0xF5F543, 0x3B8EEA, 0xD670D6, 0x29B8DB, 0xFFFFFF,
)
private val ANSI_CLARO = listOf(
    0x000000, 0xCD3131, 0x00BC00, 0x949800, 0x0451A5, 0xBC05BC, 0x0598BC, 0x555555,
    0x666666, 0xCD3131, 0x14CE14, 0xB5BA00, 0x0451A5, 0xBC05BC, 0x0598BC, 0xA5A5A5,
)
private val NOMBRES_ANSI = listOf(
    "Black", "Red", "Green", "Yellow", "Blue", "Magenta", "Cyan", "White",
    "BrightBlack", "BrightRed", "BrightGreen", "BrightYellow", "BrightBlue", "BrightMagenta", "BrightCyan", "BrightWhite",
)

/**
 * Saca los colores de la interfaz, del editor y de la terminal de los `colors` de un tema de VS Code
 * ([colores]) y los corrige: lo que falte se completa y lo que no se lea se acerca al blanco o al negro.
 */
fun esquemaDe(colores: Map<String, String>, oscuro: Boolean): EsquemaColores {
    val fondo = sobre(leerColor(colores["editor.background"]) ?: if (oscuro) 0xFF1E1E1E.toInt() else 0xFFFFFFFF.toInt(), if (oscuro) NEGRO else BLANCO)
    fun color(vararg claves: String): Int? = claves.firstNotNullOfOrNull { k -> leerColor(colores[k])?.let { sobre(it, fondo) } }

    val texto = ajustarContraste(color("editor.foreground") ?: if (oscuro) 0xFFD4D4D4.toInt() else 0xFF333333.toInt(), fondo, 4.5)
    val superficie = color("sideBar.background", "activityBar.background", "editorWidget.background") ?: mezclar(fondo, texto, 0.05)
    val variante = color("tab.inactiveBackground", "editorWidget.background", "input.background") ?: mezclar(fondo, texto, 0.10)
    val acento = ajustarContraste(
        color("button.background", "focusBorder", "textLink.foreground") ?: if (oscuro) 0xFF0E639C.toInt() else 0xFF007ACC.toInt(),
        fondo,
        3.0,
    )
    val ansiBase = if (oscuro) ANSI_OSCURO else ANSI_CLARO
    val terminalFondo = color("terminal.background") ?: fondo
    val terminalTexto = ajustarContraste(color("terminal.foreground") ?: texto, terminalFondo, 4.5)
    val ansi = NOMBRES_ANSI.mapIndexed { i, n ->
        ajustarContraste(color("terminal.ansi$n") ?: (ansiBase[i] or (0xFF shl 24)), terminalFondo, 3.0)
    }
    return EsquemaColores(
        oscuro = oscuro,
        fondo = fondo,
        texto = texto,
        superficie = superficie,
        textoSuperficie = ajustarContraste(texto, superficie, 4.5),
        variante = variante,
        textoVariante = ajustarContraste(texto, variante, 4.5),
        acento = acento,
        sobreAcento = textoSobre(acento),
        acentoTexto = ajustarContraste(acento, fondo, 4.5),
        secundario = ajustarContraste(color("textLink.foreground", "terminal.ansiYellow") ?: acento, fondo, 4.5),
        terciario = ajustarContraste(color("terminal.ansiYellow", "terminal.ansiMagenta") ?: acento, fondo, 4.5),
        exito = ajustarContraste(color("terminal.ansiGreen") ?: (ansiBase[2] or (0xFF shl 24)), fondo, 4.5),
        error = ajustarContraste(color("errorForeground", "editorError.foreground", "terminal.ansiRed") ?: (ansiBase[1] or (0xFF shl 24)), fondo, 4.5),
        terminalFondo = terminalFondo,
        terminalTexto = terminalTexto,
        terminalCursor = ajustarContraste(color("editorCursor.foreground") ?: acento, terminalFondo, 3.0),
        ansi = ansi,
    )
}
