package dev.colmenide.app.git

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.colmenide.app.Almacen
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface Cifrador {
    fun cifrar(datos: ByteArray): ByteArray
    fun descifrar(datos: ByteArray): ByteArray
}

/** AES-256-GCM con una clave del Android Keystore (no sale del teléfono). Salida: IV (12 bytes) + cifrado. */
class CifradorKeystore(private val alias: String = "colmenide_git") : Cifrador {
    private fun clave(): SecretKey {
        val almacen = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (almacen.getKey(alias, null) as? SecretKey)?.let { return it }
        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generador.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generador.generateKey()
    }

    override fun cifrar(datos: ByteArray): ByteArray {
        val cifrado = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, clave()) }
        return cifrado.iv + cifrado.doFinal(datos)
    }

    override fun descifrar(datos: ByteArray): ByteArray {
        val cifrado = Cipher.getInstance("AES/GCM/NoPadding")
        cifrado.init(Cipher.DECRYPT_MODE, clave(), GCMParameterSpec(128, datos, 0, 12))
        return cifrado.doFinal(datos, 12, datos.size - 12)
    }
}

@Serializable
private data class Guardadas(val u: String, val t: String, val h: String = "github.com")

/** Usuario y token de Git, cifrados en las preferencias privadas de la app. */
class AlmacenCredenciales(private val almacen: Almacen, private val cifrador: Cifrador) {
    private val json = Json { ignoreUnknownKeys = true }

    /** `false` si no se pudo cifrar (algunos teléfonos tienen el Keystore roto); no se guarda nada. */
    fun guardar(c: Credenciales): Boolean = runCatching {
        val claro = json.encodeToString(Guardadas.serializer(), Guardadas(c.usuario, c.token, c.host)).toByteArray(Charsets.UTF_8)
        almacen.escribir(CLAVE, Base64.getEncoder().encodeToString(cifrador.cifrar(claro)))
    }.isSuccess

    /** Las credenciales guardadas, o `null` si no hay o no se pueden descifrar (p. ej. se borró la clave). */
    fun leer(): Credenciales? {
        val guardado = almacen.leer(CLAVE) ?: return null
        return runCatching {
            val claro = cifrador.descifrar(Base64.getDecoder().decode(guardado))
            val g = json.decodeFromString(Guardadas.serializer(), claro.toString(Charsets.UTF_8))
            Credenciales(g.u, g.t, g.h)
        }.getOrNull()
    }

    fun borrar() = almacen.escribir(CLAVE, null)

    companion object {
        const val CLAVE = "git_credenciales"
    }
}
