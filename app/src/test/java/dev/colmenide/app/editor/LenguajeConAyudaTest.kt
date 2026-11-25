package dev.colmenide.app.editor

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import dev.colmenide.app.lsp.Sugerencia
import dev.colmenide.app.lsp.TipoSugerencia
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.Content
import io.github.rosemoe.sora.text.ContentReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private fun s(etiqueta: String, orden: String = etiqueta, tipo: TipoSugerencia = TipoSugerencia.VARIABLE) =
    Sugerencia(etiqueta, etiqueta, null, tipo, orden, etiqueta)

class FiltrarSugerenciasTest {
    @Test fun test_primero_las_que_empiezan_luego_las_que_contienen() {
        val lista = listOf(s("__path__", "1"), s("POSIX", "2"), s("path", "3"), s("pardir", "4"), s("defpath", "5"), s("Pathsep", "6"))
        assertEquals(listOf("path", "pardir", "Pathsep", "__path__", "defpath"), filtrar(lista, "pa").map { it.etiqueta })
    }

    @Test fun test_sin_prefijo_todas_por_orden_y_con_limite() {
        val lista = (1..150).map { s("v$it", "%03d".format(151 - it)) }
        val r = filtrar(lista, "")
        assertEquals(100, r.size)
        assertEquals("v150", r.first().etiqueta)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LenguajeConAyudaTest {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private class Base : EmptyLanguage() {
        var llamadas = 0
        override fun requireAutoComplete(c: ContentReference, p: CharPosition, pub: CompletionPublisher, b: Bundle) { llamadas++ }
    }

    private fun pedir(lenguaje: LenguajeConAyuda, texto: String, columna: Int): List<String> {
        val publicador = CompletionPublisher(Handler(Looper.getMainLooper()), {}, 0)
        lenguaje.requireAutoComplete(ContentReference(Content(texto)), CharPosition(0, columna), publicador, Bundle())
        publicador.updateList(true)
        shadowOf(Looper.getMainLooper()).idle()
        return publicador.items.map { it.label.toString() + "/" + it.prefixLength }
    }

    @Test fun test_sugerencias_con_prefijo() {
        var posicion: Pair<Int, Int>? = null
        val l = LenguajeConAyuda(Base(), alcance) { li, co, texto -> posicion = li to co; assertEquals("p", texto); listOf(s("print", "b"), s("pass", "a"), s("x")) }
        assertEquals(listOf("pass/1", "print/1"), pedir(l, "p", 1))
        assertEquals(0 to 1, posicion)
    }

    @Test fun test_tras_punto_pregunta_sin_prefijo() {
        val l = LenguajeConAyuda(Base(), alcance) { _, _, _ -> listOf(s("path"), s("sep")) }
        assertEquals(listOf("path/0", "sep/0"), pedir(l, "os.", 3))
    }

    @Test fun test_tras_import_o_from_import_pregunta_sin_prefijo() {
        var veces = 0
        val l = LenguajeConAyuda(Base(), alcance) { _, _, _ -> veces++; listOf(s("os"), s("sys")) }
        assertEquals(listOf("os/0", "sys/0"), pedir(l, "import ", 7))
        assertEquals(listOf("os/0", "sys/0"), pedir(l, "from pathlib import ", 20))
        assertEquals(listOf("os/0", "sys/0"), pedir(l, "from pathlib import Path, ", 25))
        assertEquals(3, veces)
    }

    @Test fun test_contexto_de_import() {
        assertTrue(esContextoDeImport("import "))
        assertTrue(esContextoDeImport("    import os, "))
        assertTrue(esContextoDeImport("from a.b import "))
        assertTrue(esContextoDeImport("from a import x, "))
        assertTrue(!esContextoDeImport("x = "))
        assertTrue(!esContextoDeImport("important = "))
        assertTrue(!esContextoDeImport("from a "))
    }

    @Test fun test_sin_prefijo_ni_punto_no_pregunta() {
        var veces = 0
        val l = LenguajeConAyuda(Base(), alcance) { _, _, _ -> veces++; listOf(s("x")) }
        assertTrue(pedir(l, "x = ", 4).isEmpty())
        assertEquals(0, veces)
    }

    @Test fun test_sin_ayuda_ofrece_palabras_clave_y_funciones_basicas() {
        val l = LenguajeConAyuda(Base(), alcance) { _, _, _ -> null }
        assertEquals(listOf("import/3", "ImportError/3", "ImportWarning/3").sorted(), pedir(l, "imp", 3).filter { it.startsWith("import") || it.startsWith("Import") }.sorted())
        assertTrue(pedir(l, "pri", 3).contains("print/3"))
        assertTrue(pedir(l, "de", 2).containsAll(listOf("def/2", "del/2")))
        assertTrue(pedir(l, "x = ", 4).isEmpty()) // sin prefijo no se sugiere nada
    }

    @Test fun test_palabras_clave_de_respaldo() {
        val r = sugerenciasLocales("fo").map { it.etiqueta }
        assertTrue(r.toString(), "for" in r && "format" in r && "from" !in r)
        assertTrue("from" in sugerenciasLocales("FR").map { it.etiqueta }) // sin distinguir mayúsculas
        assertTrue(sugerenciasLocales("zzz").isEmpty())
        assertTrue(sugerenciasLocales("").isEmpty())
    }

    @Test fun test_sin_ayuda_usa_el_lenguaje_base() {
        val base = Base()
        val l = LenguajeConAyuda(base, alcance) { _, _, _ -> null }
        pedir(l, "pri", 3)
        assertEquals(1, base.llamadas)
    }
}
