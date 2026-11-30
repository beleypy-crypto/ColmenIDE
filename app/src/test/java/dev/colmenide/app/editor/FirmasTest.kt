package dev.colmenide.app.editor

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirmasTest {
    @Test fun test_llamada_abierta() {
        assertTrue(llamadaAbierta("f(a, "))
        assertTrue(llamadaAbierta("print(len(x)"))
        assertTrue(llamadaAbierta("f(\n    a,\n    "))
        assertFalse(llamadaAbierta("f(a) "))
        assertFalse(llamadaAbierta("x = 'a(' "))
        assertFalse(llamadaAbierta("# f("))
        assertFalse(llamadaAbierta("x = [1, 2"))
        assertFalse(llamadaAbierta(""))
        // Un docstring con «(» no es una llamada (varias líneas, comillas dobles o simples).
        assertFalse(llamadaAbierta("def f():\n    \"\"\"Hace algo (como x\n    y más\n    "))
        assertFalse(llamadaAbierta("def f():\n    \'\'\'Devuelve (a, b\n    "))
        assertTrue(llamadaAbierta("def f():\n    \"\"\"doc (cerrado)\"\"\"\n    g("))
    }

    @Test fun test_un_docstring_largo_al_principio_no_confunde_al_resto_del_archivo() {
        // Con más de 4000 caracteres entre el docstring y el cursor, mirar solo el final tomaba
        // el cierre \"\"\" por una apertura y daba todo al revés.
        val relleno = "x = 1\n".repeat(900)
        val codigo = "\"\"\"Módulo (con un paréntesis\n    sin cerrar\n\"\"\"\n" + relleno
        assertFalse(llamadaAbierta(codigo + "y = 2\n"))
        assertTrue(llamadaAbierta(codigo + "print(a, "))
        assertFalse(llamadaAbierta(codigo + "\"\"\"otro docstring (abierto\n"))
    }

    @Test fun test_firma_con_posiciones() {
        val r = Json.parseToJsonElement(
            """{"signatures":[{"label":"f(a: int, b: str) -> None","parameters":[{"label":[2,8]},{"label":[10,16]}],"documentation":"Hace algo"}],"activeSignature":0,"activeParameter":1}""",
        )
        val f = firmaDeRespuesta(r)!!
        assertEquals("f(a: int, b: str) -> None", f.etiqueta)
        assertEquals(listOf(2..7, 10..15), f.parametros)
        assertEquals(1, f.activo)
        assertEquals("Hace algo", f.documentacion)
    }

    @Test fun test_firma_con_texto_y_markdown() {
        val r = Json.parseToJsonElement(
            """{"signatures":[{"label":"g(x, y)","parameters":[{"label":"x"},{"label":"y"}],"documentation":{"kind":"markdown","value":"**Suma**"}}],"activeParameter":0}""",
        )
        val f = firmaDeRespuesta(r)!!
        assertEquals(listOf(2..2, 5..5), f.parametros)
        assertEquals(0, f.activo)
        assertEquals("**Suma**", f.documentacion?.trim())
    }

    @Test fun test_parametros_con_nombres_que_se_repiten_dentro_de_otros() {
        // Respuesta real de Pyright y Pyrefly: etiquetas de texto, no posiciones.
        val r = Json.parseToJsonElement(
            """{"signatures":[{"label":"(xs: list[int], s: list[int]) -> None","parameters":[{"label":"xs: list[int]"},{"label":"s: list[int]"}]}],"activeParameter":1}""",
        )
        val f = firmaDeRespuesta(r)!!
        assertEquals(listOf(1..13, 16..27), f.parametros)
        assertEquals("s: list[int]", f.etiqueta.substring(f.parametros[1].first, f.parametros[1].last + 1))
        val g = firmaDeRespuesta(Json.parseToJsonElement("""{"signatures":[{"label":"f(data, a)","parameters":[{"label":"data"},{"label":"a"}]}],"activeParameter":1}"""))!!
        assertEquals(listOf(2..5, 8..8), g.parametros) // «a» no es la de «data»
    }

    @Test fun test_posiciones_que_se_cruzan_se_descartan() {
        val r = Json.parseToJsonElement("""{"signatures":[{"label":"f(abc, b)","parameters":[{"label":[2,5]},{"label":[3,4]},{"label":[7,8]}]}],"activeParameter":2}""")
        val f = firmaDeRespuesta(r)!!
        val validos = f.parametros.filter { !it.isEmpty() }
        assertTrue(validos.isNotEmpty())
        assertTrue(validos.zipWithNext().all { (a, b) -> a.last < b.first })
        assertTrue(f.parametros[1].isEmpty()) // la posición que se cruza con la anterior queda vacía
        assertEquals(2, f.activo) // y el índice del activo sigue siendo el del servidor
    }

    @Test fun test_sin_firma() {
        assertNull(firmaDeRespuesta(null))
        assertNull(firmaDeRespuesta(Json.parseToJsonElement("""{"signatures":[]}""")))
        assertNull(firmaDeRespuesta(Json.parseToJsonElement("""null""")))
    }

    @Test fun test_parametro_activo_fuera_de_rango_no_marca_ninguno() {
        val r = Json.parseToJsonElement("""{"signatures":[{"label":"f(a)","parameters":[{"label":"a"}]}],"activeParameter":3}""")
        assertEquals(-1, firmaDeRespuesta(r)!!.activo)
    }
}
