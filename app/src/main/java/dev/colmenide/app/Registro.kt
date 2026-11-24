package dev.colmenide.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registro de lo que hace la app (últimas líneas, con hora), para copiarlo y enviarlo si algo falla. */
class Registro(private val maximo: Int = 300, private val reloj: () -> Date = { Date() }) {
    private val formato = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
    private val _lineas = MutableStateFlow<List<String>>(emptyList())
    val lineas: StateFlow<List<String>> = _lineas.asStateFlow()

    fun agregar(texto: String) {
        val linea = "${formato.format(reloj())}  $texto"
        _lineas.update { (it + linea).takeLast(maximo) }
    }

    fun texto(): String = _lineas.value.joinToString("\n")
}
