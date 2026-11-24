package dev.colmenide.app.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LenguajeArchivoTest {
    @Test fun test_alcance_por_extension_y_nombre() {
        val casos = mapOf(
            "main.py" to "source.python",
            "index.js" to "source.js",
            "vite.config.mjs" to "source.js",
            "App.jsx" to "source.js.jsx",
            "tipos.ts" to "source.ts",
            "App.tsx" to "source.tsx",
            "Main.java" to "source.java",
            "util.h" to "source.c",
            "main.cpp" to "source.cpp",
            "lib.hpp" to "source.cpp",
            "main.rs" to "source.rust",
            "index.html" to "text.html.basic",
            "estilos.css" to "source.css",
            "tema.scss" to "source.css.scss",
            "package.json" to "source.json",
            "tsconfig.jsonc" to "source.json.comments",
            "README.MD" to "text.html.markdown",
            "instalar.sh" to "source.shell",
            "Cargo.toml" to "source.toml",
            "ci.yml" to "source.yaml",
            "pom.xml" to "text.xml",
            "Makefile" to "source.makefile",
            "reglas.mk" to "source.makefile",
            "CMakeLists.txt" to "source.cmake",
            ".env" to "source.dotenv",
            "consulta.sql" to "source.sql",
            "config.ini" to "source.ini",
            "cambios.patch" to "source.diff",
        )
        casos.forEach { (archivo, alcance) -> assertEquals(archivo, alcance, LenguajeArchivo.alcance(archivo)) }
        assertNull(LenguajeArchivo.alcance("datos.bin"))
        assertNull(LenguajeArchivo.alcance("LICENSE"))
    }

    @Test fun test_alcance_con_ruta_completa() {
        assertEquals("source.python", LenguajeArchivo.alcance("proyecto/src/main.py"))
        assertEquals("source.cmake", LenguajeArchivo.alcance("proyecto/CMakeLists.txt"))
    }
}
