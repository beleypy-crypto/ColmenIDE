package dev.colmenide.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class ModoTema { OSCURO, CLARO, SISTEMA }

/** Preferencias de la interfaz, guardadas y observables. Los valores raros se corrigen al leer. */
class Ajustes(private val almacen: Almacen) {
    private val _tamanoLetra = MutableStateFlow(limitar(almacen.leer(CLAVE_TAMANO)?.toFloatOrNull() ?: POR_DEFECTO))
    /** Tamaño de letra del editor en sp (la terminal usa 1 menos). */
    val tamanoLetra: StateFlow<Float> = _tamanoLetra.asStateFlow()

    private val _tema = MutableStateFlow(almacen.leer(CLAVE_TEMA)?.let { v -> ModoTema.entries.firstOrNull { it.name == v } } ?: ModoTema.OSCURO)
    val tema: StateFlow<ModoTema> = _tema.asStateFlow()

    fun cambiarTamano(sp: Float) {
        val valor = limitar(sp)
        _tamanoLetra.value = valor
        almacen.escribir(CLAVE_TAMANO, valor.toString())
    }

    fun cambiarTema(t: ModoTema) {
        _tema.value = t
        almacen.escribir(CLAVE_TEMA, t.name)
    }

    private fun limitar(sp: Float): Float =
        if (sp.isNaN()) POR_DEFECTO else ((sp.coerceIn(MINIMO, MAXIMO) * 2).roundToInt() / 2f)

    companion object {
        const val MINIMO = 11f
        const val MAXIMO = 24f
        const val POR_DEFECTO = 15f
        private const val CLAVE_TAMANO = "tamano_letra"
        private const val CLAVE_TEMA = "tema"
    }
}
