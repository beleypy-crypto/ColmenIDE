package dev.colmenide.app.terminal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.proyectos.InicioViewModel
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

data class PestanaTerminal(val id: String, val tipo: TipoSesion, val titulo: String, val viva: Boolean, val codigoSalida: Int?)

/** Salida guardada de una sesión que aún no tiene motor (llegó antes que la respuesta a `abrir`). */
private const val MAX_HUERFANA = 256 * 1024

/**
 * Terminales y procesos del proyecto abierto. Las sesiones viven en el puente; aquí hay un
 * [MotorTerminal] por sesión, alimentado con sus eventos. El estado solo se toca desde el hilo
 * principal (los métodos públicos lo garantizan).
 */
class TerminalesViewModel(private val canal: CanalPuente) : ViewModel() {
    private val sesiones = SesionesRemotas(canal)
    private val motores = mutableMapOf<String, MotorTerminal>()
    /** Sesiones cuya salida se aparta mientras se espera `adjuntar` (tras reconectar). */
    private val apartadas = mutableMapOf<String, ByteArrayOutputStream>()
    private val huerfanas = LinkedHashMap<String, ByteArrayOutputStream>()
    private val terminadasHuerfanas = mutableMapOf<String, Int>()
    private val escrituras = Channel<Pair<String, ByteArray>>(Channel.UNLIMITED)

    private val _pestanas = MutableStateFlow<List<PestanaTerminal>>(emptyList())
    val pestanas: StateFlow<List<PestanaTerminal>> = _pestanas.asStateFlow()
    private val _activa = MutableStateFlow<String?>(null)
    val activa: StateFlow<String?> = _activa.asStateFlow()
    private val _urls = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** URLs locales que publica alguna sesión del proyecto (para la vista previa). */
    val urls: SharedFlow<String> = _urls.asSharedFlow()
    private val _aviso = MutableStateFlow<String?>(null)
    val aviso: StateFlow<String?> = _aviso.asStateFlow()
    private val _revision = MutableStateFlow(0)
    /** Sube cuando cambia algún motor (la vista vuelve a pedir el de la pestaña activa). */
    val revision: StateFlow<Int> = _revision.asStateFlow()
    private val _ultimaUrl = MutableStateFlow<String?>(null)
    /** La última web local que publicó el proyecto (para abrir la vista previa a mano). */
    val ultimaUrl: StateFlow<String?> = _ultimaUrl.asStateFlow()
    /** Cada sesión avisa una vez de cada web (otra ejecución vuelve a avisar). */
    private val urlsVistas = mutableSetOf<Pair<String, String>>()
    private val urlsHuerfanas = mutableMapOf<String, MutableList<String>>()

    private var proyecto: String? = null
    private var contador = 0
    private var columnas = 80
    private var filas = 24
    private var conectadoAntes = false

    init {
        // Nunca se llama al puente dentro de collect: se lanza aparte (ver ClientePuenteOkHttp).
        viewModelScope.launch { sesiones.eventos.collect(::manejar) }
        viewModelScope.launch {
            canal.clientes.collect {
                if (conectadoAntes) reenganchar() else conectadoAntes = true
            }
        }
        viewModelScope.launch {
            for ((id, datos) in escrituras) intentar { sesiones.escribir(id, datos) }
        }
    }

    fun motor(id: String): MotorTerminal? = motores[id]

    /** Muestra las sesiones de [nombre]; las de otro proyecto siguen vivas en el puente. */
    fun usarProyecto(nombre: String) {
        viewModelScope.launch {
            if (proyecto == nombre) return@launch
            proyecto = nombre
            _ultimaUrl.value = null
            motores.clear()
            apartadas.clear()
            _pestanas.value = emptyList()
            _activa.value = null
            contador = 0
            intentar { recuperar(nombre) }
        }
    }

    /** Tamaño en caracteres de la vista, para las sesiones nuevas. */
    fun tamanoVista(columnas: Int, filas: Int) {
        this.columnas = columnas
        this.filas = filas
    }

    fun nuevaTerminal() {
        viewModelScope.launch {
            val p = proyecto ?: return@launch
            intentar {
                val id = sesiones.abrir(TipoSesion.TERMINAL, cwd = p, columnas = columnas, filas = filas, activarVenv = true)
                registrar(id, TipoSesion.TERMINAL, "Terminal ${++contador}")
            }
        }
    }

