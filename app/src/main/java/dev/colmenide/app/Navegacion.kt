package dev.colmenide.app

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed interface Pantalla {
    data object Inicio : Pantalla
    data class Espacio(val proyecto: String) : Pantalla
    data object Puente : Pantalla
    data class VistaPrevia(val url: String) : Pantalla
    data class Git(val proyecto: String) : Pantalla
    data object Lenguajes : Pantalla
    data object Ajustes : Pantalla
}

/** Pila de pantallas de la app (la de arriba es la visible). */
class Navegacion : ViewModel() {
    private val _pila = MutableStateFlow<List<Pantalla>>(listOf(Pantalla.Inicio))
    val pila: StateFlow<List<Pantalla>> = _pila.asStateFlow()

    fun ir(pantalla: Pantalla) = _pila.update { if (it.last() == pantalla) it else it + pantalla }

    /** Vuelve a la pantalla anterior; `false` si ya está en la primera. */
    fun atras(): Boolean {
        if (_pila.value.size <= 1) return false
        _pila.update { it.dropLast(1) }
        return true
    }
}
