package dev.colmenide.app.comunidad

import dev.colmenide.app.proyectos.Plantilla
import dev.colmenide.app.proyectos.archivos
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AprendePythonTest {
    @get:Rule val tmp = TemporaryFolder()

    private val archivos = Plantilla.APRENDE_PYTHON.archivos("aprende")

    @Test fun test_trae_lecciones_numeradas_y_una_guia() {
        val lecciones = archivos.keys.filter { it.startsWith("lecciones/") && it.endsWith(".py") }.sorted()
        assertTrue(lecciones.toString(), lecciones.size >= 12)
        lecciones.forEachIndexed { i, r -> assertTrue(r, r.startsWith("lecciones/%02d_".format(i + 1))) }
        assertTrue(archivos.containsKey("LEEME.md"))
        // Cada lección acaba con un reto para practicar.
        lecciones.forEach { r -> assertTrue(r, archivos.getValue(r).contains("RETO")) }
    }

    @Test fun test_todas_las_lecciones_son_python_valido() {
        val python = listOf("python3", "python").firstOrNull { p -> runCatching { ProcessBuilder(p, "--version").start().waitFor() == 0 }.getOrDefault(false) }
        assumeTrue("hace falta Python para comprobarlo", python != null)
        val carpeta = tmp.newFolder()
        archivos.filterKeys { it.endsWith(".py") }.forEach { (r, t) -> File(carpeta, r).apply { parentFile.mkdirs(); writeText(t) } }
        val p = ProcessBuilder(python, "-m", "compileall", "-q", carpeta.path).redirectErrorStream(true).start()
        val salida = p.inputStream.bufferedReader().readText()
        assertTrue(salida, p.waitFor() == 0)
    }
}
