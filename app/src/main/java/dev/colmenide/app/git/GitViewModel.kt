package dev.colmenide.app.git

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.proyectos.InicioViewModel
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import dev.colmenide.app.terminal.SesionesRemotas
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class UiGit(
    val cargado: Boolean = false,
    /** `null` con [cargado] = el proyecto no usa Git. */
    val estado: EstadoGit? = null,
    val ramas: List<Rama> = emptyList(),
    val ocupado: Boolean = false,
    val aviso: String? = null,
    val pideIdentidad: Boolean = false,
    /** Sube con cada commit hecho (la pantalla vacía el mensaje). */
    val commits: Int = 0,
    /** Última operación con el servidor (push, pull) y su sesión, para ver la salida. */
    val ultimaSesion: String? = null,
)

/** Pista en palabras para un fallo de git con el servidor, o `null` si no se reconoce. */
fun pistaDeFallo(salida: String): String? {
    val s = salida.lowercase()
    return when {
        "could not read username" in s || "authentication failed" in s || "403" in s || "invalid username or password" in s ->
            "Git pidió usuario y contraseña. Pon tu usuario y un token personal en «Cuenta de Git»."
        "non-fast-forward" in s || "[rejected]" in s || "fetch first" in s ->
            "Primero haz pull para traer los cambios del servidor."
        "conflict" in s ->
            "Hay conflictos: abre los archivos marcados, elige qué dejar, guárdalos y prepáralos."
        "could not resolve host" in s || "failed to connect" in s || "connection refused" in s || "network is unreachable" in s ->
            "No se pudo llegar al servidor. Revisa la conexión a internet y la dirección del repositorio."
        "no configured push destination" in s || "does not appear to be a git repository" in s || "no such remote" in s ->
            "Este repositorio no tiene servidor («origin») configurado."
        else -> null
    }
}

/** Panel Git del proyecto abierto. [credenciales] da el usuario y token guardados (o `null`). */
class GitViewModel(canal: CanalPuente, private val credenciales: () -> Credenciales?) : ViewModel() {
    private val git = GitRemoto(canal)
    private val sesiones = SesionesRemotas(canal)
    private var proyecto: String? = null
    private var mensajePendiente: String? = null

    private val _ui = MutableStateFlow(UiGit())
    val ui: StateFlow<UiGit> = _ui.asStateFlow()

    fun usarProyecto(nombre: String) {
        viewModelScope.launch {
            if (proyecto != nombre) {
                proyecto = nombre
                mensajePendiente = null
                _ui.value = UiGit()
            }
            trabajar { cargar() }
        }
    }

    fun actualizar() = lanzar { cargar() }

    fun iniciar() = lanzar {
        git.iniciar(p())
        cargar()
    }

    fun preparar(rutas: List<String>) = lanzar {
        git.preparar(p(), rutas)
        cargar()
    }

    fun quitar(rutas: List<String>) = lanzar {
        git.quitar(p(), rutas)
        cargar()
    }

    fun prepararTodo() = lanzar {
        val rutas = _ui.value.estado?.cambios?.filter { it.pendiente }?.map { it.ruta }.orEmpty()
        if (rutas.isNotEmpty()) git.preparar(p(), rutas)
        cargar()
    }

    fun commit(mensaje: String) = lanzar {
        try {
            git.commit(p(), mensaje)
            _ui.update { it.copy(commits = it.commits + 1, aviso = "Commit hecho.") }
            cargar()
        } catch (e: ErrorPuente) {
            if (e.codigo != "SIN_IDENTIDAD") throw e
            mensajePendiente = mensaje
            _ui.update { it.copy(pideIdentidad = true) }
        }
    }

    /** Guarda nombre y correo (para todos los proyectos) y repite el commit que lo pidió. */
    fun identidad(nombre: String, correo: String) = lanzar {
        git.configurarIdentidad(nombre, correo)
        _ui.update { it.copy(pideIdentidad = false) }
        val mensaje = mensajePendiente
        mensajePendiente = null
        if (mensaje != null) {
            git.commit(p(), mensaje)
            _ui.update { it.copy(commits = it.commits + 1, aviso = "Commit hecho.") }
            cargar()
        }
    }

    fun cancelarIdentidad() {
        mensajePendiente = null
        _ui.update { it.copy(pideIdentidad = false) }
    }

    fun cambiarRama(nombre: String) = lanzar {
        git.cambiarRama(p(), nombre, crear = false)
        cargar()
    }

    fun crearRama(nombre: String) = lanzar {
        git.cambiarRama(p(), nombre, crear = true)
        cargar()
    }

    suspend fun diff(ruta: String, preparado: Boolean): String = try {
        git.diff(p(), ruta, preparado)
    } catch (e: ErrorPuente) {
        "No se pudo obtener la diferencia: ${e.message}"
    }

    suspend fun push(): String? = conServidor { git.push(p(), credenciales()) }

    suspend fun pull(): String? = conServidor { git.pull(p(), credenciales()) }

    fun descartarAviso() = _ui.update { it.copy(aviso = null) }

    /** Lanza push o pull y, cuando la sesión termina, vuelve a leer el estado y explica el fallo. */
    private suspend fun conServidor(operacion: suspend () -> String): String? {
        var id: String? = null
        trabajar {
            id = operacion()
            _ui.update { it.copy(ultimaSesion = id, aviso = null) }
        }
        val sesion = id ?: return null
        viewModelScope.launch { seguir(sesion) }
        return sesion
    }

    private suspend fun seguir(id: String) {
        val fin = withTimeoutOrNull(30 * 60 * 1000L) {
            while (true) {
                val s = runCatching { sesiones.listar().firstOrNull { it.id == id } }.getOrNull()
                if (s != null && !s.viva) return@withTimeoutOrNull s.codigoSalida ?: -1
                delay(500)
            }
            @Suppress("UNREACHABLE_CODE") -1
        } ?: return
        val salida = runCatching { sesiones.adjuntar(id).historial.toString(Charsets.UTF_8) }.getOrDefault("")
        if (fin != 0) {
            _ui.update { it.copy(aviso = pistaDeFallo(salida) ?: "Git terminó con el código $fin. Mira su salida abajo.") }
        } else {
            _ui.update { it.copy(aviso = "Listo.") }
        }
        trabajar { cargar() }
    }

    private suspend fun cargar() {
        val nombre = proyecto ?: return
        val estado = git.estado(nombre)
        val ramas = if (estado != null) runCatching { git.ramas(nombre) }.getOrDefault(emptyList()) else emptyList()
        if (proyecto == nombre) _ui.update { it.copy(cargado = true, estado = estado, ramas = ramas) }
    }

    private fun p(): String = proyecto ?: throw ErrorPuente("SIN_PROYECTO", "No hay proyecto abierto.")

    private fun lanzar(bloque: suspend () -> Unit) {
        viewModelScope.launch { trabajar(bloque) }
    }

    private suspend fun trabajar(bloque: suspend () -> Unit) {
        _ui.update { it.copy(ocupado = true) }
        try {
            bloque()
        } catch (e: ErrorPuente) {
            _ui.update { it.copy(aviso = pistaDeFallo(e.message.orEmpty()) ?: InicioViewModel.explicar(e)) }
        } finally {
            _ui.update { it.copy(ocupado = false) }
        }
    }

    companion object {
        fun fabrica(canal: CanalPuente, credenciales: () -> Credenciales?) =
            viewModelFactory { initializer { GitViewModel(canal, credenciales) } }
    }
}
