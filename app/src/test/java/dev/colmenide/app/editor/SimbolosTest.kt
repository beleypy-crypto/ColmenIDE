package dev.colmenide.app.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class SimbolosTest {
    private fun nombres(texto: String, ext: String) = simbolosSencillos(texto, ext).map { "${it.tipo} ${it.nombre} ${it.linea}:${it.columna}/${it.nivel}" }

    @Test fun test_python() {
        val texto = "import os\n\nclass Perro(Animal):\n    def ladrar(self):\n        pass\n\nasync def principal():\n    x = 1\n"
        assertEquals(
            listOf("clase Perro 2:6/0", "método ladrar 3:8/1", "función principal 6:10/0"),
            nombres(texto, "py"),
        )
    }

    @Test fun test_javascript_y_typescript() {
        val texto = "function hola(a) {}\nexport class Caja {}\nconst suma = (a, b) => a + b\nlet x = 3\nexport async function* gen() {}\n"
        assertEquals(
            listOf("función hola 0:9/0", "clase Caja 1:13/0", "función suma 2:6/0", "función gen 4:23/0"),
            nombres(texto, "ts"),
        )
    }

    @Test fun test_rust() {
        val texto = "struct Punto { x: i32 }\nimpl Punto {\n    pub fn nuevo() -> Self { todo!() }\n}\nfn main() {}\n"
        assertEquals(
            listOf("estructura Punto 0:7/0", "impl Punto 1:5/0", "método nuevo 2:11/1", "función main 4:3/0"),
            nombres(texto, "rs"),
        )
    }

    @Test fun test_java_kotlin_y_cpp() {
        assertEquals(
            listOf("clase Hola 0:13/0", "método main 1:23/1"),
            nombres("public class Hola {\n    public static void main(String[] args) {\n        if (x) {}\n    }\n}\n", "java"),
        )
        assertEquals(listOf("clase A 0:6/0", "método f 1:8/1"), nombres("class A {\n    fun f() = 1\n}\n", "kt"))
        assertEquals(
            listOf("estructura P 0:7/0", "función main 1:4/0"),
            nombres("struct P { int x; };\nint main(int argc, char** argv) {\n    while (1) {}\n    return 0;\n}\n", "cpp"),
        )
    }

    @Test fun test_lenguaje_desconocido() {
        assertEquals(emptyList<Simbolo>(), simbolosSencillos("def f(): pass", "txt"))
    }

    @Test fun test_lineas_de_asteriscos_no_son_funciones_ni_tardan() {
        // Cabeceras de STM32Cube y doxygen: con la regla vieja ICU (Android) tardaba segundos.
        val texto = listOf(" " + "*".repeat(78), "*".repeat(78), " " + "* ".repeat(40), "int" + " *".repeat(40), "x".repeat(5000))
            .joinToString("\n") + "\nint suma(int a, int b) {\n"
        val t0 = System.nanoTime()
        assertEquals(listOf("función suma 5:4/0"), nombres(texto, "c"))
        assert((System.nanoTime() - t0) / 1_000_000 < 500)
    }
}
