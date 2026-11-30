package dev.colmenide.app.agente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun textoPlano(i: List<Inline>) = i.joinToString("") { it.texto }

    @Test fun test_parrafo_con_negrita_cursiva_y_codigo() {
        val b = parsearMarkdown("Hola **mundo** y *tú* con `x = 1`.")
        val p = b.single() as Bloque.Parrafo
        assertEquals("Hola mundo y tú con x = 1.", textoPlano(p.texto))
        assertTrue(p.texto.first { it.texto == "mundo" }.negrita)
        assertTrue(p.texto.first { it.texto == "tú" }.cursiva)
        assertTrue(p.texto.first { it.texto == "x = 1" }.codigo)
        assertFalse(p.texto.first { it.texto == "Hola " }.negrita)
    }

    @Test fun test_encabezados() {
        val b = parsearMarkdown("# Uno\n\n### Tres")
        assertEquals(1, (b[0] as Bloque.Encabezado).nivel)
        assertEquals(3, (b[1] as Bloque.Encabezado).nivel)
        assertEquals("Tres", textoPlano((b[1] as Bloque.Encabezado).texto))
    }

    @Test fun test_bloque_de_codigo_con_lenguaje() {
        val b = parsearMarkdown("Mira:\n\n```python\nprint('hola')\nx = 2\n```\n")
        val c = b[1] as Bloque.Codigo
        assertEquals("python", c.lenguaje)
        assertEquals("print('hola')\nx = 2", c.codigo)
    }

    @Test fun test_bloque_de_codigo_sin_lenguaje_ni_cierre_durante_el_streaming() {
        val sin = parsearMarkdown("```\nabc\n```").single() as Bloque.Codigo
        assertNull(sin.lenguaje)
        // Llega a medias: sin la línea de cierre se muestra como código igualmente.
        val abierto = parsearMarkdown("Antes\n\n```kotlin\nfun main() {").last() as Bloque.Codigo
        assertEquals("kotlin", abierto.lenguaje)
        assertEquals("fun main() {", abierto.codigo)
    }

    @Test fun test_listas_con_viñetas_y_numeradas_y_anidadas() {
        val b = parsearMarkdown("- uno\n- dos\n  - hijo\n\n1. primero\n2. segundo")
        val l1 = b[0] as Bloque.Lista
        assertFalse(l1.ordenada)
        assertEquals(2, l1.items.size)
        assertEquals("uno", textoPlano((l1.items[0][0] as Bloque.Parrafo).texto))
        assertTrue(l1.items[1].any { it is Bloque.Lista })
        val l2 = b[1] as Bloque.Lista
        assertTrue(l2.ordenada)
        assertEquals(1, l2.inicio)
        assertEquals(2, l2.items.size)
    }

    @Test fun test_cita_y_separador() {
        val b = parsearMarkdown("> cuidado\n\n---\n\nfin")
        assertTrue(b[0] is Bloque.Cita)
        assertTrue(b[1] is Bloque.Separador)
        assertTrue(b[2] is Bloque.Parrafo)
    }

    @Test fun test_tabla() {
        val t = parsearMarkdown("| Archivo | Líneas |\n|---|---|\n| a.py | 10 |\n| b.py | 20 |").single() as Bloque.Tabla
        assertEquals(listOf("Archivo", "Líneas"), t.cabecera.map { textoPlano(it) })
        assertEquals(2, t.filas.size)
        assertEquals("b.py", textoPlano(t.filas[1][0]))
    }

    @Test fun test_enlaces_solo_http_y_https() {
        val ok = (parsearMarkdown("[doc](https://ejemplo.com/a)").single() as Bloque.Parrafo).texto.single()
        assertEquals("doc", ok.texto)
        assertEquals("https://ejemplo.com/a", ok.enlace)
        val mal = (parsearMarkdown("[x](javascript:alert(1))").single() as Bloque.Parrafo).texto
        assertTrue(mal.all { it.enlace == null })
        assertEquals("x", textoPlano(mal))
    }

    @Test fun test_html_no_se_interpreta_se_muestra_como_texto() {
        val b = parsearMarkdown("<script>alert(1)</script>\n\nhola <b>x</b>")
        assertEquals("<script>alert(1)</script>", (b[0] as Bloque.Parrafo).texto.joinToString("") { it.texto }.trim())
        assertTrue(textoPlano((b[1] as Bloque.Parrafo).texto).contains("<b>"))
    }

    @Test fun test_saltos_de_linea_y_tachado() {
        val p = parsearMarkdown("uno  \ndos ~~mal~~").single() as Bloque.Parrafo
        assertEquals("uno\ndos mal", textoPlano(p.texto))
        assertTrue(p.texto.first { it.texto == "mal" }.tachado)
    }

    @Test fun test_texto_vacio_o_raro_no_rompe() {
        assertTrue(parsearMarkdown("").isEmpty())
        assertTrue(parsearMarkdown("   \n\n  ").isEmpty())
        parsearMarkdown("**sin cerrar y `raro [x](")
        parsearMarkdown("| a | b |\n|---")
        parsearMarkdown("\u0000￿ 😀 ```")
    }

    @Test fun test_texto_largo_se_procesa() {
        val grande = (1..2000).joinToString("\n\n") { "Párrafo **$it** con `código` y [enlace](https://a.b/$it)" }
        assertEquals(2000, parsearMarkdown(grande).size)
    }

    // Algunos modelos (sobre todo los gratuitos) escriben el código «escapado» en una sola línea:
    // barras invertidas literales en vez de saltos de línea. Se ve como un churro y el cierre del bloque se pierde.
    private val escapado = "Mejorado:\n\n```python\n# main.py\n" +
        "\\\"\\\"\\\"\\nColmenIDE – ejemplo\\nAutor: Tu Nombre\\n\\\"\\\"\\\"\\n\\nimport argparse\\nimport sys\\n\\n\\ndef main() -> None:\\n    print(\\\"hola\\\\n\\\")\\n\\n\\nif __name__ == \\\"__main__\\\":\\n    main()\\n```\n\n" +
        "#### Qué hemos logrado\n\n1. **Tipado** → mejor\n2. **argparse** → argumentos\n"

    @Test fun test_codigo_escapado_en_una_linea_se_arregla_y_el_bloque_cierra() {
        val b = parsearMarkdown(escapado)
        val c = b.filterIsInstance<Bloque.Codigo>().single()
        assertEquals("python", c.lenguaje)
        assertTrue(c.codigo, c.codigo.contains("\n    print(\"hola\\n\")\n"))   // el \\n de dentro de la cadena se conserva
        assertTrue(c.codigo, c.codigo.lines().size > 8)
        assertFalse(c.codigo, c.codigo.contains("\\\""))
        // Lo de después del bloque ya no cae dentro del código.
        assertEquals("Qué hemos logrado", textoPlano((b.first { it is Bloque.Encabezado } as Bloque.Encabezado).texto))
        assertTrue(b.last() is Bloque.Lista)
    }

    @Test fun test_una_linea_larga_normal_con_barra_n_no_se_toca() {
        val normal = "```python\ntexto = \"a\\nb\\nc\\nd\\ne\\nf\\ng\\nh\" + \"un texto largo para pasar de los cien caracteres de la línea completa\"\n```"
        val c = parsearMarkdown(normal).single() as Bloque.Codigo
        assertTrue(c.codigo, c.codigo.contains("a\\nb\\nc\\nd"))
        assertEquals(1, c.codigo.lines().size)
    }

    @Test fun test_el_texto_normal_con_pocas_barras_no_cambia() {
        val p = parsearMarkdown("Para saltar de línea usa \\n en tus cadenas.").single() as Bloque.Parrafo
        assertEquals("Para saltar de línea usa \\n en tus cadenas.", textoPlano(p.texto))
    }
}
