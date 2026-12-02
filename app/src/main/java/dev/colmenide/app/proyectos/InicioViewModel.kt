package dev.colmenide.app.proyectos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.espacio.Borradores
import dev.colmenide.app.ejecucion.conUv
import dev.colmenide.app.git.Credenciales
import dev.colmenide.app.git.GitRemoto
import dev.colmenide.app.git.credencialesPara
import dev.colmenide.app.git.pistaDeFallo
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import dev.colmenide.app.terminal.SesionesRemotas
import dev.colmenide.app.terminal.TipoSesion
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class InicioViewModel(
    canal: CanalPuente,
    private val borradores: Borradores,
    /** Conversaciones de ColmenAgent: siguen al proyecto cuando se renombra y se borran con él. */
    private val chats: dev.colmenide.app.agente.SesionesChat? = null,
) : ViewModel() {
    data class Ui(
        val proyectos: List<Proyecto> = emptyList(),
        val cargado: Boolean = false,
        val error: String? = null,
        val ocupado: Boolean = false,
        /** Progreso del clonado en curso (última línea de git), o `null` si no se está clonando. */
        val clonando: String? = null,
    )

    private val proyectos = Proyectos(ArchivosRemotos(canal))
    private val git = GitRemoto(canal)
    private val sesiones = SesionesRemotas(canal)
    private var sesionClon: String? = null
    private var clonCancelado = false
    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    init {
        // Con cada conexión nueva (al abrir la app o tras reconectar) se vuelve a leer la lista.
        viewModelScope.launch { canal.clientes.collect { recargar() } }
    }

    fun recargar() = trabajar { cargar() }

    fun crear(nombre: String, plantilla: Plantilla, alCrear: (String) -> Unit) = trabajar {
        proyectos.crear(nombre, plantilla)
        if (plantilla == Plantilla.PYTHON || plantilla == Plantilla.APRENDE_PYTHON) {
            // Deja listo el .venv (sin red: no hay dependencias). Si falla, ▶ lo vuelve a intentar.
            runCatching { sesiones.abrir(TipoSesion.PROCESO, cwd = nombre, comando = conUv("uv sync")) }
        }
        cargar()
        alCrear(nombre)
    }

    /** [antes] cierra el proyecto si está abierto (y espera a que se guarde). Los borradores lo siguen. */
    fun renombrar(viejo: String, nuevo: String, antes: suspend (String) -> Unit = {}) = trabajar {
        antes(viejo)
        proyectos.renombrar(viejo, nuevo)
        withContext(Dispatchers.IO) { borradores.moverBajo(viejo, nuevo); chats?.moverProyecto(viejo, nuevo) }
        cargar()
    }

    fun borrar(nombre: String, antes: suspend (String) -> Unit = {}) = trabajar {
        antes(nombre)
        proyectos.borrar(nombre)
        withContext(Dispatchers.IO) { borradores.borrarBajo(nombre); chats?.borrarProyecto(nombre) }
        cargar()
    }

    /** Clona [url] en la carpeta [nombre] mostrando el progreso; al terminar bien abre el proyecto. */
    fun clonar(url: String, nombre: String, credenciales: Credenciales?, alCrear: (String) -> Unit) = trabajar {
        validarNombre(nombre)?.let { throw ErrorPuente("NOMBRE_INVALIDO", it) }
        _ui.update { it.copy(clonando = "Empezando…", error = null) }
        try {
            clonCancelado = false
            val id = git.clonar(url.trim(), nombre, credencialesPara(url, credenciales))
            sesionClon = id
            var salida = ""
            var codigo: Int? = null
            while (codigo == null) {
                delay(500)
                // Un corte pasajero no detiene el seguimiento (el clon sigue en Termux).
                val a = runCatching { sesiones.adjuntar(id) }.getOrNull() ?: continue
                salida = a.historial.toString(Charsets.UTF_8)
                _ui.update { it.copy(clonando = progresoLegible(salida).ifEmpty { "Clonando…" }) }
                if (!a.viva) codigo = a.codigoSalida ?: -1
            }
            sesionClon = null
            runCatching { sesiones.cerrar(id) }
            if (clonCancelado) {
                runCatching { proyectos.borrar(nombre) } // la carpeta a medias
                cargar()
                _ui.update { it.copy(error = "Clonado cancelado.") }
            } else if (codigo == 0) {
                cargar()
                alCrear(nombre)
            } else {
                val ultima = progresoLegible(salida)
                _ui.update {
                    it.copy(error = (pistaDeFallo(salida) ?: "No se pudo clonar (código $codigo).") + if (ultima.isNotEmpty()) "\n$ultima" else "")
                }
            }
        } finally {
            _ui.update { it.copy(clonando = null) }
        }
    }

    /** Para el clonado en curso; la carpeta a medias se borra. */
    fun cancelarClon() {
        val id = sesionClon ?: return
        clonCancelado = true
        viewModelScope.launch { runCatching { sesiones.senal(id, "TERM") } }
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

        fun fabrica(canal: CanalPuente, borradores: Borradores, chats: dev.colmenide.app.agente.SesionesChat? = null) = viewModelFactory { initializer { InicioViewModel(canal, borradores, chats) } }
    }
}

private val ANSI = Regex("\u001B\\[[0-?]*[ -/]*[@-~]|\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)")

/** Última línea legible de la salida de git (sin colores; `\r` reescribe la línea, como en la terminal). */
fun progresoLegible(texto: String): String =
    ANSI.replace(texto, "").split('\n').flatMap { it.split('\r') }.map { it.trim() }.lastOrNull { it.isNotEmpty() }.orEmpty()
