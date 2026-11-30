package dev.colmenide.app.agente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SesionesChatTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun repo() = SesionesChat(tmp.newFolder())

    private fun hablar(s: SesionChat, pregunta: String, respuesta: String) = s.copy(
        mensajes = s.mensajes + MensajeChat("user", pregunta) + MensajeChat("assistant", respuesta),
    )

    @Test fun test_crear_guardar_y_leer_una_sesion() {
        val r = repo()
        val s = hablar(r.nueva("demo", ahora = 1000), "¿Qué hace main.py?", "Imprime hola.")
        r.guardar("demo", s)
        val leida = r.leer("demo", s.id)!!
        assertEquals(s.id, leida.id)
        assertEquals(2, leida.mensajes.size)
        assertEquals("Imprime hola.", leida.mensajes[1].texto)
    }

    @Test fun test_cada_proyecto_tiene_sus_sesiones_y_van_de_la_mas_reciente_a_la_mas_antigua() {
        val r = repo()
        val a = hablar(r.nueva("demo", ahora = 1000), "uno", "x")
        val b = hablar(r.nueva("demo", ahora = 2000), "dos", "y")
        val otro = hablar(r.nueva("otro", ahora = 3000), "tres", "z")
        r.guardar("demo", a); r.guardar("demo", b); r.guardar("otro", otro)
        assertEquals(listOf(b.id, a.id), r.listar("demo").map { it.id })
        assertEquals(listOf(otro.id), r.listar("otro").map { it.id })
        assertTrue(r.listar("vacio").isEmpty())
    }

    @Test fun test_guardar_actualiza_la_fecha_y_el_orden() {
        val r = repo()
        val a = hablar(r.nueva("demo", ahora = 1000), "uno", "x")
        val b = hablar(r.nueva("demo", ahora = 2000), "dos", "y")
        r.guardar("demo", a); r.guardar("demo", b)
        r.guardar("demo", a.copy(actualizada = 5000))
        assertEquals(a.id, r.listar("demo").first().id)
    }

    @Test fun test_ids_distintos_aunque_se_creen_a_la_vez() {
        val r = repo()
        assertNotEquals(r.nueva("demo", 1).id, r.nueva("demo", 1).id)
    }

    @Test fun test_borrar_y_renombrar() {
        val r = repo()
        val s = hablar(r.nueva("demo", 1000), "hola", "adiós")
        r.guardar("demo", s)
        r.renombrar("demo", s.id, "Revisión de main")
        assertEquals("Revisión de main", r.leer("demo", s.id)!!.titulo)
        r.borrar("demo", s.id)
        assertNull(r.leer("demo", s.id))
        assertTrue(r.listar("demo").isEmpty())
    }

    @Test fun test_archivos_estropeados_se_ignoran_sin_romper() {
        val carpeta = tmp.newFolder()
        val r = SesionesChat(carpeta)
        val s = hablar(r.nueva("demo", 1000), "hola", "adiós")
        r.guardar("demo", s)
        val dir = carpeta.listFiles()!!.single { it.isDirectory }
        java.io.File(dir, "roto.json").writeText("{ esto no es json")
        java.io.File(dir, "vacio.json").writeText("")
        assertEquals(listOf(s.id), r.listar("demo").map { it.id })
        assertNull(r.leer("demo", "roto"))
    }

    @Test fun test_un_id_con_rutas_raras_no_sale_de_la_carpeta() {
        val carpeta = tmp.newFolder()
        val r = SesionesChat(carpeta)
        assertNull(r.leer("demo", "../../etc/passwd"))
        r.borrar("demo", "../../x")
        val s = r.nueva("demo", 1).copy(id = "../../malo")
        r.guardar("demo", s)
        assertTrue(carpeta.walkTopDown().none { it.name.contains("malo") })
    }

    @Test fun test_seguir_el_renombrado_del_proyecto() {
        val r = repo()
        val s = hablar(r.nueva("viejo", 1000), "hola", "adiós")
        r.guardar("viejo", s)
        r.moverProyecto("viejo", "nuevo")
        assertEquals(listOf(s.id), r.listar("nuevo").map { it.id })
        assertTrue(r.listar("viejo").isEmpty())
        r.borrarProyecto("nuevo")
        assertTrue(r.listar("nuevo").isEmpty())
    }

    @Test fun test_el_titulo_sale_de_la_primera_pregunta() {
        assertEquals("¿Qué hace main.py?", tituloDe("¿Qué hace main.py?\nY además dime más"))
        assertEquals("Nueva conversación", tituloDe("   \n  "))
        val largo = tituloDe("a".repeat(200))
        assertTrue(largo.length <= 41 && largo.endsWith("…"))
    }

    @Test fun test_las_menciones_se_guardan_con_el_mensaje() {
        val r = repo()
        val s = r.nueva("demo", 1).let {
            it.copy(mensajes = listOf(MensajeChat("user", "mira @src/main.py", menciones = listOf("src/main.py")), MensajeChat("assistant", "ok", archivosLeidos = 1)))
        }
        r.guardar("demo", s)
        val l = r.leer("demo", s.id)!!
        assertEquals(listOf("src/main.py"), l.mensajes[0].menciones)
        assertEquals(1, l.mensajes[1].archivosLeidos)
    }
}
