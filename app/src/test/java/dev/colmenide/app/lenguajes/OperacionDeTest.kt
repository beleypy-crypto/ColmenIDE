package dev.colmenide.app.lenguajes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Al volver a la pantalla, las instalaciones que seguían en marcha se reconocen por su comando. */
class OperacionDeTest {
    private val lenguajes = listOf(
        Lenguaje("python", "Python", listOf("python", "uv"), true, null, 0, 100),
        Lenguaje("javascript", "JavaScript", listOf("nodejs-lts", "npm"), false, null, 0, 80),
        Lenguaje("rust", "Rust", listOf("rust"), false, null, 0, 600),
    )
    private val opciones = "-y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold"

    @Test fun test_pyright_con_uv() {
        assertEquals(
            Operacion("pyright", true, "s1", complemento = true),
            operacionDe("/data/pkg install $opciones nodejs-lts && uv tool install --force pyright", "s1", lenguajes),
        )
        assertEquals(Operacion("pyright", false, "s2", complemento = true), operacionDe("uv tool uninstall pyright", "s2", lenguajes))
        // Con la versión fijada también se reconoce al volver a la pantalla.
        assertEquals(
            Operacion("pyright", true, "s3", complemento = true),
            operacionDe("pkg install -y nodejs-lts && uv tool install --force pyright==1.1.414", "s3", lenguajes),
        )
    }

    @Test fun test_complemento_y_lenguaje_con_pkg() {
        assertEquals(Operacion("ruff", true, "s", complemento = true), operacionDe("pkg install $opciones ruff", "s", lenguajes))
        assertEquals(Operacion("rust", false, "s"), operacionDe("pkg uninstall $opciones rust", "s", lenguajes))
        assertNull(operacionDe("python main.py", "s", lenguajes))
        assertNull(operacionDe("pkg update", "s", lenguajes))
    }
}
