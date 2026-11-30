package dev.colmenide.app.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class MigasTest {
    private val texto = "class Perro:\n    def ladrar(self):\n        pass\n\n    def correr(self):\n        pass\n\ndef principal():\n    pass\n"

    @Test fun test_cada_simbolo_sabe_donde_acaba() {
        val s = simbolosSencillos(texto, "py")
        assertEquals(listOf("Perro" to 5, "ladrar" to 2, "correr" to 5, "principal" to 8), s.map { it.nombre to it.fin })
    }

    @Test fun test_cadena_de_simbolos_en_una_linea() {
        val s = simbolosSencillos(texto, "py")
        assertEquals(listOf("Perro", "ladrar"), cadenaDeSimbolos(s, 2).map { it.nombre })
        assertEquals(listOf("Perro"), cadenaDeSimbolos(s, 3).map { it.nombre }) // línea vacía entre métodos
        assertEquals(listOf("principal"), cadenaDeSimbolos(s, 8).map { it.nombre })
        assertEquals(emptyList<Simbolo>(), cadenaDeSimbolos(s, 99))
    }

    @Test fun test_migas() {
        assertEquals(listOf("demo", "src", "main.py"), migas("demo/src/main.py", "demo", emptyList()))
        val s = simbolosSencillos(texto, "py")
        assertEquals(listOf("demo", "a.py", "Perro", "correr"), migas("demo/a.py", "demo", cadenaDeSimbolos(s, 5)))
    }

    @Test fun test_nombre_de_lenguaje() {
        assertEquals("Python", nombreDeLenguaje("p/a.py"))
        assertEquals("TypeScript", nombreDeLenguaje("p/a.tsx"))
        assertEquals("C++", nombreDeLenguaje("p/a.hpp"))
        assertEquals("Texto", nombreDeLenguaje("p/notas.txt"))
        assertEquals("Texto", nombreDeLenguaje("p/Makefile"))
    }

    @Test fun test_nombre_nuevo_valido_para_renombrar() {
        assertEquals(true, nombreDeSimboloValido("total", "suma"))
        assertEquals(true, nombreDeSimboloValido("_privado2", "x"))
        assertEquals(true, nombreDeSimboloValido("ñandú", "x"))
        assertEquals(false, nombreDeSimboloValido("suma", "suma")) // igual
        assertEquals(false, nombreDeSimboloValido("", "x"))
        assertEquals(false, nombreDeSimboloValido("2x", "x"))
        assertEquals(false, nombreDeSimboloValido("a b", "x"))
        assertEquals(false, nombreDeSimboloValido("class", "x")) // palabra reservada
        assertEquals(false, nombreDeSimboloValido("None", "x"))
    }

    @Test fun test_palabra_bajo_el_cursor() {
        assertEquals("total", palabraEn("x = total + 1", 6))
        assertEquals("total", palabraEn("x = total + 1", 4)) // al principio
        assertEquals("total", palabraEn("x = total + 1", 9)) // justo al final
        assertEquals("x", palabraEn("x = total", 0))
        assertEquals("", palabraEn("x = total", 2)) // entre espacios
        assertEquals("ñandú", palabraEn("a = ñandú", 7))
        assertEquals("", palabraEn("", 0))
    }
}
