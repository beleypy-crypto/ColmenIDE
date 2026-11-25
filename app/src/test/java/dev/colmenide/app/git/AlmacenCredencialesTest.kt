package dev.colmenide.app.git

import dev.colmenide.app.AlmacenMemoria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AlmacenCredencialesTest {
    /** Cifrador de prueba: invierte y aplica XOR (lo justo para que no quede el texto en claro). */
    private object CifradorFalso : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.reversedArray().map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun descifrar(datos: ByteArray) = datos.map { (it.toInt() xor 0x5A).toByte() }.toByteArray().reversedArray()
    }

    private val almacen = AlmacenMemoria()
    private val credenciales = AlmacenCredenciales(almacen, CifradorFalso)

    @Test fun test_guardar_leer_borrar() {
        assertNull(credenciales.leer())
        credenciales.guardar(Credenciales("yo", "ghp_abc123"))
        assertEquals(Credenciales("yo", "ghp_abc123"), credenciales.leer())
        credenciales.borrar()
        assertNull(credenciales.leer())
    }

    @Test fun test_el_token_no_se_guarda_en_claro() {
        credenciales.guardar(Credenciales("mi-usuario", "ghp_SECRETO_123"))
        val guardado = almacen.leer(AlmacenCredenciales.CLAVE)!!
        assertFalse(guardado.contains("ghp_SECRETO_123"))
        assertFalse(guardado.contains("mi-usuario"))
        assertFalse(Credenciales("a", "ghp_SECRETO_123").toString().contains("SECRETO"))
    }

    @Test fun test_datos_estropeados_dan_null() {
        almacen.escribir(AlmacenCredenciales.CLAVE, "no es base64 !!")
        assertNull(credenciales.leer())
        almacen.escribir(AlmacenCredenciales.CLAVE, "AAAA")
        assertNull(credenciales.leer())
    }

    @Test fun test_usuario_con_dos_puntos_y_token_con_simbolos() {
        val c = Credenciales("yo:mismo ñ", "t0k:en/+=\n\"x")
        credenciales.guardar(c)
        assertEquals(c, credenciales.leer())
    }

    @Test fun test_host_se_guarda_y_por_defecto_es_github() {
        credenciales.guardar(Credenciales("yo", "t", host = "gitlab.com"))
        assertEquals("gitlab.com", credenciales.leer()!!.host)
        assertEquals("github.com", Credenciales("yo", "t").host)
    }

    @Test fun test_si_el_keystore_falla_no_se_cierra_la_app() {
        val roto = AlmacenCredenciales(almacen, object : Cifrador {
            override fun cifrar(datos: ByteArray): ByteArray = throw java.security.KeyStoreException("sin keystore")
            override fun descifrar(datos: ByteArray): ByteArray = throw java.security.KeyStoreException("sin keystore")
        })
        assertFalse(roto.guardar(Credenciales("yo", "t")))
        assertNull(roto.leer())
    }
}
