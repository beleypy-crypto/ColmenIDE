package dev.colmenide.app.puente

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.Aplicacion
import dev.colmenide.app.termux.GuionesTermux
import dev.colmenide.app.termux.PeticionTermux
import dev.colmenide.app.termux.ResultadoTermux
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

class PuenteViewModel(private val app: Aplicacion) : ViewModel() {
    data class Ui(val probando: Boolean = false, val pasos: List<PasoPrueba> = emptyList(), val ocupado: Boolean = false)

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()
    val estado: StateFlow<EstadoPuente> = app.gestor.estado
    val registro: StateFlow<List<String>> = app.registro.lineas

    /** Estado de la conexión del cliente actual (cambia cuando el gestor crea uno nuevo). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val conexion: StateFlow<EstadoConexion> = app.gestor.estado
        .flatMapLatest { app.gestor.cliente?.estado ?: flowOf(EstadoConexion.Desconectado) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EstadoConexion.Desconectado)

    init {
        // Al abrir la app, reconecta sola (y arranca o actualiza el puente si hace falta).
        reconectar()
        // Si la conexión se pierde estando listo, vuelve a intentarlo solo.
        viewModelScope.launch {
            conexion.collect {
                if (necesitaReconectar(estado.value, it, primerPlano)) {
                    delay(1500)
                    if (necesitaReconectar(estado.value, conexion.value, primerPlano)) reconectar()
                }
            }
        }
    }

    private val _puenteEnSesion = MutableStateFlow(app.preferencias.puenteEnSesion)

    /** Experimental: arrancar el puente como sesión de Termux (se aplica la próxima vez que arranque). */
    val puenteEnSesion: StateFlow<Boolean> = _puenteEnSesion.asStateFlow()

    fun cambiarPuenteEnSesion(valor: Boolean) {
        app.preferencias.puenteEnSesion = valor
        _puenteEnSesion.value = valor
    }

    /** Si la app está a la vista: solo entonces se reconecta sola (el puente se apaga por reposo cuando nadie lo usa). */
    @Volatile private var primerPlano = true

    /** Al volver a la app (desbloquear el teléfono, cambiar de app). */
    fun alVolver() {
        primerPlano = true
        if (necesitaReconectar(estado.value, conexion.value, primerPlano)) reconectar()
    }

    /** La app dejó de estar a la vista. */
    fun alSalir() {
        primerPlano = false
    }

    fun reconectar() = ocupado { app.gestor.asegurar() }

    fun reinstalar() = ocupado { app.gestor.reinstalar() }

    fun probar() {
        if (_ui.value.probando) return
        _ui.update { it.copy(probando = true, pasos = emptyList()) }
        viewModelScope.launch {
            try {
                val listo = app.gestor.cliente?.estado?.value == EstadoConexion.Conectado ||
                    app.gestor.asegurar() is EstadoPuente.Listo
                val cliente = app.gestor.cliente
                if (!listo || cliente == null) {
                    app.registro.agregar("Prueba: no hay conexión con el puente.")
                    return@launch
                }
                app.registro.agregar("Prueba del puente: inicio.")
                PruebaPuente(cliente).ejecutar { paso ->
                    app.registro.agregar("Prueba · ${paso.nombre}: ${paso.resultado} — ${paso.detalle}")
                    _ui.update { it.copy(pasos = it.pasos + paso) }
                }
            } finally {
                _ui.update { it.copy(probando = false) }
            }
        }
    }

    /** Registro de la app + últimas líneas del registro del puente (traídas de Termux). */
    fun copiarRegistro(alTener: (String) -> Unit) = viewModelScope.launch {
        val puente = app.termux.ejecutar(
            PeticionTermux(GuionesTermux.leerRegistroPuente(), etiqueta = "ColmenIDE: leer registro"),
            10.seconds,
        )
        val textoPuente = (puente as? ResultadoTermux.Terminado)?.stdout?.ifBlank { null }
            ?: "(no se pudo leer: $puente)"
        alTener("== ColmenIDE ==\n${app.registro.texto()}\n\n== puente.log ==\n$textoPuente")
    }

    private fun ocupado(bloque: suspend () -> Unit) {
        if (_ui.value.ocupado) return
        _ui.update { it.copy(ocupado = true) }
        viewModelScope.launch {
            try { bloque() } finally { _ui.update { it.copy(ocupado = false) } }
        }
    }

    companion object {
        fun fabrica(app: Aplicacion) = viewModelFactory { initializer { PuenteViewModel(app) } }
    }
}
