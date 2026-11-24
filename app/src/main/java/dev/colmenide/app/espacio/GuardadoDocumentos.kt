package dev.colmenide.app.espacio

import dev.colmenide.app.archivos.ArchivosDeTexto
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Un archivo abierto. [base] es el `modificado` de la versión del disco en la que se basa [texto];
 * [revisionDisco] sube cada vez que el texto se sustituye por el del disco (el editor lo recarga).
 */
data class Documento(
    val ruta: String,
    val texto: String,
    val base: Long?,
    val sucio: Boolean,
    val guardando: Boolean = false,
    val conflicto: Boolean = false,
    val error: String? = null,
    val recuperado: Boolean = false,
    val revisionDisco: Int = 0,
)

sealed interface Apertura {
    data class Abierto(val documento: Documento) : Apertura
    data class NoEditable(val motivo: String) : Apertura
}

/**
 * Guardado automático: cada cambio va a un borrador local enseguida y a Termux poco después.
 * Nunca sobrescribe sin preguntar un archivo que cambió en el disco.
 */
class GuardadoDocumentos(
    private val archivos: ArchivosDeTexto,
    private val borradores: Borradores,
    private val scope: CoroutineScope,
    private val retardoBorrador: Duration = 300.milliseconds,
    private val retardoGuardado: Duration = 1500.milliseconds,
    // Un solo hilo para los borradores: un borrado nunca adelanta a una escritura anterior.
    private val io: CoroutineContext = Dispatchers.IO.limitedParallelism(1),
    /** Aunque no se pare de teclear, se guarda en Termux como mucho cada [retardoMaximo]. */
    private val retardoMaximo: Duration = 6.seconds,
) {
    private val _documentos = MutableStateFlow<Map<String, Documento>>(emptyMap())
    val documentos: StateFlow<Map<String, Documento>> = _documentos.asStateFlow()

    private val esperasBorrador = mutableMapOf<String, Job>()
    private val esperasGuardado = mutableMapOf<String, Job>()
    private val esperasMaximas = mutableMapOf<String, Job>()
    private val escritura = Mutex()

    suspend fun abrir(ruta: String): Apertura {
        _documentos.value[ruta]?.let { return Apertura.Abierto(it) }
        val disco = try {
            archivos.leer(ruta)
        } catch (e: ErrorPuente) {
            if (e.codigo == "ARCHIVO_DEMASIADO_GRANDE") {
                return Apertura.NoEditable("Este archivo pesa más de 8 MiB y no se puede abrir en el editor.")
            }
            throw e
        }
        val texto = disco.texto ?: return Apertura.NoEditable(
            "Este archivo no es texto (por ejemplo, una imagen o un programa compilado), así que no se abre en el editor.",
        )
        val borrador = withContext(io) { borradores.leer(ruta) }
        val doc = when {
            borrador == null -> Documento(ruta, texto, disco.modificado, sucio = false)
            borrador.texto == texto -> {
                withContext(io) { borradores.borrar(ruta) }
                Documento(ruta, texto, disco.modificado, sucio = false)
            }
            borrador.base == disco.modificado ->
                Documento(ruta, borrador.texto, disco.modificado, sucio = true, recuperado = true)
            else -> Documento(ruta, borrador.texto, borrador.base, sucio = true, recuperado = true, conflicto = true)
        }
        // Otro abrir del mismo archivo pudo terminar antes: se queda el primero.
        _documentos.value[ruta]?.let { return Apertura.Abierto(it) }
        _documentos.update { it + (ruta to doc) }
        if (doc.sucio && !doc.conflicto) programarGuardado(ruta)
        return Apertura.Abierto(doc)
    }

    fun editar(ruta: String, texto: String) {
        val doc = _documentos.value[ruta] ?: return
        if (doc.texto == texto) return
        actualizar(ruta) { it.copy(texto = texto, sucio = true) }
        programarBorrador(ruta)
        if (!doc.conflicto) programarGuardado(ruta)
    }

    suspend fun guardar(ruta: String) {
        esperasGuardado.remove(ruta)?.cancel()
        guardarAhora(ruta)
    }

    suspend fun guardarTodo() {
        _documentos.value.values.filter { it.sucio }.forEach { guardar(it.ruta) }
    }

    /** El vigilante avisó de que [ruta] cambió en el disco (puede ser nuestro propio guardado). */
    suspend fun cambioExterno(ruta: String) = escritura.withLock {
        if (_documentos.value[ruta] == null) return@withLock
        val disco = try {
            archivos.leer(ruta)
        } catch (e: ErrorPuente) {
            if (e.codigo == "NO_EXISTE") actualizar(ruta) { it.copy(error = "Este archivo se borró fuera del editor.") }
            return@withLock
        }
        // Se decide con el documento de ahora: mientras se leía, el usuario pudo teclear.
        val doc = _documentos.value[ruta] ?: return@withLock
        if (disco.modificado == doc.base) return@withLock
        val texto = disco.texto ?: return@withLock
        when {
            texto == doc.texto -> {
                actualizar(ruta) { it.copy(base = disco.modificado, sucio = it.texto != texto) }
                if (_documentos.value[ruta]?.sucio == false) withContext(io) { borradores.borrar(ruta) }
            }
            !doc.sucio -> actualizar(ruta) {
                it.copy(texto = texto, base = disco.modificado, error = null, revisionDisco = it.revisionDisco + 1)
            }
            else -> actualizar(ruta) { it.copy(conflicto = true) }
        }
    }

    /** Resuelve un conflicto: escribir lo del editor encima, o quedarse con lo del disco. */
    suspend fun resolver(ruta: String, conservarMio: Boolean) = escritura.withLock {
        val doc = _documentos.value[ruta] ?: return@withLock
        try {
            if (conservarMio) {
                val nuevo = archivos.escribir(ruta, doc.texto, null)
                val limpio = _documentos.value[ruta]?.texto == doc.texto
                actualizar(ruta) { it.copy(base = nuevo, conflicto = false, sucio = !limpio, error = null) }
                if (limpio) withContext(io) { borradores.borrar(ruta) }
            } else {
                val disco = archivos.leer(ruta)
                actualizar(ruta) {
                    it.copy(
                        texto = disco.texto ?: it.texto,
                        base = disco.modificado,
                        sucio = false,
                        conflicto = false,
                        error = null,
                        revisionDisco = it.revisionDisco + 1,
                    )
                }
                withContext(io) { borradores.borrar(ruta) }
            }
        } catch (e: ErrorPuente) {
            actualizar(ruta) { it.copy(error = e.message) }
        }
    }

    fun descartarRecuperado(ruta: String) = actualizar(ruta) { it.copy(recuperado = false) }

    /** Guarda (si puede) y deja de seguir el archivo. Si no se pudo guardar, el borrador se queda. */
    suspend fun cerrar(ruta: String) {
        cancelarEsperas(ruta)
        guardarAhora(ruta)
        escribirBorrador(ruta)
        _documentos.update { it - ruta }
    }

    /** Un archivo o carpeta se renombró: los documentos y borradores lo siguen. */
    fun renombrado(desde: String, hasta: String) {
        val afectados = _documentos.value.keys.filter { estaDentro(it, desde) }
        // Los borradores de archivos cerrados también siguen al renombrado.
        runCatching { borradores.moverBajo(desde, hasta) }
        afectados.forEach { viejo ->
            val nuevo = hasta + viejo.removePrefix(desde)
            val pendiente = esperasGuardado.containsKey(viejo)
            cancelarEsperas(viejo)
            _documentos.update { mapa ->
                val doc = mapa.getValue(viejo)
                mapa - viejo + (nuevo to doc.copy(ruta = nuevo))
            }
            if (pendiente) programarGuardado(nuevo)
        }
    }

    /** Se borró [ruta] (archivo o carpeta): se olvidan sus documentos y borradores. */
    fun olvidarBajo(ruta: String) {
        _documentos.value.keys.filter { estaDentro(it, ruta) }.forEach { r ->
            cancelarEsperas(r)
            _documentos.update { it - r }
        }
        runCatching { borradores.borrarBajo(ruta) }
    }

    private suspend fun guardarAhora(ruta: String) = escritura.withLock {
        val doc = _documentos.value[ruta] ?: return@withLock
        if (!doc.sucio || doc.conflicto) return@withLock
        val texto = doc.texto
        actualizar(ruta) { it.copy(guardando = true) }
        try {
            val nuevo = archivos.escribir(ruta, texto, doc.base)
            val limpio = _documentos.value[ruta]?.texto == texto
            actualizar(ruta) { it.copy(base = nuevo, sucio = !limpio, guardando = false, error = null) }
            if (limpio) {
                esperasBorrador.remove(ruta)?.cancel()
                esperasMaximas.remove(ruta)?.cancel()
                runCatching { withContext(io) { borradores.borrar(ruta) } }
            }
        } catch (e: ErrorPuente) {
            actualizar(ruta) {
                if (e.codigo == "CONFLICTO") it.copy(conflicto = true, guardando = false)
                else it.copy(error = "No se pudo guardar: ${e.message}", guardando = false)
            }
            escribirBorrador(ruta)
        } finally {
            if (_documentos.value[ruta]?.guardando == true) actualizar(ruta) { it.copy(guardando = false) }
        }
    }

    /** El borrador no se aplaza con cada tecla: sale como mucho [retardoBorrador] después del primer cambio. */
    private fun programarBorrador(ruta: String) {
        if (esperasBorrador[ruta]?.isActive == true) return
        lateinit var espera: Job
        espera = scope.launch {
            delay(retardoBorrador)
            if (esperasBorrador[ruta] === espera) esperasBorrador.remove(ruta)
            escribirBorrador(ruta)
        }
        esperasBorrador[ruta] = espera
    }

    /** Guarda tras una pausa de [retardoGuardado], o a los [retardoMaximo] si no se para de teclear. */
    private fun programarGuardado(ruta: String) {
        esperasGuardado.remove(ruta)?.cancel()
        lateinit var espera: Job
        espera = scope.launch {
            delay(retardoGuardado)
            if (esperasGuardado[ruta] === espera) esperasGuardado.remove(ruta)
            guardarAhora(ruta)
        }
        esperasGuardado[ruta] = espera
        if (esperasMaximas[ruta]?.isActive != true) {
            lateinit var maxima: Job
            maxima = scope.launch {
                delay(retardoMaximo)
                if (esperasMaximas[ruta] === maxima) esperasMaximas.remove(ruta)
                guardarAhora(ruta)
            }
            esperasMaximas[ruta] = maxima
        }
    }

    private suspend fun escribirBorrador(ruta: String) {
        val doc = _documentos.value[ruta] ?: return
        if (!doc.sucio) return
        runCatching { withContext(io) { borradores.guardar(Borrador(ruta, doc.base, doc.texto)) } }
    }

    private fun cancelarEsperas(ruta: String) {
        esperasBorrador.remove(ruta)?.cancel()
        esperasGuardado.remove(ruta)?.cancel()
        esperasMaximas.remove(ruta)?.cancel()
    }

    private fun actualizar(ruta: String, cambio: (Documento) -> Documento) {
        _documentos.update { mapa -> mapa[ruta]?.let { mapa + (ruta to cambio(it)) } ?: mapa }
    }
}
