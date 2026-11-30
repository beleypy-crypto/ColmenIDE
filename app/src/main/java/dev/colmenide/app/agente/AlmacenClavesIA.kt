package dev.colmenide.app.agente

import dev.colmenide.app.Almacen
import dev.colmenide.app.git.Cifrador
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.Base64

/**
 * Las claves de API de los proveedores de IA, cifradas con el Keystore (igual que el token de Git).
 * Nunca se guardan, registran ni muestran en claro: la interfaz solo sabe si [hay] una.
 */
class AlmacenClavesIA(private val almacen: Almacen, private val cifrador: Cifrador) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializador = MapSerializer(String.serializer(), String.serializer())

    private fun todas(): Map<String, String> {
        val guardado = almacen.leer(CLAVE) ?: return emptyMap()
        return runCatching {
            val claro = cifrador.descifrar(Base64.getDecoder().decode(guardado))
            json.decodeFromString(serializador, claro.toString(Charsets.UTF_8))
        }.getOrDefault(emptyMap())
    }

    fun leer(proveedorId: String): String? = todas()[proveedorId]?.takeIf { it.isNotBlank() }

    fun hay(proveedorId: String): Boolean = leer(proveedorId) != null

    /** `false` si la clave está en blanco o no se pudo cifrar (Keystore roto): entonces no se guarda nada. */
    fun guardar(proveedorId: String, clave: String): Boolean {
        val limpia = clave.trim()
        if (limpia.isEmpty()) return false
        return runCatching { escribir(todas() + (proveedorId to limpia)) }.isSuccess
    }

    fun borrar(proveedorId: String) {
        runCatching { escribir(todas() - proveedorId) }
    }

    private fun escribir(mapa: Map<String, String>) {
        if (mapa.isEmpty()) {
            almacen.escribir(CLAVE, null)
            return
        }
        val claro = json.encodeToString(serializador, mapa).toByteArray(Charsets.UTF_8)
        almacen.escribir(CLAVE, Base64.getEncoder().encodeToString(cifrador.cifrar(claro)))
    }

    companion object {
        const val CLAVE = "ia_claves"
    }
}
