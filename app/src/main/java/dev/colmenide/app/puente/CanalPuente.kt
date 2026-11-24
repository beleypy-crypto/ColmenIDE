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
        val cliente = conectado() ?: run {
            val estado = gestor.asegurar()
            conectado() ?: throw ErrorPuente(
                "DESCONECTADO",
                (estado as? EstadoPuente.Fallo)?.mensaje ?: "No hay conexión con el puente.",
            )
        }
        return cliente.llamar(metodo, params)
    }

    private fun conectado(): ClientePuente? =
        gestor.clienteActual.value?.takeIf { it.estado.value == EstadoConexion.Conectado }
}

/** Canal sobre un cliente ya conectado (pruebas y usos sencillos). */
class CanalDeCliente(private val cliente: ClientePuente) : CanalPuente {
    override suspend fun llamar(metodo: String, params: JsonObject): JsonObject = cliente.llamar(metodo, params)
    override val eventos: Flow<Evento> get() = cliente.eventos
    override val clientes: Flow<ClientePuente> = flowOf(cliente)
}
