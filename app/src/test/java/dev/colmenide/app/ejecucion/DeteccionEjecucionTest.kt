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

    @Test fun test_python_con_requirements_ofrece_instalar() {
        val plan = detectar(setOf("requirements.txt", "main.py"))!!
        assertEquals("python main.py", plan.comando)
        assertEquals("pip install -r requirements.txt", plan.preparacion)
        assertEquals("pip install .", detectar(setOf("pyproject.toml", "app.py"))!!.preparacion)
    }

    @Test fun test_python_usa_el_activo_o_main() {
        assertEquals("python src/util.py", detectar(setOf("main.py", "src"), activo = "src/util.py")!!.comando)
        assertEquals("python main.py", detectar(setOf("main.py", "README.md"), activo = "README.md")!!.comando)
        assertEquals("python app.py", detectar(setOf("app.py"))!!.comando)
    }

    @Test fun test_web_estatica_sirve_con_python() {
        val plan = detectar(setOf("index.html", "app.js", "estilos.css"), activo = "app.js")!!
        assertEquals("python -m http.server 8000 --bind 127.0.0.1", plan.comando)
    }

    @Test fun test_archivos_sueltos_por_extension() {
        assertEquals("python hola.py", detectar(setOf("hola.py"), activo = "hola.py")!!.comando)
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
        assertEquals("python 'mi programa.py'", detectar(setOf("mi programa.py"), activo = "mi programa.py")!!.comando)
        assertEquals("python 'l'\\''apóstrofo.py'", detectar(setOf("l'apóstrofo.py"), activo = "l'apóstrofo.py")!!.comando)
        assertEquals("python '\$HOME.py'", detectar(setOf("\$HOME.py"), activo = "\$HOME.py")!!.comando)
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
        assertEquals("python main.py", detectar(setOf("colmenide.json", "main.py"), contenidos = mapOf("colmenide.json" to "no es json"))!!.comando)
    }

    @Test fun test_titulos() {
        assertEquals("▶ main.py", detectar(setOf("main.py"))!!.titulo)
        assertEquals("▶ npm run dev", detectar(setOf("package.json", "node_modules"), contenidos = mapOf("package.json" to """{"scripts": {"dev": "vite"}}"""))!!.titulo)
    }

    @Test fun test_nombres_que_empiezan_por_guion() {
        assertEquals("python ./-x.py", detectar(setOf("-x.py"), activo = "-x.py")!!.comando)
        assertEquals("./-x.py", comillas("-x.py"))
    }
}