    /** Lanza [comando] en una pestaña nueva y la activa. Devuelve su id (o `null` si falló). */
    suspend fun ejecutar(titulo: String, comando: String): String? = withContext(Dispatchers.Main.immediate) {
        val p = proyecto ?: return@withContext null
        var id: String? = null
        intentar {
            id = sesiones.abrir(TipoSesion.PROCESO, cwd = p, comando = comando, columnas = columnas, filas = filas)
                .also { registrar(it, TipoSesion.PROCESO, titulo) }
        }
        id
    }

    /** Muestra una sesión que abrió otra parte de la app (push, pull, clonar) y la activa. */
    fun seguir(id: String, titulo: String) {
        viewModelScope.launch {
            if (_pestanas.value.any { it.id == id }) {
                _activa.value = id
                return@launch
            }
            apartadas[id] = ByteArrayOutputStream()
            _pestanas.update { it + PestanaTerminal(id, TipoSesion.PROCESO, titulo, viva = true, codigoSalida = null) }
            _activa.value = id
            intentar { adjuntar(id) }
        }
    }

    /** Pone otro nombre a una pestaña (en blanco no cambia nada). */
    fun renombrar(id: String, titulo: String) {
        val t = titulo.trim().take(40)
        if (t.isEmpty()) return
        _pestanas.update { lista -> lista.map { if (it.id == id) it.copy(titulo = t) else it } }
    }

    fun activar(id: String) {
        if (_pestanas.value.any { it.id == id }) _activa.value = id
    }

    fun escribir(id: String, datos: ByteArray) {
        escrituras.trySend(id to datos)
    }

    fun redimensionar(id: String, columnas: Int, filas: Int) {
        tamanoVista(columnas, filas)
        viewModelScope.launch { intentar { sesiones.redimensionar(id, columnas, filas) } }
    }

    /** Pide parar con Ctrl+C (`INT`) y, si a los 3 s sigue vivo, lo mata (`KILL`). */
    fun detener(id: String) {
        viewModelScope.launch {
            intentar { sesiones.senal(id, "INT") }
            val paro = withTimeoutOrNull(3_000) {
                while (_pestanas.value.firstOrNull { it.id == id }?.viva == true) delay(100)
                true
            }
            if (paro == null) intentar { sesiones.senal(id, "KILL") }
        }
    }

    fun cerrar(id: String) {
        viewModelScope.launch {
            quitar(id)
            intentar { sesiones.cerrar(id) }
        }
    }

    fun descartarAviso() {
        _aviso.value = null
    }

    private suspend fun recuperar(nombre: String) {
        val vivas = sesiones.listar().filter { it.cwd == nombre }
        if (proyecto != nombre) return
        vivas.filter { info -> _pestanas.value.none { it.id == info.id } }.forEach { info ->
            val titulo = if (info.tipo == TipoSesion.TERMINAL) "Terminal ${++contador}" else "▶ " + (info.comando ?: "").take(24)
            apartadas[info.id] = ByteArrayOutputStream()
            _pestanas.update { it + PestanaTerminal(info.id, info.tipo, titulo, info.viva, info.codigoSalida) }
            if (_activa.value == null) _activa.value = info.id
            adjuntar(info.id)
        }
    }

    /** Tras reconectar: cada sesión se rehace con el historial del puente. */
    private fun reenganchar() {
        val ids = _pestanas.value.map { it.id }
        ids.forEach { apartadas.getOrPut(it) { ByteArrayOutputStream() } }
        viewModelScope.launch {
            ids.forEach { intentar { adjuntar(it) } }
            // Si al abrir el proyecto no se pudieron listar las sesiones, se buscan ahora.
            proyecto?.let { intentar { recuperar(it) } }
        }
    }

