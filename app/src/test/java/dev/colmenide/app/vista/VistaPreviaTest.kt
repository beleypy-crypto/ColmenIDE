package dev.colmenide.app.vista

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VistaPreviaTest {
    @Test fun test_solo_urls_locales() {
        assertEquals("http://localhost:5173/", urlVistaPrevia("http://localhost:5173"))
        assertEquals("http://127.0.0.1:8000/", urlVistaPrevia("http://0.0.0.0:8000/"))
        assertEquals("http://[::1]:3000/x", urlVistaPrevia("http://[::1]:3000/x"))
        assertEquals("http://127.0.0.1:3000/api?a=1", urlVistaPrevia("http://127.0.0.1:3000/api?a=1"))
        assertNull(urlVistaPrevia("https://example.com"))
        assertNull(urlVistaPrevia("http://127.0.0.1.example.com:80/"))
        assertNull(urlVistaPrevia("javascript:alert(1)"))
        assertNull(urlVistaPrevia("file:///sdcard/a.html"))
        assertNull(urlVistaPrevia("no es una url"))
    }

    @Test fun test_es_local() {
        assertTrue(esLocal("http://localhost:5173/"))
        assertTrue(esLocal("https://127.0.0.1:8443/"))
        assertFalse(esLocal("http://192.168.1.10:3000/"))
        assertFalse(esLocal("http://localhost.evil.com/"))
    }

    @Test fun test_enlaces_externos_solo_web() {
        assertTrue(esEnlaceExterno("https://example.com"))
        assertTrue(esEnlaceExterno("http://example.com/x"))
        assertFalse(esEnlaceExterno("file:///sdcard/a.html"))
        assertFalse(esEnlaceExterno("intent://x#Intent;end"))
        assertFalse(esEnlaceExterno("javascript:alert(1)"))
    }
}
