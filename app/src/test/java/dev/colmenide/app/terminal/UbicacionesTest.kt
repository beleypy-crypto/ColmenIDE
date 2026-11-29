package dev.colmenide.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UbicacionesTest {
    @Test fun test_traceback_de_python() {
        assertEquals(UbicacionTexto("main.py", 12, null), ubicacionEn("""  File "main.py", line 12, in <module>"""))
        assertEquals(
            UbicacionTexto("/data/data/com.termux/files/home/proyectos/mi app/src/a b.py", 3, null),
            ubicacionEn("""  File "/data/data/com.termux/files/home/proyectos/mi app/src/a b.py", line 3, in f"""),
        )
    }

    @Test fun test_ruta_dos_puntos_linea_columna() {
        assertEquals(UbicacionTexto("main.py", 3, 5), ubicacionEn("main.py:3:5: F401 [*] `os` imported but unused"))
        assertEquals(UbicacionTexto("src/a.c", 10, 2), ubicacionEn("src/a.c:10:2: error: expected ';'"))
        assertEquals(UbicacionTexto("tests/test_x.py", 8, null), ubicacionEn("tests/test_x.py:8: AssertionError"))
        assertEquals(UbicacionTexto("Hola.java", 12, null), ubicacionEn("Hola.java:12: error: ';' expected"))
    }

    @Test fun test_node_rust_y_typescript() {
        assertEquals(UbicacionTexto("/home/p/x.js", 3, 15), ubicacionEn("    at saludar (/home/p/x.js:3:15)"))
        assertEquals(UbicacionTexto("src/main.rs", 3, 5), ubicacionEn("  --> src/main.rs:3:5"))
        assertEquals(UbicacionTexto("src/a.ts", 3, 5), ubicacionEn("src/a.ts(3,5): error TS2322: Type 'number'"))
    }

    @Test fun test_lo_que_no_es_una_ubicacion() {
        assertNull(ubicacionEn("Hola mundo"))
        assertNull(ubicacionEn("Servidor en http://127.0.0.1:3000/"))
        assertNull(ubicacionEn("Escuchando en localhost:8080"))
        assertNull(ubicacionEn("versión 1.2.3:4"))
        assertNull(ubicacionEn(""))
    }

    @Test fun test_ruta_en_proyecto() {
        assertEquals("demo/main.py", rutaEnProyecto("main.py", "demo"))
        assertEquals("demo/src/a.py", rutaEnProyecto("./src/../src/a.py", "demo"))
        assertEquals("demo/src/a.py", rutaEnProyecto("/data/data/com.termux/files/home/proyectos/demo/src/a.py", "demo"))
        assertNull(rutaEnProyecto("/data/data/com.termux/files/home/proyectos/otro/a.py", "demo"))
        assertNull(rutaEnProyecto("../otro/a.py", "demo"))
        assertNull(rutaEnProyecto("/usr/lib/python3.12/json/__init__.py", "demo"))
        assertNull(rutaEnProyecto("/data/data/com.termux/files/home/proyectos/demo/../otro/a.py", "demo"))
    }

    @Test fun test_elegir_archivo_del_indice() {
        val indice = listOf("demo/main.py", "demo/src/util.py", "demo/a/x.py", "demo/b/x.py")
        assertEquals("demo/main.py", elegirArchivo("demo/main.py", indice))
        // La terminal estaba en «src»: «util.py» solo existe allí.
        assertEquals("demo/src/util.py", elegirArchivo("demo/util.py", indice))
        assertNull(elegirArchivo("demo/x.py", indice)) // dos candidatos: no se adivina
        assertNull(elegirArchivo("demo/nada.py", indice))
    }

    @Test fun test_fila_tocada() {
        assertEquals(0, filaTocada(5f, 20, 0))
        assertEquals(1, filaTocada(30f, 20, 0))
        assertEquals(-9, filaTocada(30f, 20, -10)) // mirando el historial
        assertNull(filaTocada(30f, 0, 0))
    }
}