    private suspend fun adjuntar(id: String, intento: Int = 0) {
        val a = try {
            sesiones.adjuntar(id)
        } catch (e: ErrorPuente) {
            if (e.codigo == "SESION_NO_EXISTE") {
                quitar(id)
                return
            }
            // No se pudo: lo apartado se enseña ya y se vuelve a intentar en unos segundos.
            apartadas.remove(id)?.let { b -> motores[id]?.recibir(b.toByteArray()) }
            if (intento < 5) {
                viewModelScope.launch {
                    delay(2000L * (intento + 1))
                    if (_pestanas.value.any { it.id == id } && id !in apartadas) {
                        apartadas[id] = ByteArrayOutputStream()
                        intentar { adjuntar(id, intento + 1) }
                    }
                }
            }
            throw e
        }
        val motor = motores.getOrPut(id) { nuevoMotor(id) }
        motor.reiniciar(a.historial)
        apartadas.remove(id)?.let { motor.recibir(it.toByteArray()) }
        _pestanas.update { lista -> lista.map { if (it.id == id) it.copy(viva = a.viva, codigoSalida = a.codigoSalida) else it } }
        _revision.update { it + 1 }
        a.urls.forEach { publicarUrl(id, it) }
    }

    private fun registrar(id: String, tipo: TipoSesion, titulo: String) {
        if (_pestanas.value.any { it.id == id }) {
            _activa.value = id
            return
        }
        val motor = nuevoMotor(id)
        motores[id] = motor
        huerfanas.remove(id)?.let { motor.recibir(it.toByteArray()) }
        val codigo = terminadasHuerfanas.remove(id)
        _pestanas.update { it + PestanaTerminal(id, tipo, titulo, viva = codigo == null, codigoSalida = codigo) }
        _activa.value = id
        _revision.update { it + 1 }
        urlsHuerfanas.remove(id)?.forEach { publicarUrl(id, it) }
    }

    private fun publicarUrl(sesion: String, url: String) {
        _ultimaUrl.value = url
        if (urlsVistas.add(sesion to url)) _urls.tryEmit(url)
    }

    private fun nuevoMotor(id: String) = MotorTerminal(columnas, filas) { respuesta -> escribir(id, respuesta) }

    private fun quitar(id: String) {
        val lista = _pestanas.value
        val i = lista.indexOfFirst { it.id == id }
        if (i < 0) return
        val quedan = lista.filterNot { it.id == id }
        _pestanas.value = quedan
        motores.remove(id)
        apartadas.remove(id)
        if (_activa.value == id) _activa.value = (quedan.getOrNull(i) ?: quedan.getOrNull(i - 1))?.id
    }

    private fun manejar(e: EventoSesion) {
        val conocida = _pestanas.value.any { it.id == e.id }
        when (e) {
            is EventoSesion.Salida -> {
                val apartada = apartadas[e.id]
                val motor = motores[e.id]
                when {
                    apartada != null -> apartada.write(e.datos)
                    motor != null -> if (!motor.recibir(e.datos)) {
                        // El emulador no pudo con esa salida: se rehace con el historial del puente.
                        apartadas[e.id] = ByteArrayOutputStream()
                        viewModelScope.launch { intentar { adjuntar(e.id) } }
                    }
                    !conocida -> guardarHuerfana(e.id, e.datos)
                }
            }
            is EventoSesion.Terminada -> {
                if (conocida) {
                    _pestanas.update { l -> l.map { if (it.id == e.id) it.copy(viva = false, codigoSalida = e.codigo) else it } }
                } else {
                    terminadasHuerfanas[e.id] = e.codigo
                }
            }
            is EventoSesion.Url -> if (conocida) publicarUrl(e.id, e.url) else urlsHuerfanas.getOrPut(e.id) { mutableListOf() } += e.url
            is EventoSesion.Desincronizada -> if (conocida && e.id !in apartadas) {
                apartadas[e.id] = ByteArrayOutputStream()
                viewModelScope.launch { intentar { adjuntar(e.id) } }
            }
        }
    }

    private fun guardarHuerfana(id: String, datos: ByteArray) {
        val b = huerfanas.getOrPut(id) { ByteArrayOutputStream() }
        if (b.size() + datos.size <= MAX_HUERFANA) b.write(datos)
        while (huerfanas.size > 16) huerfanas.remove(huerfanas.keys.first())
    }

    private suspend fun intentar(bloque: suspend () -> Unit) {
        try {
            bloque()
        } catch (e: ErrorPuente) {
            _aviso.value = InicioViewModel.explicar(e)
        }
    }

    companion object {
        fun fabrica(canal: CanalPuente) = viewModelFactory { initializer { TerminalesViewModel(canal) } }
    }
}
