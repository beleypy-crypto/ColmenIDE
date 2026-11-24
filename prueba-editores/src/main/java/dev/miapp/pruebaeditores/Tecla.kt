package dev.miapp.pruebaeditores

sealed interface Tecla {
    data class Texto(val texto: String) : Tecla
    data object Tab : Tecla
    data object Izquierda : Tecla
    data object Derecha : Tecla
    data object Arriba : Tecla
    data object Abajo : Tecla
    data object Deshacer : Tecla
}
