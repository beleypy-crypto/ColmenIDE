package dev.colmenide.app.terminal

import dev.colmenide.app.Ajustes
import kotlin.math.max
import kotlin.math.roundToInt

/** El tamaño de letra tras pellizcar con un factor de [factor] (en medios puntos, dentro de los límites). */
fun tamanoTrasPellizco(actual: Float, factor: Float): Float =
    ((actual * factor).coerceIn(Ajustes.MINIMO_TERMINAL, Ajustes.MAXIMO) * 2).roundToInt() / 2f

/**
 * Columnas y filas que caben en [anchoPx]×[altoPx] dejando [margenPx] a cada lado. Nunca menos de 4×4,
 * para que el programa de la terminal no reciba un tamaño absurdo.
 */
fun rejillaTerminal(anchoPx: Int, altoPx: Int, margenPx: Int, anchoLetra: Float, altoLinea: Int, ascenso: Int): Pair<Int, Int> {
    val columnas = max(4, ((anchoPx - 2 * margenPx) / anchoLetra).toInt())
    val filas = max(4, (altoPx - ascenso) / altoLinea)
    return columnas to filas
}

/** Cómo va lo que corre en una pestaña: en marcha, terminó bien o terminó con error. */
enum class EstadoPestana { EN_MARCHA, BIEN, ERROR }

fun estadoDe(p: PestanaTerminal): EstadoPestana = when {
    p.viva -> EstadoPestana.EN_MARCHA
    p.codigoSalida == 0 -> EstadoPestana.BIEN
    else -> EstadoPestana.ERROR
}
