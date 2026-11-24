package dev.colmenide.app.proyectos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.espacio.Borradores
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class InicioViewModel(canal: CanalPuente, private val borradores: Borradores) : ViewModel() {
    data class Ui(
        val proyectos: List<Proyecto> = emptyList(),
        val cargado: Boolean = false,
        val error: String? = null,
        val ocupado: Boolean = false,
    )

    private val proyectos = Proyectos(ArchivosRemotos(canal))
    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    init {
        // Con cada conexión nueva (al abrir la app o tras reconectar) se vuelve a leer la lista.
        viewModelScope.launch { canal.clientes.collect { recargar() } }
    }

    fun recargar() = trabajar { cargar() }

    fun crear(nombre: String, plantilla: Plantilla, alCrear: (String) -> Unit) = trabajar {
        proyectos.crear(nombre, plantilla)
        cargar()
        alCrear(nombre)
    }

    /** [antes] cierra el proyecto si está abierto (y espera a que se guarde). Los borradores lo siguen. */
    fun renombrar(viejo: String, nuevo: String, antes: suspend (String) -> Unit = {}) = trabajar {
        antes(viejo)
        proyectos.renombrar(viejo, nuevo)
        withContext(Dispatchers.IO) { borradores.moverBajo(viejo, nuevo) }
        cargar()
    }

    fun borrar(nombre: String, antes: suspend (String) -> Unit = {}) = trabajar {
        antes(nombre)
        proyectos.borrar(nombre)
        withContext(Dispatchers.IO) { borradores.borrarBajo(nombre) }
        cargar()
    }

    fun descartarError() = _ui.update { it.copy(error = null) }

    private suspend fun cargar() {
        val lista = proyectos.listar()
        _ui.update { it.copy(proyectos = lista, cargado = true, error = null) }
    }

    private fun trabajar(bloque: suspend () -> Unit) {
        viewModelScope.launch {
            _ui.update { it.copy(ocupado = true) }
            try {
                bloque()
            } catch (e: ErrorPuente) {
                _ui.update { it.copy(error = explicar(e)) }
            } catch (e: IOException) {
                _ui.update { it.copy(error = "No se pudo escribir en la memoria del teléfono (¿está llena?).") }
            } finally {
                _ui.update { it.copy(ocupado = false) }
            }
        }
    }

    companion object {
        fun explicar(e: ErrorPuente): String = when (e.codigo) {
            "DESCONECTADO" -> "No hay conexión con el puente. Toca el estado de arriba para ver qué pasa."
            "TIEMPO_AGOTADO" -> "El puente tardó demasiado en responder. Vuelve a intentarlo."
            else -> e.message ?: "Algo salió mal."
        }

        fun fabrica(canal: CanalPuente, borradores: Borradores) = viewModelFactory { initializer { InicioViewModel(canal, borradores) } }
    }
}
