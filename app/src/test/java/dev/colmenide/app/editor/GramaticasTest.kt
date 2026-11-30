package dev.colmenide.app.editor

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Comprueba los assets que genera la tarea copiarGramaticas (corre antes de las pruebas). */
class GramaticasTest {
    private val base = File("build/generated/assets/copiarGramaticas")

    private fun json(ruta: String) = Json.parseToJsonElement(File(base, ruta).readText()).jsonObject

    @Test fun test_cada_alcance_tiene_su_gramatica() {
        val lenguajes = json("textmate/languages.json")["languages"]!!.jsonArray.map { it.jsonObject }
        val alcances = lenguajes.map { it["scopeName"]!!.jsonPrimitive.content }.toSet()
        LenguajeArchivo.alcances.forEach { assertTrue("falta $it", it in alcances) }
        lenguajes.forEach { l ->
            val gramatica = json(l["grammar"]!!.jsonPrimitive.content)
            assertEquals(l["scopeName"]!!.jsonPrimitive.content, gramatica["scopeName"]!!.jsonPrimitive.content)
            l["languageConfiguration"]?.let { assertTrue(File(base, it.jsonPrimitive.content).isFile) }
        }
    }

    @Test fun test_temas_claro_y_oscuro() {
        assertTrue(File(base, RegistroTextMate.TEMA_OSCURO).isFile)
        assertTrue(File(base, RegistroTextMate.TEMA_CLARO).isFile)
    }

    @Test fun test_fuentes_incluidas() {
        assertTrue(File(base, "textmate/fonts/FiraCode-Regular.ttf").length() > 100_000)
    }
}
