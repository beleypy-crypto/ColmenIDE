package dev.colmenide.app

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Envuelve un canal y hace fallar las próximas N llamadas a los métodos indicados. */
class CanalConFallos(private val base: CanalPuente) : CanalPuente by base {
    private val fallos = ConcurrentHashMap<String, AtomicInteger>()

    fun fallar(metodo: String, veces: Int, codigo: String = "DESCONECTADO") {
        fallos[metodo] = AtomicInteger(veces)
        codigos[metodo] = codigo
    }

    private val codigos = ConcurrentHashMap<String, String>()

    override suspend fun llamar(metodo: String, params: JsonObject): JsonObject {
        val quedan = fallos[metodo]
        if (quedan != null && quedan.getAndDecrement() > 0) {
            throw ErrorPuente(codigos[metodo] ?: "DESCONECTADO", "fallo de prueba en $metodo")
        }
        return base.llamar(metodo, params)
    }
}
