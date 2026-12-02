package dev.colmenide.app.proyectos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlantillasTest {
    @Test fun test_cada_plantilla_tiene_su_archivo_principal() {
        val principal = mapOf(
            Plantilla.PYTHON to "main.py",
            Plantilla.APRENDE_PYTHON to "lecciones/01_hola.py",
            Plantilla.NODE to "index.js",
            Plantilla.EXPRESS to "server.js",
            Plantilla.WEB to "index.html",
            Plantilla.REACT to "src/App.jsx",
            Plantilla.JAVA to "Main.java",
            Plantilla.CPP to "main.cpp",
            Plantilla.RUST to "src/main.rs",
        )
        principal.forEach { (plantilla, archivo) ->
            assertTrue("$plantilla sin $archivo", plantilla.archivos("hola").containsKey(archivo))
        }
        assertEquals(emptyMap<String, String>(), Plantilla.VACIO.archivos("hola"))
        assertEquals(Plantilla.entries.toSet(), principal.keys + Plantilla.VACIO)
    }

    @Test fun test_package_json_es_json_valido() {
        listOf(Plantilla.NODE, Plantilla.EXPRESS, Plantilla.REACT).forEach {
            val json = Json.parseToJsonElement(it.archivos("Mi Web").getValue("package.json")).jsonObject
            assertTrue("$it sin scripts", json.containsKey("scripts"))
        }
    }

    @Test fun test_nombre_de_paquete_rust() {
        assertTrue(Plantilla.RUST.archivos("Mi App ñ").getValue("Cargo.toml").contains("name = \"mi_app\""))
        assertTrue(Plantilla.RUST.archivos("123").getValue("Cargo.toml").contains("name = \"app\""))
        assertEquals("mi_app", nombrePaqueteRust("Mi App ñ"))
        assertEquals("app_2", nombrePaqueteRust("App 2"))
    }

    @Test fun test_las_plantillas_con_codigo_ignoran_lo_generado() {
        Plantilla.entries.filter { it != Plantilla.VACIO }.forEach {
            assertTrue("$it sin .gitignore", it.archivos("x").containsKey(".gitignore"))
        }
        assertTrue(Plantilla.REACT.archivos("x").getValue(".gitignore").contains("node_modules"))
        assertTrue(Plantilla.RUST.archivos("x").getValue(".gitignore").contains("target"))
    }

    @Test fun test_plantilla_python_es_proyecto_uv() {
        val archivos = Plantilla.PYTHON.archivos("Mi App ñ")
        val pyproject = archivos.getValue("pyproject.toml")
        assertTrue(pyproject, pyproject.contains("[project]"))
        assertTrue(pyproject, pyproject.contains("name = \"mi-app\""))
        assertTrue(pyproject, pyproject.contains("dependencies = []"))
        assertTrue(pyproject, pyproject.contains("requires-python"))
        assertTrue(archivos.getValue(".gitignore").contains(".venv/"))
        assertEquals("app", nombrePaquetePython("ñ"))
        assertEquals("hola-mundo_2", nombrePaquetePython("Hola Mundo_2"))
    }
}
