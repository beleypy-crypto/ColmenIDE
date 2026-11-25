package dev.colmenide.app.lsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UriArchivoTest {
    @Test fun test_uri_ida_y_vuelta() {
        val rutas = listOf(
            "/data/data/com.termux/files/home/proyectos/demo/main.py",
            "/home/a/mi proyecto/año 2026/ñandú.py",
            "/tmp/raro/100%/a#b?c.py",
            "/tmp/emoji/😀.py",
        )
        rutas.forEach { assertEquals(it, rutaDeUri(uriDeArchivo(it))) }
    }

    @Test fun test_formato_de_la_uri() {
        assertEquals("file:///home/a/mi%20proyecto/%C3%B1.py", uriDeArchivo("/home/a/mi proyecto/ñ.py"))
    }

    @Test fun test_acepta_variantes_de_otros_servidores() {
        assertEquals("/home/a/x y.py", rutaDeUri("file:/home/a/x%20y.py"))
        assertEquals("/home/a/ñ.py", rutaDeUri("file:///home/a/%c3%b1.py"))
        assertNull(rutaDeUri("untitled:Untitled-1"))
        assertNull(rutaDeUri("https://example.com/a.py"))
    }
}
