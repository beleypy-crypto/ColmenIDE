package dev.colmenide.app.lenguajes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.proyectos.InicioViewModel
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import dev.colmenide.app.terminal.SesionesRemotas
import dev.colmenide.app.terminal.TipoSesion
import dev.colmenide.app.terminal.quitarAnsi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Operacion(val lenguaje: String, val instalando: Boolean, val sesion: String)

data class UiLenguajes(
    val lenguajes: List<Lenguaje> = emptyList(),
    val cargado: Boolean = false,
    val enCurso: Operacion? = null,
    val aviso: String? = null,
    /** Lo que escribió `pkg` en la última operación que falló (sin colores), para ver por qué. */
    val salidaFallida: String? = null,
)

/** Gestor de lenguajes. Una instalación sigue en Termux aunque se cierre la app; al volver se retoma. */
class LenguajesViewModel(canal: CanalPuente) : ViewModel() {
    private val lenguajes = Lenguajes(canal)
    private val sesiones = SesionesRemotas(canal)
    private val _ui = MutableStateFlow(UiLenguajes())
    val ui: StateFlow<UiLenguajes> = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            canal.clientes.collect {
                intentar { cargar() }
                intentar { retomar() }
            }
        }
    }

    fun recargar() {
        viewModelScope.launch { intentar { cargar() } }
    }

    fun instalar(id: String) = operar(id, instalando = true)

    fun quitar(id: String) = operar(id, instalando = false)

    fun descartarAviso() = _ui.update { it.copy(aviso = null, salidaFallida = null) }

    private fun operar(id: String, instalando: Boolean) {
        viewModelScope.launch {
            if (_ui.value.enCurso != null) {
                _ui.update { it.copy(aviso = "Espera a que termine la operación en curso.") }
                return@launch
            }
            intentar {
                val sesion = if (instalando) lenguajes.instalar(id) else lenguajes.quitar(id)
                val op = Operacion(id, instalando, sesion)
                _ui.update { it.copy(enCurso = op, aviso = null, salidaFallida = null) }
                seguir(op)
            }
        }
    }

    /** Busca una sesión de `pkg` viva (lanzada antes) y la sigue. */
    private suspend fun retomar() {
        if (_ui.value.enCurso != null) return
        val vivas = sesiones.listar().filter { it.viva && it.tipo == TipoSesion.PROCESO }
        for (s in vivas) {
            val palabras = s.comando.orEmpty().split(' ').map { it.trim('\'', '"') }
            if (palabras.firstOrNull()?.endsWith("pkg") != true) continue
            val instalando = "install" in palabras
            if (!instalando && "uninstall" !in palabras) continue
            val lenguaje = _ui.value.lenguajes.firstOrNull { l -> l.paquetes.isNotEmpty() && l.paquetes.all { it in palabras } } ?: continue
            val op = Operacion(lenguaje.id, instalando, s.id)
            _ui.update { it.copy(enCurso = op) }
            viewModelScope.launch { intentar { seguir(op) } }
            return
        }
    }

    /** Pide a `pkg` que pare (como Ctrl+C). */
    fun cancelar() {
        val op = _ui.value.enCurso ?: return
        viewModelScope.launch { runCatching { sesiones.senal(op.sesion, "INT") } }
    }

    /**
     * Espera a que termine la sesión de `pkg`. Un corte de conexión no la da por perdida: la
     * instalación sigue en Termux y se vuelve a mirar al reconectar.
     */
    private suspend fun seguir(op: Operacion) {
        var codigo: Int? = null
        var espera = 500L
        val limite = System.currentTimeMillis() + 3 * 60 * 60 * 1000L
        while (codigo == null && System.currentTimeMillis() < limite) {
            delay(espera)
            val lista = try {
                sesiones.listar()
            } catch (e: ErrorPuente) {
                espera = (espera * 2).coerceAtMost(5_000L)
                continue
            }
            espera = 500L
            val s = lista.firstOrNull { it.id == op.sesion }
            codigo = if (s == null) DESAPARECIDA else if (!s.viva) s.codigoSalida ?: -1 else null
        }
        // Mientras la sesión sigue en el puente se guarda su salida: es lo que explica el fallo.
        val salida = if (codigo != null && codigo != 0 && codigo != DESAPARECIDA) runCatching { ultimaSalida(op.sesion) }.getOrNull() else null
        runCatching { cargar() }
        val lenguaje = _ui.value.lenguajes.firstOrNull { it.id == op.lenguaje }
        val nombre = lenguaje?.nombre ?: op.lenguaje
        // Si se cerró su pestaña no hay código: se mira cómo quedó el lenguaje.
        if (codigo == DESAPARECIDA && lenguaje != null && lenguaje.instalado == op.instalando) codigo = 0
        val aviso = when {
            codigo == null -> "La operación con $nombre tarda demasiado. Mira la terminal de Termux."
            codigo == 0 && op.instalando -> "$nombre instalado."
            codigo == 0 -> "$nombre quitado."
            op.instalando -> "No se pudo instalar $nombre (código $codigo). Mira la salida y revisa la conexión a internet."
            else -> "No se pudo quitar $nombre (código $codigo). Mira la salida."
        }
        _ui.update { it.copy(enCurso = null, aviso = aviso, salidaFallida = salida) }
    }

    /** Las últimas líneas que escribió la sesión, sin colores. */
    private suspend fun ultimaSalida(sesion: String): String? =
        quitarAnsi(String(sesiones.adjuntar(sesion).historial, Charsets.UTF_8))
            .replace("\r", "")
            .lines()
            .dropLastWhile { it.isBlank() }
            .takeLast(60)
            .joinToString("\n")
            .takeIf { it.isNotBlank() }

    private suspend fun cargar() {
        val lista = lenguajes.catalogo()
        _ui.update { it.copy(lenguajes = lista, cargado = true) }
    }

    private suspend fun intentar(bloque: suspend () -> Unit) {
        try {
            bloque()
        } catch (e: ErrorPuente) {
            _ui.update { it.copy(aviso = InicioViewModel.explicar(e)) }
        }
    }

    companion object {
        private const val DESAPARECIDA = -2

        fun fabrica(canal: CanalPuente) = viewModelFactory { initializer { LenguajesViewModel(canal) } }
    }
}
