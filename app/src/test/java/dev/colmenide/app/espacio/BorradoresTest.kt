package dev.colmenide.app.espacio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BorradoresTest {
    @get:Rule val temporal = TemporaryFolder()

    @Test fun test_guardar_leer_borrar() {
        val b = Borradores(temporal.newFolder("borradores"))
        assertNull(b.leer("p/a.py"))
        b.guardar(Borrador("p/a.py", 123L, "print(1)\n"))
        assertEquals(Borrador("p/a.py", 123L, "print(1)\n"), b.leer("p/a.py"))
        b.guardar(Borrador("p/a.py", null, "otro"))
        assertEquals(Borrador("p/a.py", null, "otro"), b.leer("p/a.py"))
        b.borrar("p/a.py")
        assertNull(b.leer("p/a.py"))
    }

    @Test fun test_rutas_con_tildes_y_barras() {
        val b = Borradores(temporal.newFolder("borradores"))
        b.guardar(Borrador("mi proyecto/año/ñ 😀.txt", 1L, "á"))
        b.guardar(Borrador("mi proyecto/año", 2L, "otro"))
        assertEquals("á", b.leer("mi proyecto/año/ñ 😀.txt")?.texto)
        assertEquals("otro", b.leer("mi proyecto/año")?.texto)
    }

    @Test fun test_mover() {
        val b = Borradores(temporal.newFolder("borradores"))
        b.guardar(Borrador("p/a.py", 5L, "x"))
        b.mover("p/a.py", "p/b.py")
        assertNull(b.leer("p/a.py"))
        assertEquals(Borrador("p/b.py", 5L, "x"), b.leer("p/b.py"))
    }

    @Test fun test_archivo_estropeado_se_ignora() {
        val carpeta = temporal.newFolder("borradores")
        val b = Borradores(carpeta)
        b.guardar(Borrador("p/a.py", 5L, "x"))
        carpeta.listFiles()!!.single().writeText("{no es json")
        assertNull(b.leer("p/a.py"))
    }

    @Test fun test_mover_borrar_y_listar_bajo() {
        val b = Borradores(temporal.newFolder("borradores"))
        b.guardar(Borrador("p/src/a.py", 1L, "a"))
        b.guardar(Borrador("p/src/sub/b.py", 2L, "b"))
        b.guardar(Borrador("p/srcx/c.py", 3L, "c"))
        b.guardar(Borrador("q/d.py", 4L, "d"))
        assertEquals(setOf("p/src/a.py", "p/src/sub/b.py", "p/srcx/c.py"), b.listarBajo("p").map { it.ruta }.toSet())
        b.moverBajo("p/src", "p/lib")
        assertEquals(setOf("p/lib/a.py", "p/lib/sub/b.py", "p/srcx/c.py"), b.listarBajo("p").map { it.ruta }.toSet())
        assertEquals("b", b.leer("p/lib/sub/b.py")?.texto)
        b.borrarBajo("p")
        assertEquals(emptyList<Borrador>(), b.listarBajo("p"))
        assertEquals("d", b.leer("q/d.py")?.texto)
    }
}
