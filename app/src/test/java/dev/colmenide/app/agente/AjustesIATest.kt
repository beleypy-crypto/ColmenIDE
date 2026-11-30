package dev.colmenide.app.agente

import dev.colmenide.app.AlmacenMemoria
import dev.colmenide.app.git.Cifrador
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AjustesIATest {
    private object CifradorFalso : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.reversedArray().map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun descifrar(datos: ByteArray) = datos.map { (it.toInt() xor 0x5A).toByte() }.toByteArray().reversedArray()
    }

    private val almacen = AlmacenMemoria()

    // --- Claves ---

    @Test fun test_guardar_leer_y_borrar_una_clave_por_proveedor() {
        val claves = AlmacenClavesIA(almacen, CifradorFalso)
        assertNull(claves.leer("openai"))
        assertTrue(claves.guardar("openai", "sk-uno"))
        assertTrue(claves.guardar("nvidia", "nvapi-dos"))
        assertEquals("sk-uno", claves.leer("openai"))
        assertEquals("nvapi-dos", claves.leer("nvidia"))
        assertTrue(claves.hay("openai"))
        claves.borrar("openai")
        assertNull(claves.leer("openai"))
        assertFalse(claves.hay("openai"))
        assertEquals("nvapi-dos", claves.leer("nvidia"))
    }

    @Test fun test_la_clave_no_queda_en_claro() {
        val claves = AlmacenClavesIA(almacen, CifradorFalso)
        claves.guardar("openrouter", "sk-or-SECRETA-123")
        val guardado = almacen.leer(AlmacenClavesIA.CLAVE)!!
        assertFalse(guardado.contains("SECRETA"))
        assertFalse(guardado.contains("openrouter"))
    }

    @Test fun test_una_clave_en_blanco_se_ignora_y_los_espacios_se_quitan() {
        val claves = AlmacenClavesIA(almacen, CifradorFalso)
        assertFalse(claves.guardar("openai", "   "))
        assertNull(claves.leer("openai"))
        claves.guardar("openai", "  sk-con-espacios \n")
        assertEquals("sk-con-espacios", claves.leer("openai"))
    }

    @Test fun test_datos_estropeados_o_sin_cifrador_dan_null_sin_romper() {
        val claves = AlmacenClavesIA(almacen, CifradorFalso)
        almacen.escribir(AlmacenClavesIA.CLAVE, "no es base64 !!")
        assertNull(claves.leer("openai"))
        assertFalse(claves.hay("openai"))
        // Guardar encima de datos estropeados vuelve a funcionar.
        assertTrue(claves.guardar("openai", "sk-nueva"))
        assertEquals("sk-nueva", claves.leer("openai"))
        val roto = object : Cifrador {
            override fun cifrar(datos: ByteArray): ByteArray = error("Keystore roto")
            override fun descifrar(datos: ByteArray): ByteArray = error("Keystore roto")
        }
        assertFalse(AlmacenClavesIA(AlmacenMemoria(), roto).guardar("openai", "sk-x"))
    }

    // --- Ajustes ---

    @Test fun test_valores_por_defecto() {
        val a = AjustesIA(almacen)
        assertEquals("openrouter", a.proveedorId.value)
        assertEquals("", a.urlPersonalizada.value)
        assertNull(a.modeloDe("openrouter"))
        assertNull(a.esfuerzo.value)
        assertEquals(AjustesIA.TOPE_POR_DEFECTO, a.topeTokens.value)
    }

    @Test fun test_se_guarda_y_se_recuerda_por_proveedor() {
        val a = AjustesIA(almacen)
        a.cambiarProveedor("nvidia")
        a.cambiarModelo("nvidia", "meta/llama-3.1-70b-instruct")
        a.cambiarModelo("openai", "gpt-5")
        a.cambiarEsfuerzo(Esfuerzo.ALTO)
        a.cambiarUrlPersonalizada("https://mi-servidor.ejemplo.com/v1/")
        a.cambiarTope(60_000)
        val b = AjustesIA(almacen)
        assertEquals("nvidia", b.proveedorId.value)
        assertEquals("meta/llama-3.1-70b-instruct", b.modeloDe("nvidia"))
        assertEquals("gpt-5", b.modeloDe("openai"))
        assertEquals(Esfuerzo.ALTO, b.esfuerzo.value)
        assertEquals("https://mi-servidor.ejemplo.com/v1", b.urlPersonalizada.value)
        assertEquals(60_000, b.topeTokens.value)
    }

    @Test fun test_valores_raros_se_corrigen() {
        val a = AjustesIA(almacen)
        a.cambiarProveedor("no-existe")
        assertEquals("openrouter", a.proveedorId.value)
        a.cambiarTope(5)
        assertEquals(AjustesIA.TOPE_MINIMO, a.topeTokens.value)
        a.cambiarTope(99_000_000)
        assertEquals(AjustesIA.TOPE_MAXIMO, a.topeTokens.value)
        almacen.escribir("ia_tope", "abc")
        almacen.escribir("ia_proveedor", "zzz")
        almacen.escribir("ia_esfuerzo", "mucho")
        val b = AjustesIA(almacen)
        assertEquals(AjustesIA.TOPE_POR_DEFECTO, b.topeTokens.value)
        assertEquals("openrouter", b.proveedorId.value)
        assertNull(b.esfuerzo.value)
    }

    @Test fun test_el_proveedor_activo_con_url_personalizada() {
        val a = AjustesIA(almacen)
        a.cambiarProveedor("personalizado")
        assertNull(a.proveedorActivo())          // sin dirección todavía
        a.cambiarUrlPersonalizada("  http://localhost:11434/v1/  ")
        assertEquals("http://localhost:11434/v1", a.proveedorActivo()!!.urlBase)
        a.cambiarProveedor("openai")
        assertEquals("https://api.openai.com/v1", a.proveedorActivo()!!.urlBase)
    }

    @Test fun test_la_url_personalizada_debe_ser_http_o_https() {
        val a = AjustesIA(almacen)
        a.cambiarUrlPersonalizada("ftp://algo")
        assertEquals("", a.urlPersonalizada.value)
        a.cambiarUrlPersonalizada("javascript:alert(1)")
        assertEquals("", a.urlPersonalizada.value)
        a.cambiarUrlPersonalizada("https://api.groq.com/openai/v1")
        assertEquals("https://api.groq.com/openai/v1", a.urlPersonalizada.value)
    }

    @Test fun test_http_sin_cifrar_solo_en_este_telefono() {
        val a = AjustesIA(almacen)
        a.cambiarUrlPersonalizada("http://192.168.1.5:11434/v1")
        assertEquals("", a.urlPersonalizada.value)           // Android bloquea el tráfico sin cifrar hacia la red
        a.cambiarUrlPersonalizada("http://localhost:11434/v1/")
        assertEquals("http://localhost:11434/v1", a.urlPersonalizada.value)
        a.cambiarUrlPersonalizada("http://127.0.0.1:8080/v1")
        assertEquals("http://127.0.0.1:8080/v1", a.urlPersonalizada.value)
    }
}
