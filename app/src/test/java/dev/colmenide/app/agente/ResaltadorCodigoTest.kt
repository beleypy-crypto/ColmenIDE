package dev.colmenide.app.agente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.io.File

class ResaltadorCodigoTest {
    private val temaJson = """
        {"colors":{"editor.foreground":"#d4d4d4","editor.background":"#1e1e1e"},
         "tokenColors":[
           {"scope":"keyword","settings":{"foreground":"#569cd6"}},
           {"scope":["keyword.control"],"settings":{"foreground":"#c586c0"}},
           {"scope":"string, string.quoted","settings":{"foreground":"#ce9178"}},
           {"scope":"comment","settings":{"foreground":"#6a9955","fontStyle":"italic"}},
           {"scope":"meta.function entity.name.function","settings":{"foreground":"#dcdcaa"}},
           {"scope":"storage.type","settings":{"fontStyle":"bold underline"}}
         ]}
    """.trimIndent()
    private val tema = TemaCodigo.desdeJson(temaJson)

    @Test fun test_colores_base_del_tema() {
        assertEquals(0xFFD4D4D4.toInt(), tema.primerPlano)
        assertEquals(0xFF1E1E1E.toInt(), tema.fondo)
    }

    @Test fun test_gana_el_selector_mas_especifico() {
        assertEquals(0xFF569CD6.toInt(), tema.estiloPara(listOf("source.py", "keyword.operator"))!!.color)
        assertEquals(0xFFC586C0.toInt(), tema.estiloPara(listOf("source.py", "keyword.control.flow.py"))!!.color)
    }

    @Test fun test_selector_con_prefijo_solo_en_limite_de_punto() {
        assertNull(tema.estiloPara(listOf("source.py", "keywordsomething")))
    }

    @Test fun test_varios_selectores_en_un_texto_y_descendientes() {
        assertEquals(0xFFCE9178.toInt(), tema.estiloPara(listOf("source.py", "string.quoted.double.py"))!!.color)
        assertEquals(0xFFDCDCAA.toInt(), tema.estiloPara(listOf("source.py", "meta.function.py", "entity.name.function.py"))!!.color)
        assertNull(tema.estiloPara(listOf("source.py", "entity.name.function.py")))
    }

    @Test fun test_estilo_de_letra() {
        val c = tema.estiloPara(listOf("comment.line.py"))!!
        assertTrue(c.cursiva)
        val t = tema.estiloPara(listOf("storage.type.py"))!!
        assertTrue(t.negrita)
        assertNull(t.color)
    }

    @Test fun test_json_raro_no_rompe_y_da_colores_por_defecto() {
        val vacio = TemaCodigo.desdeJson("{}")
        assertNotNull(vacio.primerPlano)
        assertNull(vacio.estiloPara(listOf("keyword")))
        val roto = TemaCodigo.desdeJson("no es json")
        assertNull(roto.estiloPara(listOf("keyword")))
        val malosColores = TemaCodigo.desdeJson("""{"tokenColors":[{"scope":"x","settings":{"foreground":"rojo"}},{"settings":{}},{"scope":5}]}""")
        assertNull(malosColores.estiloPara(listOf("x")))
    }

    @Test fun test_colores_cortos_y_con_alfa() {
        val t = TemaCodigo.desdeJson("""{"tokenColors":[{"scope":"a","settings":{"foreground":"#f00"}},{"scope":"b","settings":{"foreground":"#00ff0080"}}]}""")
        assertEquals(0xFFFF0000.toInt(), t.estiloPara(listOf("a"))!!.color)
        assertEquals(0x8000FF00.toInt(), t.estiloPara(listOf("b"))!!.color)
    }

    private class TokenizadorFalso : Tokenizador {
        override fun lineas(codigo: String, lenguaje: String?): List<List<Token>>? {
            if (lenguaje == null) return null
            // «def» como palabra clave, el resto sin alcance propio.
            return codigo.split("\n").map { l ->
                if (l.startsWith("def")) listOf(Token(0, 3, listOf("source.py", "keyword.control")), Token(3, l.length, listOf("source.py"))) else listOf(Token(0, l.length, listOf("source.py")))
            }
        }
    }

    @Test fun test_resaltar_une_los_trozos_con_sus_colores() {
        val r = resaltarCodigo("def f():\n    pass", "python", TokenizadorFalso(), tema)
        assertEquals(2, r.size)
        assertEquals("def", r[0][0].texto)
        assertEquals(0xFFC586C0.toInt(), r[0][0].color)
        assertEquals(" f():", r[0][1].texto)
        assertNull(r[0][1].color)
        assertEquals("    pass", r[1].joinToString("") { it.texto })
    }

