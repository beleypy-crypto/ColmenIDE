package dev.colmenide.app.termux

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.time.Duration

/** Un comando de bash para ejecutar en Termux con RUN_COMMAND. */
data class PeticionTermux(
    val argumentos: List<String>,
    val entrada: String? = null,
    val segundoPlano: Boolean = true,
    val etiqueta: String,
    /** Solo con `segundoPlano = false`: qué hace Termux con la sesión nueva (`3` = no abrir su pantalla ni cambiar de sesión). */
    val accionSesion: String? = null,
)

sealed interface ResultadoTermux {
    data class Terminado(val codigo: Int, val stdout: String, val stderr: String) : ResultadoTermux
    data class FalloTermux(val err: Int, val mensaje: String) : ResultadoTermux
    data object TiempoAgotado : ResultadoTermux
}

interface Termux {
    fun instalado(): Boolean
    fun tienePermiso(): Boolean
    suspend fun ejecutar(peticion: PeticionTermux, espera: Duration): ResultadoTermux
}

/**
 * Ejecuciones pendientes de RUN_COMMAND: cada una tiene un id (que también es el requestCode del
 * PendingIntent) y espera el Bundle "result" que Termux devuelve.
 */
class EsperaResultados {
    // Base aleatoria: Android conserva los PendingIntent de procesos anteriores de la app, y un id
    // repetido recibiría el resultado de un comando viejo (p. ej. el del puente que sigue en marcha).
    private val siguiente = AtomicInteger(Random.nextInt(1, 2_000_000) * 1000)
    private val esperas = ConcurrentHashMap<Int, CompletableDeferred<ResultadoTermux>>()

    fun nuevaEjecucion(): Int {
        val id = siguiente.incrementAndGet()
        esperas[id] = CompletableDeferred()
        return id
    }

    fun entregar(id: Int, valores: Map<String, Any?>) {
        esperas[id]?.complete(convertir(valores))
    }

    suspend fun esperar(id: Int, espera: Duration): ResultadoTermux {
        val pendiente = esperas[id] ?: return ResultadoTermux.TiempoAgotado
        return try {
            withTimeout(espera) { pendiente.await() }
        } catch (e: TimeoutCancellationException) {
            ResultadoTermux.TiempoAgotado
        } finally {
            esperas.remove(id)
        }
    }

    companion object {
        /** Termux usa -1 (Activity.RESULT_OK) como "sin error"; algunas versiones usan 0. */
        fun convertir(valores: Map<String, Any?>): ResultadoTermux {
            val err = (valores["err"] as? Number)?.toInt() ?: -1
            if (err != -1 && err != 0) {
                return ResultadoTermux.FalloTermux(err, valores["errmsg"]?.toString().orEmpty())
            }
            return ResultadoTermux.Terminado(
                codigo = (valores["exitCode"] as? Number)?.toInt() ?: -1,
                stdout = valores["stdout"]?.toString().orEmpty(),
                stderr = valores["stderr"]?.toString().orEmpty(),
            )
        }
    }
}

/** Explicación en español para el usuario de por qué falló un comando de Termux. */
fun pista(resultado: ResultadoTermux): String = when (resultado) {
    ResultadoTermux.TiempoAgotado ->
        "Termux no respondió. Ábrelo una vez y comprueba que «allow-external-apps» está activado."
    is ResultadoTermux.FalloTermux ->
        "Termux no pudo ejecutar el comando: ${resultado.mensaje.ifBlank { "error ${resultado.err}" }}. " +
            "Comprueba que «allow-external-apps» está activado y que ColmenIDE tiene el permiso de Termux."
    is ResultadoTermux.Terminado ->
        if (resultado.codigo == 0) ""
        else "El comando terminó con el código ${resultado.codigo}." +
            resultado.stderr.trim().lines().takeLast(5).joinToString("\n").let { if (it.isBlank()) "" else "\n$it" }
}

/** Prefijo de los extras de RUN_COMMAND: Termux espera "com.termux.RUN_COMMAND_PATH", etc. (con guion bajo). */
private const val PREFIJO_EXTRA = "com.termux.RUN_COMMAND_"

/** Extras del intent RUN_COMMAND, con los nombres exactos que lee RunCommandService de Termux. */
fun extrasRunCommand(peticion: PeticionTermux, alTerminar: Any): Map<String, Any?> = buildMap {
    put("${PREFIJO_EXTRA}PATH", GuionesTermux.BASH)
    put("${PREFIJO_EXTRA}ARGUMENTS", peticion.argumentos.toTypedArray())
    put("${PREFIJO_EXTRA}BACKGROUND", peticion.segundoPlano)
    put("${PREFIJO_EXTRA}COMMAND_LABEL", peticion.etiqueta)
    put("${PREFIJO_EXTRA}PENDING_INTENT", alTerminar)
    peticion.entrada?.let { put("${PREFIJO_EXTRA}STDIN", it) }
    if (!peticion.segundoPlano) peticion.accionSesion?.let { put("${PREFIJO_EXTRA}SESSION_ACTION", it) }
}
