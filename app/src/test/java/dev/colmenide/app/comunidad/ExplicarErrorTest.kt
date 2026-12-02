package dev.colmenide.app.comunidad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplicarErrorTest {
    @Test fun test_toma_el_ultimo_traceback_y_menciona_el_archivo() {
        val salida = """
            |~/p $ python main.py
            |Dime tu edad: veinte
            |Traceback (most recent call last):
            |  File "/data/data/com.termux/files/home/proyectos/p/main.py", line 2, in <module>
            |    edad = int(input("Dime tu edad: "))
            |ValueError: invalid literal for int() with base 10: 'veinte'
            |~/p $ 
            |""".trimMargin()
        val p = preguntaExplicarError(salida, "main.py")
        assertTrue(p, p.contains("Traceback") && p.contains("ValueError"))
        assertTrue(p.contains("@main.py"))
        assertFalse("lo de antes del error no hace falta", p.contains("python main.py"))
        assertTrue(p.contains("palabras sencillas"))
    }

    @Test fun test_sin_traceback_usa_las_ultimas_lineas() {
        val salida = (1..100).joinToString("\n") { "línea $it" } + "\nerror: algo falló"
        val p = preguntaExplicarError(salida, null)
        assertTrue(p.contains("error: algo falló") && p.contains("línea 100"))
        assertFalse(p.contains("línea 1\n"))
        assertFalse(p.contains("@"))
    }

    @Test fun test_un_problema_del_editor_tambien_se_explica() {
        val p = preguntaExplicarProblema("src/app.py", 4, "\"x\" is not defined")
        assertTrue(p.contains("@src/app.py") && p.contains("línea 5") && p.contains("\"x\" is not defined"))
    }

    @Test fun test_saca_del_traceback_el_archivo_del_proyecto_donde_fallo() {
        val salida = """
            |Traceback (most recent call last):
            |  File "/data/data/com.termux/files/home/proyectos/demo/main.py", line 3, in <module>
            |    ayuda()
            |  File "/data/data/com.termux/files/home/proyectos/demo/src/util.py", line 2, in ayuda
            |    1 / 0
            |  File "/data/data/com.termux/files/usr/lib/python3.12/json/__init__.py", line 1, in x
            |ZeroDivisionError: division by zero
            |""".trimMargin()
        assertEquals("src/util.py", rutaDelError(salida, "demo"))
        assertEquals(null, rutaDelError("sin traceback", "demo"))
    }

    @Test fun test_no_apunta_a_librerias_del_venv() {
        val salida = """
            |  File "/data/data/com.termux/files/home/proyectos/demo/main.py", line 3, in <module>
            |  File "/data/data/com.termux/files/home/proyectos/demo/.venv/lib/python3.12/site-packages/requests/api.py", line 9, in get
            |requests.exceptions.ConnectionError: x
            |""".trimMargin()
        assertEquals("main.py", rutaDelError(salida, "demo"))
    }
}
