package dev.colmenide.app

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.ErrorPuente
import dev.colmenide.app.puente.Evento
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertTrue

/** Canal de pruebas cuyo cliente se puede cambiar, como cuando la app reconecta. */
@OptIn(ExperimentalCoroutinesApi::class)
class CanalCambiable(private val puente: PuenteDePrueba.EnMarcha) : CanalPuente {
    val actual = MutableStateFlow<ClientePuente?>(null)
    val creados = mutableListOf<ClientePuenteOkHttp>()

    override suspend fun llamar(metodo: String, params: JsonObject): JsonObject =
        (actual.value ?: throw ErrorPuente("DESCONECTADO", "sin conexión")).llamar(metodo, params)

    override val eventos: Flow<Evento> = actual.flatMapLatest { it?.eventos ?: emptyFlow() }
    override val clientes: Flow<ClientePuente> = actual.filterNotNull()

    /** Cierra el cliente actual (si hay) y conecta uno nuevo. */
    suspend fun reconectar(pausaMs: Long = 0) {
        actual.value?.cerrar()
        if (pausaMs > 0) kotlinx.coroutines.delay(pausaMs)
        val c = ClientePuenteOkHttp(puente.puerto, puente.token)
        assertTrue(c.conectar())
        creados += c
        actual.value = c
    }

    fun cerrarTodo() = creados.forEach { it.cerrar() }
}
