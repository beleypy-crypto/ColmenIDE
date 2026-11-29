package dev.colmenide.app.espacio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbrirRapidoTest {
    @Test fun test_subsecuencia_sin_mayusculas() {
        assertNotNull(puntuarRuta("mpy", "demo/main.py"))
        assertNotNull(puntuarRuta("MAIN", "demo/main.py"))
        assertNotNull(puntuarRuta("src/ut", "demo/src/util.py"))
    }

    @Test fun test_no_casa_devuelve_null() {
        assertNull(puntuarRuta("xyz", "demo/main.py"))
        assertNull(puntuarRuta("niam", "demo/main.py"))
    }

    @Test fun test_el_nombre_gana_a_la_carpeta() {
        val rutas = listOf("demo/main_tools/x.py", "demo/a/b/c/main.py", "demo/main.py", "demo/domain.py")
        assertEquals(listOf("demo/main.py", "demo/a/b/c/main.py"), filtrarRutas("main", rutas).take(2))
    }

    @Test fun test_letras_seguidas_ganan_a_sueltas() {
        val a = puntuarRuta("util", "demo/util.py")!!
        val b = puntuarRuta("util", "demo/u_t_i_l.py")!!
        assertTrue(a > b)
    }

    @Test fun test_consulta_vacia_y_maximo() {
        val rutas = (1..80).map { "demo/f$it.py" }
        assertEquals(rutas.take(50), filtrarRutas("", rutas))
        assertEquals(3, filtrarRutas("f", rutas, maximo = 3).size)
        assertEquals(listOf("demo/f1.py"), filtrarRutas("  f1.py ", rutas).take(1))
    }

    @Test fun test_letras_que_crecen_al_pasar_a_minusculas_no_rompen() {
        // «İ».lowercase() tiene dos caracteres: antes daba IndexOutOfBounds.
        assertNotNull(puntuarRuta("x", "demo/İİİx.py"))
        assertNotNull(puntuarRuta("ab", "demo/İaİb.py"))
    }
}
