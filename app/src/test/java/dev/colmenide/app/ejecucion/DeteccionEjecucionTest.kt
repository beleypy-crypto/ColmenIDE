package dev.colmenide.app.ejecucion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeteccionEjecucionTest {
    private fun detectar(archivos: Set<String>, activo: String? = null, contenidos: Map<String, String> = emptyMap()) =
        detectarEjecucion(archivos, activo) { contenidos[it] }

    @Test fun test_configuracion_propia_manda() {
        val plan = detectar(setOf("colmenide.json", "package.json"), contenidos = mapOf("colmenide.json" to """{"ejecutar": "make demo"}"""))!!
        assertEquals("make demo", plan.comando)
    }

    @Test fun test_node_con_y_sin_node_modules() {
        val pj = mapOf("package.json" to """{"scripts": {"start": "node index.js"}}""")
        assertEquals("npm install && npm start", detectar(setOf("package.json"), contenidos = pj)!!.comando)
        assertEquals("npm start", detectar(setOf("package.json", "node_modules"), contenidos = pj)!!.comando)
    }

    @Test fun test_node_prefiere_dev_luego_start_luego_main() {
        val con = setOf("package.json", "node_modules")
        assertEquals("npm run dev", detectar(con, contenidos = mapOf("package.json" to """{"scripts": {"dev": "vite", "start": "x"}}"""))!!.comando)
        assertEquals("node server.js", detectar(con, contenidos = mapOf("package.json" to """{"main": "server.js"}"""))!!.comando)
        assertEquals("node index.js", detectar(con, contenidos = mapOf("package.json" to """{"name": "x"}"""))!!.comando)
    }

    @Test fun test_cargo() {
        assertEquals("cargo run", detectar(setOf("Cargo.toml", "src"), activo = "src/main.rs")!!.comando)
    }

    @Test fun test_maven_y_gradle() {
        assertEquals("mvn -q compile exec:java", detectar(setOf("pom.xml"))!!.comando)
        assertEquals("gradle run", detectar(setOf("build.gradle.kts"))!!.comando)
        assertEquals("gradle run", detectar(setOf("build.gradle"))!!.comando)
    }

    @Test fun test_cmake_usa_el_primer_ejecutable() {
        val cm = mapOf("CMakeLists.txt" to "project(x)\nadd_executable( juego main.cpp)\nadd_executable(otro b.cpp)\n")
        assertEquals("cmake -S . -B build && cmake --build build && ./build/juego", detectar(setOf("CMakeLists.txt"), contenidos = cm)!!.comando)
        assertEquals("cmake -S . -B build && cmake --build build", detectar(setOf("CMakeLists.txt"), contenidos = mapOf("CMakeLists.txt" to "project(x)"))!!.comando)
    }

    @Test fun test_make_con_y_sin_run() {
        assertEquals("make run", detectar(setOf("Makefile"), contenidos = mapOf("Makefile" to "all:\n\tcc a.c\nrun: all\n\t./a.out\n"))!!.comando)
        assertEquals("make", detectar(setOf("Makefile"), contenidos = mapOf("Makefile" to "all:\n\tcc a.c\n"))!!.comando)
    }

    @Test fun test_web_estatica_sirve_con_python() {
        val plan = detectar(setOf("index.html", "app.js", "estilos.css"), activo = "app.js")!!
        assertEquals("python -m http.server 8000 --bind 127.0.0.1", plan.comando)
    }

    @Test fun test_archivos_sueltos_por_extension() {
        assertEquals(conUv("$CREAR_VENV && .venv/bin/python hola.py"), detectar(setOf("hola.py"), activo = "hola.py")!!.comando)
        assertEquals("node hola.js", detectar(setOf("hola.js"), activo = "hola.js")!!.comando)
        assertEquals("java Main.java", detectar(setOf("Main.java"), activo = "Main.java")!!.comando)
        assertEquals(
            "mkdir -p .colmenide && clang++ -std=c++20 -g main.cpp -o .colmenide/main && ./.colmenide/main",
            detectar(setOf("main.cpp"), activo = "main.cpp")!!.comando,
        )
        assertEquals(
            "mkdir -p .colmenide && clang -std=c17 -g prueba.c -o .colmenide/prueba && ./.colmenide/prueba",
            detectar(setOf("prueba.c"), activo = "prueba.c")!!.comando,
        )
        assertEquals(
            "mkdir -p .colmenide && rustc hola.rs -o .colmenide/hola && ./.colmenide/hola",
            detectar(setOf("hola.rs"), activo = "hola.rs")!!.comando,
        )
        assertEquals("bash instalar.sh", detectar(setOf("instalar.sh"), activo = "instalar.sh")!!.comando)
        assertEquals("java Main.java", detectar(setOf("Main.java", "README.md"))!!.comando)
    }

    @Test fun test_rutas_con_espacios_y_comillas() {
        assertEquals(".venv/bin/python 'mi programa.py'", detectar(setOf("mi programa.py", ".venv"), activo = "mi programa.py")!!.comando)
        assertEquals(".venv/bin/python 'l'\\''apóstrofo.py'", detectar(setOf("l'apóstrofo.py", ".venv"), activo = "l'apóstrofo.py")!!.comando)
        assertEquals(".venv/bin/python '\$HOME.py'", detectar(setOf("\$HOME.py", ".venv"), activo = "\$HOME.py")!!.comando)
        assertEquals(
            "mkdir -p .colmenide && clang++ -std=c++20 -g 'mi juego.cpp' -o '.colmenide/mi juego' && './.colmenide/mi juego'",
            detectar(setOf("mi juego.cpp"), activo = "mi juego.cpp")!!.comando,
        )
        assertEquals("'a b'", comillas("a b"))
        assertEquals("main.py", comillas("main.py"))
        assertEquals("''", comillas(""))
    }

    @Test fun test_nada_que_ejecutar() {
        assertNull(detectar(setOf("README.md", "notas.txt"), activo = "README.md"))
        assertNull(detectar(emptySet()))
    }

    @Test fun test_json_mal_formado_no_rompe() {
        assertEquals("npm start", detectar(setOf("package.json", "node_modules"), contenidos = mapOf("package.json" to "{roto"))!!.comando)
        assertEquals(".venv/bin/python main.py", detectar(setOf("colmenide.json", "main.py", ".venv"), contenidos = mapOf("colmenide.json" to "no es json"))!!.comando)
    }

    @Test fun test_titulos() {
        assertEquals("▶ main.py", detectar(setOf("main.py"))!!.titulo)
        assertEquals("▶ npm run dev", detectar(setOf("package.json", "node_modules"), contenidos = mapOf("package.json" to """{"scripts": {"dev": "vite"}}"""))!!.titulo)
    }

    @Test fun test_nombres_que_empiezan_por_guion() {
        assertEquals(".venv/bin/python ./-x.py", detectar(setOf("-x.py", ".venv"), activo = "-x.py")!!.comando)
        assertEquals("./-x.py", comillas("-x.py"))
    }

    // --- Python con uv (plan 8) -------------------------------------------------

    private val proyectoUv = mapOf("pyproject.toml" to "[project]\nname = \"demo\"\ndependencies = []\n")

    @Test fun test_python_con_pyproject_usa_uv_run() {
        val plan = detectar(setOf("pyproject.toml", "main.py"), contenidos = proyectoUv)!!
        assertEquals(conUv("uv run main.py"), plan.comando)
        assertNull(plan.preparacion) // uv run instala lo que falte
        assertEquals(conUv("uv run src/util.py"), detectar(setOf("pyproject.toml", "src"), activo = "src/util.py", contenidos = proyectoUv)!!.comando)
    }

    @Test fun test_pyproject_sin_project_es_como_un_script() {
        val plan = detectar(setOf("pyproject.toml", "main.py"), contenidos = mapOf("pyproject.toml" to "[tool.ruff]\nline-length = 100\n"))!!
        assertEquals(conUv("$CREAR_VENV && .venv/bin/python main.py"), plan.comando)
    }

    @Test fun test_requirements_crea_venv_e_instala_con_uv() {
        val plan = detectar(setOf("requirements.txt", "main.py"))!!
        assertEquals(conUv("$CREAR_VENV && .venv/bin/python main.py"), plan.comando)
        assertEquals(conUv("$CREAR_VENV && uv pip install -r requirements.txt"), plan.preparacion)
        // El diálogo muestra algo legible, no la orden completa con la comprobación de uv.
        assertEquals("uv pip install -r requirements.txt", plan.explicacion)
    }

    @Test fun test_requirements_con_venv_no_pregunta() {
        val plan = detectar(setOf("requirements.txt", "app.py", ".venv"))!!
        assertEquals(".venv/bin/python app.py", plan.comando)
        assertNull(plan.preparacion)
    }

    @Test fun test_py_suelto_usa_el_venv() {
        assertEquals(".venv/bin/python src/util.py", detectar(setOf("main.py", "src", ".venv"), activo = "src/util.py")!!.comando)
        assertEquals(".venv/bin/python main.py", detectar(setOf("main.py", "README.md", ".venv"), activo = "README.md")!!.comando)
        assertEquals(conUv("$CREAR_VENV && .venv/bin/python app.py"), detectar(setOf("app.py"))!!.comando)
    }

    @Test fun test_entorno_python() {
        assertEquals(conUv("uv sync"), planEntornoPython(setOf("pyproject.toml", "main.py")) { proyectoUv[it] }!!.comando)
        assertEquals(conUv("$CREAR_VENV && uv pip install -r requirements.txt"), planEntornoPython(setOf("requirements.txt")) { null }!!.comando)
        assertEquals(conUv(CREAR_VENV), planEntornoPython(setOf("hola.py")) { null }!!.comando)
        assertNull(planEntornoPython(setOf("index.js", "package.json")) { null })
    }

    private fun bash(dir: java.io.File, comando: String, path: String): Pair<Int, String> {
        val p = ProcessBuilder("bash", "-c", comando).directory(dir).redirectErrorStream(true)
        p.environment()["PATH"] = path
        val proceso = p.start()
        val salida = proceso.inputStream.bufferedReader().readText()
        return proceso.waitFor() to salida
    }

    @Test fun test_python_sin_uv_explica() {
        val dir = kotlin.io.path.createTempDirectory("sin-uv").toFile()
        val (codigo, salida) = bash(dir, detectar(setOf("main.py"))!!.comando, "/usr/bin:/bin")
        assertEquals(127, codigo)
        org.junit.Assert.assertTrue(salida, "Falta uv" in salida && "Ajustes" in salida)
    }

    @Test fun test_preparar_y_ejecutar_crea_el_venv_una_sola_vez() {
        val dir = kotlin.io.path.createTempDirectory("con-uv").toFile()
        val bin = java.io.File(dir, "bin").apply { mkdir() }
        val registro = java.io.File(dir, "uv.log")
        java.io.File(bin, "uv").apply {
            writeText(
                """
                |#!/bin/bash
                |echo "${'$'}*" >> ${registro.absolutePath}
                |if [ "${'$'}1" = venv ]; then
                |  mkdir -p .venv/bin
                |  printf '#!/bin/bash\necho "py ${'$'}*"\n' > .venv/bin/python
                |  chmod +x .venv/bin/python
                |fi
                |""".trimMargin()
            )
            setExecutable(true)
        }
        val proyecto = java.io.File(dir, "p").apply { mkdir() }
        val plan = detectar(setOf("requirements.txt", "main.py"))!!
        val (codigo, salida) = bash(proyecto, "${plan.preparacion} && ${plan.comando}", "${bin.absolutePath}:/usr/bin:/bin")
        assertEquals(salida, 0, codigo)
        org.junit.Assert.assertTrue(salida, "py main.py" in salida)
        assertEquals(listOf("venv", "pip install -r requirements.txt"), registro.readLines())
    }
}
