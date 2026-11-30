package dev.colmenide.app.lsp

import dev.colmenide.app.ejecucion.CREAR_VENV
import dev.colmenide.app.ejecucion.conUv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PaquetesTest {
    private fun d(codigo: String?, mensaje: String) =
        Diagnostico(0, 0, 0, 5, Severidad.ERROR, mensaje, "Pyrefly", codigo)

    @Test fun test_modulo_faltante_segun_pyrefly() {
        assertEquals("langchain", moduloFaltante(d("missing-import", "Cannot find module `langchain`")))
        assertEquals("langchain", moduloFaltante(d("missing-import", "Cannot find module `langchain.chains`")))
        assertEquals("PIL", moduloFaltante(d("missing-import", "Cannot find module `PIL.Image`")))
        assertEquals("yaml", moduloFaltante(d("missing-source-for-stubs", "Stubs for `yaml` are bundled with Pyrefly but the source files for the package are not found.")))
        assertNull(moduloFaltante(d("unknown-name", "Could not find name `x`")))
        assertNull(moduloFaltante(d("missing-import", "Cannot find module `.hermano`"))) // relativo: es del proyecto
        assertNull(moduloFaltante(d(null, "Cannot find module `x`")))
        assertNull(moduloFaltante(d("missing-import", "sin comillas")))
    }

    @Test fun test_nombre_de_paquete_en_pypi() {
        assertEquals("opencv-python", nombreDePaquete("cv2"))
        assertEquals("pillow", nombreDePaquete("PIL"))
        assertEquals("pyyaml", nombreDePaquete("yaml"))
        assertEquals("scikit-learn", nombreDePaquete("sklearn"))
        assertEquals("beautifulsoup4", nombreDePaquete("bs4"))
        assertEquals("python-dotenv", nombreDePaquete("dotenv"))
        assertEquals("langchain", nombreDePaquete("langchain"))
        assertEquals("requests", nombreDePaquete("requests"))
    }

    @Test fun test_nombre_de_paquete_se_valida() {
        listOf("langchain", "python-dotenv", "a.b_c-1", "x").forEach { assertTrue(it, nombreValido(it)) }
        listOf("", " ", "a b", "x; rm -rf ~", "\$(id)", "`id`", "-e", "--index-url=http://malo", "a/b", "../x", "'", ".oculto", "x".repeat(200), "a\nb")
            .forEach { assertFalse("«$it»", nombreValido(it)) }
        listOf("x; rm -rf ~", "--index-url=http://malo", "").forEach {
            try {
                planInstalarPaquete(setOf("main.py"), null, it)
                throw AssertionError("aceptó «$it»")
            } catch (e: IllegalArgumentException) {
                // bien
            }
        }
    }

    private val proyectoUv = "[project]\nname = \"demo\"\ndependencies = []\n"

    @Test fun test_plan_en_proyecto_de_uv_usa_uv_add() {
        val plan = planInstalarPaquete(setOf("pyproject.toml", "main.py"), proyectoUv, "langchain")
        assertEquals(conUv("uv add langchain"), plan.comando)
        assertEquals("uv add langchain", plan.titulo)
    }

    @Test fun test_plan_sin_proyecto_de_uv_crea_el_venv_e_instala() {
        assertEquals(conUv("$CREAR_VENV && uv pip install langchain"), planInstalarPaquete(setOf("main.py"), null, "langchain").comando)
        assertEquals(
            conUv("$CREAR_VENV && uv pip install langchain"),
            planInstalarPaquete(setOf("pyproject.toml"), "[tool.ruff]\nline-length = 100\n", "langchain").comando,
        )
    }

    private fun ejecutar(plan: dev.colmenide.app.ejecucion.PlanEjecucion): List<String> {
        val dir = kotlin.io.path.createTempDirectory("paq").toFile()
        val bin = File(dir, "bin").apply { mkdir() }
        val registro = File(dir, "uv.log")
        File(bin, "uv").apply {
            writeText("#!/bin/bash\necho \"\$*\" >> ${registro.absolutePath}\n[ \"\$1\" = venv ] && mkdir -p .venv\nexit 0\n")
            setExecutable(true)
        }
        val proyecto = File(dir, "p").apply { mkdir() }
        val pb = ProcessBuilder("bash", "-c", plan.comando).directory(proyecto).redirectErrorStream(true)
        pb.environment()["PATH"] = "${bin.absolutePath}:/usr/bin:/bin"
        val proceso = pb.start()
        val salida = proceso.inputStream.bufferedReader().readText()
        assertEquals(salida, 0, proceso.waitFor())
        return registro.readLines()
    }

    @Test fun test_los_planes_se_ejecutan_de_verdad() {
        assertEquals(listOf("add langchain"), ejecutar(planInstalarPaquete(setOf("pyproject.toml"), proyectoUv, "langchain")))
        assertEquals(listOf("venv", "pip install langchain"), ejecutar(planInstalarPaquete(setOf("main.py"), null, "langchain")))
    }

    @Test fun test_modulo_que_falta_segun_pyright() {
        fun py(codigo: String, mensaje: String) = Diagnostico(0, 0, 0, 5, Severidad.ERROR, mensaje, "Pyright", codigo)
        assertEquals("langchain", moduloFaltante(py("reportMissingImports", "Import \"langchain.chains\" could not be resolved")))
        assertEquals("yaml", moduloFaltante(py("reportMissingModuleSource", "Import \"yaml\" could not be resolved from source")))
        assertNull(moduloFaltante(py("reportMissingImports", "Import \".hermano\" could not be resolved")))
        assertNull(moduloFaltante(py("reportAttributeAccessIssue", "Import \"x\" could not be resolved")))
    }
}
