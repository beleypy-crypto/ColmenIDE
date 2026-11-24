package dev.colmenide.app.puente

import dev.colmenide.app.Preferencias
import dev.colmenide.app.termux.GuionesTermux
import dev.colmenide.app.termux.PeticionTermux
import dev.colmenide.app.termux.ResultadoTermux
import dev.colmenide.app.termux.Termux
import dev.colmenide.app.termux.pista
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.jsonPrimitive
import java.security.SecureRandom
import kotlin.time.Duration.Companion.seconds

sealed interface EstadoPuente {
    data object SinComprobar : EstadoPuente
    data class Trabajando(val paso: String) : EstadoPuente
    data class Listo(val version: String) : EstadoPuente
    data class Fallo(val mensaje: String, val pista: String) : EstadoPuente
}

/** Se asegura de que el puente esté instalado, en marcha, actualizado y conectado. */
class GestorPuente(
    private val termux: Termux,
    private val empaquetado: PuenteEmpaquetado,
    private val fabrica: (token: String) -> ClientePuente,
    private val preferencias: Preferencias,
    private val registro: (String) -> Unit,
) {
    private val _estado = MutableStateFlow<EstadoPuente>(EstadoPuente.SinComprobar)
    val estado: StateFlow<EstadoPuente> = _estado.asStateFlow()

    var cliente: ClientePuente? = null
        private set

    private val candado = Mutex()

    suspend fun asegurar(): EstadoPuente = candado.withLock {
        val token = tokenGuardado()
        val esperada = empaquetado.version()
        paso("Conectando con el puente")
        val actual = conectar(token)
        if (actual != null) {
            val version = versionDe(actual)
            if (version == esperada) return@withLock listo(actual, version)
            registro("El puente en marcha es la versión $version; se actualiza a la $esperada.")
            actual.cerrar()
        } else {
            registro("No hay puente en marcha.")
        }
        instalarYArrancar(token, esperada)
    }

    suspend fun reinstalar(): EstadoPuente = candado.withLock {
        cliente?.cerrar()
        cliente = null
        instalarYArrancar(tokenGuardado(), empaquetado.version())
    }

    private suspend fun instalarYArrancar(token: String, version: String): EstadoPuente {
        paso("Instalando el puente $version en Termux")
        val instalado = termux.ejecutar(
            PeticionTermux(
                GuionesTermux.instalarPuente(version),
                entrada = GuionesTermux.entradaInstalar(token, empaquetado.pyz()),
                etiqueta = "ColmenIDE: instalar el puente",
            ),
            60.seconds,
        )
        if (!(instalado is ResultadoTermux.Terminado && instalado.codigo == 0)) {
            return fallo("No se pudo instalar el puente en Termux.", pista(instalado))
        }
        termux.ejecutar(PeticionTermux(GuionesTermux.detenerPuente(), etiqueta = "ColmenIDE: detener el puente"), 15.seconds)

        paso("Arrancando el puente")
        val arranque = termux.ejecutar(
            PeticionTermux(GuionesTermux.arrancarPuente(), etiqueta = "ColmenIDE: puente"),
            3.seconds,
        )
        when {
            arranque == ResultadoTermux.TiempoAgotado -> registro("El puente sigue en marcha (esperado).")
            arranque is ResultadoTermux.Terminado && arranque.codigo == 3 -> registro("El puente ya estaba en marcha.")
            arranque is ResultadoTermux.Terminado -> {
                val detalle = arranque.stderr.trim().lines().lastOrNull().orEmpty()
                return fallo("El puente se detuvo al arrancar: $detalle", pista(arranque))
            }
            else -> return fallo("Termux no pudo arrancar el puente.", pista(arranque))
        }

        paso("Conectando con el puente")
        repeat(INTENTOS) { intento ->
            val nuevo = conectar(token)
            if (nuevo != null) return listo(nuevo, versionDe(nuevo))
            registro("Intento ${intento + 1} de $INTENTOS: todavía no responde.")
            delay(700)
        }
        return fallo(
            "No se pudo conectar con el puente.",
            "Abre Termux, mira si muestra algún error y luego pulsa «Reconectar».",
        )
    }

    private suspend fun conectar(token: String): ClientePuente? {
        val nuevo = fabrica(token)
        return if (nuevo.conectar()) nuevo else null
    }

    private suspend fun versionDe(c: ClientePuente): String =
        runCatching { c.llamar("puente.info")["version"]?.jsonPrimitive?.content }.getOrNull() ?: "desconocida"

    private fun tokenGuardado(): String =
        preferencias.token ?: ByteArray(32).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
            .also { preferencias.token = it; registro("Se creó un token nuevo para el puente.") }

    private fun paso(texto: String) {
        registro(texto)
        _estado.value = EstadoPuente.Trabajando(texto)
    }

    private fun listo(c: ClientePuente, version: String): EstadoPuente {
        cliente = c
        registro("Puente listo (versión $version).")
        return EstadoPuente.Listo(version).also { _estado.value = it }
    }

    private fun fallo(mensaje: String, pista: String): EstadoPuente {
        registro("$mensaje $pista")
        return EstadoPuente.Fallo(mensaje, pista).also { _estado.value = it }
    }

    companion object {
        private const val INTENTOS = 10
    }
}