    @Test fun test_sin_lenguaje_o_sin_gramatica_sale_texto_plano_por_lineas() {
        val r = resaltarCodigo("a\nb\n", null, TokenizadorFalso(), tema)
        assertEquals(listOf("a", "b", ""), r.map { l -> l.joinToString("") { it.texto } })
        assertTrue(r.flatten().all { it.color == null })
    }

    @Test fun test_un_tokenizador_con_rangos_malos_no_rompe_el_texto() {
        val malo = object : Tokenizador {
            override fun lineas(codigo: String, lenguaje: String?) = listOf(listOf(Token(5, 2, listOf("keyword")), Token(0, 99, listOf("keyword"))))
        }
        val r = resaltarCodigo("abc", "python", malo, tema)
        assertEquals("abc", r.single().joinToString("") { it.texto })
    }

    @Test fun test_alcance_de_los_nombres_de_lenguaje_de_los_bloques() {
        assertEquals("source.python", alcanceDeLenguaje("python"))
        assertEquals("source.python", alcanceDeLenguaje("py"))
        assertEquals("source.python", alcanceDeLenguaje("Python3"))
        assertEquals("source.js", alcanceDeLenguaje("javascript"))
        assertEquals("source.ts", alcanceDeLenguaje("typescript"))
        assertEquals("source.shell", alcanceDeLenguaje("bash"))
        assertEquals("source.shell", alcanceDeLenguaje("sh"))
        assertEquals("source.yaml", alcanceDeLenguaje("yml"))
        assertEquals("source.cpp", alcanceDeLenguaje("c++"))
        assertEquals("source.json", alcanceDeLenguaje("json"))
        assertNull(alcanceDeLenguaje("kotlin"))
        assertNull(alcanceDeLenguaje("lenguaje-inventado"))
        assertNull(alcanceDeLenguaje(null))
        assertNull(alcanceDeLenguaje("../../x"))
    }

    @Test fun test_todos_los_temas_incluidos_se_leen() {
        val dir = File("build/generated/assets/copiarGramaticas/textmate/themes")
        val temas = dir.listFiles { f -> f.name.endsWith(".json") }!!
        assertTrue(temas.size >= 20)
        temas.forEach { f ->
            val t = TemaCodigo.desdeJson(f.readText())
            assertTrue("${f.name} sin reglas", t.cantidadReglas > 10)
            assertNotNull(t.estiloPara(listOf("source.python", "keyword.control.flow.python")) ?: t.estiloPara(listOf("source.python", "keyword.control")) ?: t.estiloPara(listOf("keyword")))
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class ResaltadorTextMateTest {
    private val tokenizador by lazy { TokenizadorTextMate(RuntimeEnvironment.getApplication()) }

    @Test fun test_python_real_colorea_palabras_clave_cadenas_y_comentarios() {
        val tema = TemaCodigo.desdeJson(File("build/generated/assets/copiarGramaticas/textmate/themes/dark-plus.json").readText())
        val r = resaltarCodigo("def hola(x):\n    return 'a'  # fin", "python", tokenizador, tema)
        assertEquals(2, r.size)
        assertEquals("def hola(x):\n    return 'a'  # fin", r.joinToString("\n") { l -> l.joinToString("") { it.texto } })
        fun colorDe(linea: Int, texto: String) = r[linea].first { it.texto == texto }.color
        assertNotNull(colorDe(0, "def"))
        assertNotNull(colorDe(1, "return"))
        assertNotNull(r[1].firstOrNull { it.texto == "'a'" && it.color != null })        // la cadena entera, de un color
        assertNotNull(r[1].firstOrNull { it.texto == "# fin" && it.color != null })      // el comentario entero
    }

    @Test fun test_lenguaje_sin_gramatica_da_null_y_texto_plano() {
        assertNull(tokenizador.lineas("fun main() {}", "kotlin"))
        val r = resaltarCodigo("fun main() {}", "kotlin", tokenizador, TemaCodigo.desdeJson("{}"))
        assertEquals("fun main() {}", r.single().single().texto)
    }

    @Test fun test_codigo_enorme_se_recorta_sin_colgarse() {
        val grande = (1..5000).joinToString("\n") { "x$it = $it" }
        val r = resaltarCodigo(grande, "python", tokenizador, TemaCodigo.desdeJson("{}"))
        assertEquals(grande, r.joinToString("\n") { l -> l.joinToString("") { it.texto } })
    }
}
