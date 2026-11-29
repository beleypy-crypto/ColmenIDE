package dev.colmenide.app.espacio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PestanasTest {
    @Test fun test_abrir_activa_y_no_duplica() {
        val p = Pestanas().abrir("p/a.py").abrir("p/b.py").abrir("p/a.py")
        assertEquals(listOf("p/a.py", "p/b.py"), p.abiertas)
        assertEquals("p/a.py", p.activa)
    }

    @Test fun test_cerrar_activa_la_vecina() {
        val p = Pestanas().abrir("a").abrir("b").abrir("c").activar("b")
        assertEquals("c", p.cerrar("b").activa)
        assertEquals("b", p.activar("c").cerrar("c").activa)
        assertEquals("b", p.cerrar("a").activa)
        assertNull(Pestanas().abrir("a").cerrar("a").activa)
        assertEquals(listOf("a", "c"), p.cerrar("b").abiertas)
    }

    @Test fun test_renombrar_carpeta_mueve_pestanas() {
        val p = Pestanas().abrir("p/src/a.py").abrir("p/srcx/b.py").abrir("p/main.py").activar("p/src/a.py")
            .renombrar("p/src", "p/lib")
        assertEquals(listOf("p/lib/a.py", "p/srcx/b.py", "p/main.py"), p.abiertas)
        assertEquals("p/lib/a.py", p.activa)
        assertEquals(listOf("p/lib/a.py", "p/srcx/b.py", "p/inicio.py"), p.renombrar("p/main.py", "p/inicio.py").abiertas)
    }

    @Test fun test_quitar_bajo_cierra_lo_borrado() {
        val p = Pestanas().abrir("p/src/a.py").abrir("p/src/b.py").abrir("p/main.py").activar("p/src/b.py")
            .quitarBajo("p/src")
        assertEquals(listOf("p/main.py"), p.abiertas)
        assertEquals("p/main.py", p.activa)
    }

    @Test fun test_vecina_da_la_vuelta() {
        val p = Pestanas(listOf("a", "b", "c"), "c")
        assertEquals("a", p.vecina(1))
        assertEquals("b", p.vecina(-1))
        assertEquals("c", Pestanas(listOf("c"), "c").vecina(1))
        assertEquals(null, Pestanas().vecina(1))
    }
}
