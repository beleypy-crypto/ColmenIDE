package dev.miapp.pruebaeditores.web

import org.junit.Assert.assertEquals
import org.junit.Test

class LiteralJsTest {
    @Test
    fun escapaComillasBarrasYSaltos() {
        assertEquals("\"a\\\"b\\\\c\\nd\"", comoLiteralJs("a\"b\\c\nd"))
    }

    @Test
    fun escapaSeparadoresDeLineaUnicode() {
        assertEquals("\"\\u2028\\u2029\"", comoLiteralJs("  "))
    }

    @Test
    fun conservaTildesYEmoji() {
        assertEquals("\"ñá😀\"", comoLiteralJs("ñá😀"))
    }
}
