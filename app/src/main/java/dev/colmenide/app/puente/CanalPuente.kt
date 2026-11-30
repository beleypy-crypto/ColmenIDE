package dev.colmenide.app.puente

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonObject

/** Acceso al puente para el resto de la app: siempre con el cliente conectado en cada momento. */
interface CanalPuente {
    /** Llama a un método del puente. Lanza [ErrorPuente] (`DESCONECTADO` si no hay conexión). */
    suspend fun llamar(metodo: String, params: JsonObject = JsonObject(emptyMap())): JsonObject

    /** Eventos del cliente conectado en cada momento. */
    val eventos: Flow<Evento>

    /** Cada cliente nuevo que queda conectado (para volver a vigilar carpetas o adjuntar sesiones). */
    val clientes: Flow<ClientePuente>
}

/** Canal de la app: usa el cliente del [GestorPuente] y, si no hay conexión, intenta conectar una vez. */
class PuenteCompartido(private val gestor: GestorPuente) : CanalPuente {
    @OptIn(ExperimentalCoroutinesApi::class)
    override val eventos: Flow<Evento> = gestor.clienteActual.flatMapLatest { it?.eventos ?: emptyFlow() }

    override val clientes: Flow<ClientePuente> = gestor.clienteActual.filterNotNull()

    override suspend fun llamar(metodo: String, params: JsonObject): JsonObject {
        val cliente = clienteListo()
        try {
            return cliente.llamar(metodo, params)
        } catch (e: ErrorPuente) {
            // La conexión se cayó justo en esta llamada (el teléfono durmió el puente, p. ej.). Si es una lectura
            // se repite una vez con la conexión nueva; lo que cambia cosas no, porque quizá sí llegó a hacerse.
            // (Solo aquí: si el propio intento de conectar falla, `clienteListo` ya lo dijo y no se repite.)
            if (e.codigo != "DESCONECTADO" || metodo !in LECTURAS) throw e
            return clienteListo().llamar(metodo, params)
        }
    }

    /** El cliente conectado, o lo conecta (arrancando el puente si hace falta). Lanza `DESCONECTADO` si no se puede. */
    private suspend fun clienteListo(): ClientePuente = conectado() ?: run {
        val estado = gestor.asegurar()
        conectado() ?: throw ErrorPuente(
            "DESCONECTADO",
            (estado as? EstadoPuente.Fallo)?.mensaje ?: "No hay conexión con el puente.",
        )
    }

    private fun conectado(): ClientePuente? =
        gestor.clienteActual.value?.takeIf { it.estado.value == EstadoConexion.Conectado }

    private companion object {
        /** Llamadas que no cambian nada: repetirlas es seguro. */
        val LECTURAS = setOf(
            "archivos.listar", "archivos.leer", "archivos.buscar", "archivos.indice",
            "git.estado", "git.ramas", "git.diff",
            "paquetes.catalogo", "paquetes.diagnostico", "puente.info", "sesiones.listar",
        )
    }
}

/** Canal sobre un cliente ya conectado (pruebas y usos sencillos). */
class CanalDeCliente(private val cliente: ClientePuente) : CanalPuente {
    override suspend fun llamar(metodo: String, params: JsonObject): JsonObject = cliente.llamar(metodo, params)
    override val eventos: Flow<Evento> get() = cliente.eventos
    override val clientes: Flow<ClientePuente> = flowOf(cliente)
}
