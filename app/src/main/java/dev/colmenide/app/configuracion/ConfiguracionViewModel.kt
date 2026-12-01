package dev.colmenide.app.configuracion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.Aplicacion
import dev.colmenide.app.puente.EstadoPuente
import dev.colmenide.app.termux.GuionesTermux
import dev.colmenide.app.termux.PeticionTermux
import dev.colmenide.app.termux.ResultadoTermux
import dev.colmenide.app.termux.pista
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes

class ConfiguracionViewModel(private val app: Aplicacion) : ViewModel() {
    data class Ui(val paso: Paso, val trabajando: Boolean = false, val error: String? = null)

    init {
        if (!app.preferencias.migracionTema) {
            app.preferencias.pasosHechos = conPasoDeTema(app.preferencias.pasosHechos)
            app.preferencias.migracionTema = true
        }
    }

    /** El paso del tema cambia los ajustes al instante (toda la app se repinta mientras se elige). */
    val ajustes: dev.colmenide.app.Ajustes get() = app.ajustes

    private val _ui = MutableStateFlow(Ui(calcular()))
    val ui: StateFlow<Ui> = _ui.asStateFlow()
    val estadoPuente: StateFlow<EstadoPuente> = app.gestor.estado

    private fun calcular(): Paso = siguiente(
        EstadoPasos(hechos()),
        termuxInstalado = app.termux.instalado(),
        tienePermiso = app.termux.tienePermiso(),
    )

    /** Vuelve a comprobar el paso (al volver a la app, tras dar un permiso, etc.). */
    fun recomprobar() {
        if (!_ui.value.trabajando) _ui.update { Ui(calcular(), error = if (calcular() == it.paso) it.error else null) }
    }

    fun marcarHecho(paso: Paso) {
        app.preferencias.pasosHechos = app.preferencias.pasosHechos + paso.name
        app.registro.agregar("Configuración: paso «${paso.name}» hecho.")
        _ui.value = Ui(calcular())
    }

    /** Vuelve a mostrar la configuración desde el principio. */
    fun repetir() {
        app.preferencias.pasosHechos = emptySet()
        app.registro.agregar("Configuración: se repite desde el principio.")
        _ui.value = Ui(calcular())
    }

    fun instalarPaquetes() = trabajar {
        app.registro.agregar("Instalando Python, uv y Git en Termux…")
        val r = app.termux.ejecutar(
            PeticionTermux(GuionesTermux.instalarPaquetesBase(), etiqueta = "ColmenIDE: instalar Python, uv y Git"),
            20.minutes,
        )
        if (r is ResultadoTermux.Terminado) {
            app.registro.agregar("pkg terminó con código ${r.codigo}.\n${r.stdout.takeLast(1500)}\n${r.stderr.takeLast(1500)}")
        }
        when {
            r is ResultadoTermux.Terminado && r.codigo == 0 -> marcarHecho(Paso.PAQUETES_BASE)
            r is ResultadoTermux.FalloTermux -> volverAlComando(pista(r))
            else -> fallar(pistaPaquetes(r))
        }
    }

    fun instalarPuente() = trabajar {
        when (val estado = app.gestor.asegurar()) {
            is EstadoPuente.Listo -> marcarHecho(Paso.PUENTE)
            is EstadoPuente.Fallo ->
                if (estado.termuxNoResponde) volverAlComando("${estado.mensaje}\n${estado.pista}")
                else fallar("${estado.mensaje}\n${estado.pista}")
            else -> fallar("El puente no terminó de prepararse. Vuelve a intentarlo.")
        }
    }

    private fun trabajar(bloque: suspend () -> Unit) {
        if (_ui.value.trabajando) return
        _ui.update { it.copy(trabajando = true, error = null) }
        viewModelScope.launch {
            try {
                bloque()
            } finally {
                _ui.update { it.copy(trabajando = false) }
            }
        }
    }

    private fun fallar(mensaje: String) = _ui.update { it.copy(error = mensaje) }

    /** Termux rechazó la orden: se vuelve al paso del comando allow-external-apps con el motivo. */
    private fun volverAlComando(mensaje: String) {
        app.preferencias.pasosHechos = trasFalloDeTermux(hechos()).map { it.name }.toSet()
        app.registro.agregar("Termux rechazó la orden; se vuelve al paso del comando allow-external-apps.")
        _ui.value = Ui(calcular(), error = "$mensaje\nVuelve a pegar el comando en Termux y pulsa «Hecho».")
    }

    /** "Volver al paso anterior". */
    fun volver() {
        if (_ui.value.trabajando) return
        app.preferencias.pasosHechos = quitarAnterior(hechos(), _ui.value.paso).map { it.name }.toSet()
        _ui.value = Ui(calcular())
    }

    private fun hechos(): Set<Paso> =
        app.preferencias.pasosHechos.mapNotNull { n -> Paso.entries.find { it.name == n } }.toSet()

    companion object {
        fun fabrica(app: Aplicacion) = viewModelFactory { initializer { ConfiguracionViewModel(app) } }
    }
}
