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
    data class Fallo(val mensaje: String, val pista: String, val termuxNoResponde: Boolean = false) : EstadoPuente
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

    private val _clienteActual = MutableStateFlow<ClientePuente?>(null)

    /** El cliente conectado más reciente (cambia con cada reconexión). */
    val clienteActual: StateFlow<ClientePuente?> = _clienteActual.asStateFlow()

    private val candado = Mutex()

    suspend fun asegurar(): EstadoPuente = candado.withLock {
        val token = tokenGuardado()
        val esperada = empaquetado.version()
        cliente?.takeIf { it.estado.value == EstadoConexion.Conectado }?.let { actual ->
            val version = versionDe(actual)
            if (version == esperada) return@withLock listo(actual, version)
        }
        paso("Conectando con el puente")
        val nuevo = conectar(token)
        if (nuevo != null) {
            val version = versionDe(nuevo)
            if (version == esperada) return@withLock listo(nuevo, version)
            registro("El puente en marcha es la versión $version; se actualiza a la $esperada.")
            nuevo.cerrar()
        } else {
            registro("No responde el puente; se intenta arrancarlo sin reinstalar.")
            arrancarSinReinstalar(token, esperada)?.let { return@withLock it }
        }
        instalarYArrancar(token, esperada)
    }

    /**
     * Arranca el puente ya instalado sin detener nada: si estaba en marcha (o arranca) y responde
     * con la versión esperada, las terminales abiertas siguen vivas. `null` si hay que reinstalar.
     */
    private suspend fun arrancarSinReinstalar(token: String, version: String): EstadoPuente? {
        paso("Arrancando el puente")
        val arranque = termux.ejecutar(peticionDeArranque(), 3.seconds)
        registro("Resultado de arrancar: ${describir(arranque)}")
        val enMarcha = arranque == ResultadoTermux.TiempoAgotado || (arranque is ResultadoTermux.Terminado && arranque.codigo == 3)
        // Solo si Python no encuentra el puente instalado se reinstala ya. Cualquier otro resultado raro no
        // prueba que el puente esté muerto (el teléfono puede tenerlo dormido): se le da tiempo a responder.
        val noInstalado = arranque is ResultadoTermux.Terminado && arranque.codigo == 2
        if (!enMarcha && noInstalado) return null
        paso("Conectando con el puente")
        repeat(INTENTOS) {
            val nuevo = conectar(token)
            if (nuevo != null) {
                val actual = versionDe(nuevo)
                if (actual == version) return listo(nuevo, actual)
                registro("Responde la versión $actual; se actualiza a la $version.")
                nuevo.cerrar()
                return null
            }
            delay(700)
        }
        registro("El puente no responde; se reinstala y se reinicia.")
        return null
    }

    suspend fun reinstalar(): EstadoPuente = candado.withLock {
        cliente?.cerrar()
        cliente = null
        _clienteActual.value = null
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
            val noResponde = instalado is ResultadoTermux.TiempoAgotado || instalado is ResultadoTermux.FalloTermux
            return fallo("No se pudo instalar el puente en Termux.", pista(instalado), noResponde)
        }
        termux.ejecutar(PeticionTermux(GuionesTermux.detenerPuente(), etiqueta = "ColmenIDE: detener el puente"), 15.seconds)

        paso("Arrancando el puente")
        val arranque = termux.ejecutar(peticionDeArranque(), 3.seconds)
        var salidaInesperada: ResultadoTermux.Terminado? = null
        when {
            arranque == ResultadoTermux.TiempoAgotado -> registro("El puente sigue en marcha (esperado).")
            arranque is ResultadoTermux.Terminado && arranque.codigo == 3 -> registro("El puente ya estaba en marcha.")
            arranque is ResultadoTermux.Terminado -> {
                // Puede ser un resultado viejo o una salida real: se comprueba si responde antes de fallar.
                registro("El puente terminó con el código ${arranque.codigo} al arrancar; se comprueba si responde.")
                salidaInesperada = arranque
            }
            else -> return fallo("Termux no pudo arrancar el puente.", pista(arranque), termuxNoResponde = true)
        }

        paso("Conectando con el puente")
        val intentos = if (salidaInesperada != null) 2 else INTENTOS
        repeat(intentos) { intento ->
            val nuevo = conectar(token)
            if (nuevo != null) {
                val actual = versionDe(nuevo)
                if (actual == version) return listo(nuevo, actual)
                registro("Todavía responde la versión $actual; se espera a que termine.")
                nuevo.cerrar()
            } else {
                registro("Intento ${intento + 1} de $intentos: todavía no responde.")
            }
            delay(700)
        }

        val registroPuente = ultimasLineasDelPuente()
        val final = if (registroPuente.isBlank()) "" else "\nÚltimas líneas del registro del puente:\n$registroPuente"
        if (salidaInesperada != null) {
            val detalle = salidaInesperada.stderr.trim().lines().lastOrNull().orEmpty()
            return fallo(
                "El puente se detuvo al arrancar: ${explicarSalida(salidaInesperada.codigo)}." +
                    (if (detalle.isBlank()) "" else "\n$detalle") + final,
                "Pulsa «Copiar registro» y envíalo. También puedes probar «Reinstalar el puente».",
            )
        }
        return fallo(
            "No se pudo conectar con el puente.$final",
            "Pulsa «Copiar registro» y envíalo. También puedes probar «Reinstalar el puente».",
        )
    }

    /** Cómo se lanza el puente: tarea en segundo plano, o (experimental, a petición del usuario) sesión de Termux. */
    private fun peticionDeArranque(): PeticionTermux {
        val sesion = preferencias.puenteEnSesion
        return PeticionTermux(
            GuionesTermux.arrancarPuente(),
            segundoPlano = !sesion,
            etiqueta = "ColmenIDE: puente",
            accionSesion = if (sesion) "3" else null,
        )
    }

    private fun describir(r: ResultadoTermux): String = when (r) {
        ResultadoTermux.TiempoAgotado -> "sigue en marcha (sin respuesta inmediata)"
        is ResultadoTermux.Terminado -> "terminó con el código ${r.codigo}${r.stderr.trim().lines().lastOrNull()?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}"
        is ResultadoTermux.FalloTermux -> "Termux falló (${r.err}): ${r.mensaje}"
    }

    private suspend fun ultimasLineasDelPuente(): String {
        val r = termux.ejecutar(
            PeticionTermux(GuionesTermux.leerRegistroPuente(5), etiqueta = "ColmenIDE: leer registro"),
            10.seconds,
        )
        return (r as? ResultadoTermux.Terminado)?.stdout?.trim().orEmpty()
    }

    private suspend fun conectar(token: String): ClientePuente? {
        val nuevo = fabrica(token)
        if (nuevo.conectar()) return nuevo
        (nuevo.estado.value as? EstadoConexion.Error)?.let { registro("No se pudo conectar: ${it.mensaje}") }
        nuevo.cerrar()
        return null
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
        if (cliente !== c) cliente?.cerrar()
        cliente = c
        _clienteActual.value = c
        registro("Puente listo (versión $version).")
        return EstadoPuente.Listo(version).also { _estado.value = it }
    }

    private fun fallo(mensaje: String, pista: String, termuxNoResponde: Boolean = false): EstadoPuente {
        registro("$mensaje $pista")
        return EstadoPuente.Fallo(mensaje, pista, termuxNoResponde).also { _estado.value = it }
    }

    /** Códigos de salida del puente (puente/README.md) en palabras. */
    private fun explicarSalida(codigo: Int): String = when (codigo) {
        1 -> "error interno del puente"
        2 -> "el puente recibió opciones no válidas"
        4 -> "problema con el archivo del token (vacío o con permisos abiertos)"
        126, 127 -> "no se encontró Python (python3); repite el paso «Instala Python, uv y Git»"
        else -> "terminó con el código $codigo"
    }

    companion object {
        private const val INTENTOS = 10
    }
}
