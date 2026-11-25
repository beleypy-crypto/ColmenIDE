package dev.colmenide.app.lsp

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownTest {
    @Test fun test_hover_de_markdown_a_texto_llano() {
        val h = Json.parseToJsonElement("""{"contents":{"kind":"markdown","value":"```python\n(module) os: Module[os]\n```\n---\nOS routines for NT or Posix.  \n  \nThis exports:\n- all functions"}}""")
        assertEquals("(module) os: Module[os]\n\nOS routines for NT or Posix.\n\nThis exports:\n- all functions", textoDeHover(h))
    }

    @Test fun test_hover_con_otras_formas() {
        assertEquals("hola", textoDeHover(Json.parseToJsonElement("""{"contents":"hola"}""")))
        assertEquals("a\n\nb", textoDeHover(Json.parseToJsonElement("""{"contents":["a",{"language":"python","value":"b"}]}""")))
        assertEquals("x", textoDeHover(Json.parseToJsonElement("""{"contents":{"kind":"plaintext","value":"x"}}""")))
        assertNull(textoDeHover(Json.parseToJsonElement("""{"contents":""}""")))
        assertNull(textoDeHover(Json.parseToJsonElement("null")))
        assertNull(textoDeHover(null))
    }

    @Test fun test_ubicacion_de_la_definicion() {
        val loc = Json.parseToJsonElement("""[{"uri":"file:///r/p/a.py","range":{"start":{"line":3,"character":4},"end":{"line":3,"character":9}}}]""")
        assertEquals(Triple("file:///r/p/a.py", 3, 4), primeraUbicacion(loc))
        val enlace = Json.parseToJsonElement("""[{"targetUri":"file:///r/p/b.py","targetSelectionRange":{"start":{"line":1,"character":0},"end":{"line":1,"character":2}},"targetRange":{"start":{"line":0,"character":0},"end":{"line":9,"character":0}}}]""")
        assertEquals(Triple("file:///r/p/b.py", 1, 0), primeraUbicacion(enlace))
        assertEquals(Triple("file:///r/p/c.py", 0, 0), primeraUbicacion(Json.parseToJsonElement("""{"uri":"file:///r/p/c.py","range":{"start":{"line":0,"character":0},"end":{"line":0,"character":1}}}""")))
        assertNull(primeraUbicacion(Json.parseToJsonElement("[]")))
        assertNull(primeraUbicacion(Json.parseToJsonElement("null")))
    }
}
