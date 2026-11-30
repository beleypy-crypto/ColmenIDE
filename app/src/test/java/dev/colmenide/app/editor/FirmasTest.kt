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
