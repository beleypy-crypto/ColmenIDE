package dev.colmenide.app.termux

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Los nombres de los extras deben ser exactamente los de Termux (com.termux.RUN_COMMAND_*). */
class ExtrasRunCommandTest {
    private val respuesta = Any()

    @Test fun test_nombres_exactos_de_termux() {
        val extras = extrasRunCommand(PeticionTermux(listOf("-c", "echo hola"), entrada = "datos", etiqueta = "prueba"), respuesta)
        assertEquals(
            setOf(
                "com.termux.RUN_COMMAND_PATH",
                "com.termux.RUN_COMMAND_ARGUMENTS",
                "com.termux.RUN_COMMAND_BACKGROUND",
                "com.termux.RUN_COMMAND_COMMAND_LABEL",
                "com.termux.RUN_COMMAND_PENDING_INTENT",
                "com.termux.RUN_COMMAND_STDIN",
            ),
            extras.keys,
        )
        assertEquals("\$PREFIX/bin/bash", extras["com.termux.RUN_COMMAND_PATH"])
        assertArrayEquals(arrayOf("-c", "echo hola"), extras["com.termux.RUN_COMMAND_ARGUMENTS"] as Array<*>)
        assertEquals(true, extras["com.termux.RUN_COMMAND_BACKGROUND"])
        assertEquals("datos", extras["com.termux.RUN_COMMAND_STDIN"])
        assertEquals(respuesta, extras["com.termux.RUN_COMMAND_PENDING_INTENT"])
    }

    @Test fun test_sin_entrada_no_manda_stdin() {
        val extras = extrasRunCommand(PeticionTermux(listOf("-c", "true"), etiqueta = "x"), respuesta)
        assertFalse(extras.containsKey("com.termux.RUN_COMMAND_STDIN"))
    }
}
