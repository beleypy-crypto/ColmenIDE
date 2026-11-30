package dev.colmenide.app.agente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExclusionesTest {
    @Test fun test_secretos() {
        listOf(".env", ".env.local", "config/.env.production", "id_rsa", "id_rsa.pub", "id_ed25519", "clave.pem", "tls/server.key",
            "firma.jks", "mi.keystore", "cert.p12", "cert.pfx", "credentials.json", "aws/credentials", "secrets.yaml", "secrets/db.txt",
            ".npmrc", ".pypirc", ".netrc", "service-account.json", "api.secret",
            "prod.env", ".envrc", "secret.yaml", "client_secret_123.json", "app/google-services.json", "local.properties", "keystore.properties", "infra/prod.tfvars", "terraform.tfstate", "GoogleService-Info.plist").forEach {
            assertEquals("$it debería ser secreto", MotivoExclusion.SECRETO, Exclusiones.motivo(it, null))
        }
    }

    @Test fun test_lo_parecido_a_un_secreto_pero_normal_no_se_excluye() {
        listOf("environment.py", "src/env.py", "README.md", "monkey.py", "keyboard.kt", "docs/secretos-de-cocina.md".replace("secretos", "recetas")).forEach {
            assertNull("$it no es secreto", Exclusiones.motivo(it, null))
        }
        // «.env.example» es la plantilla pública: se puede leer.
        assertNull(Exclusiones.motivo(".env.example", null))
        assertNull(Exclusiones.motivo(".env.sample", null))
    }

    @Test fun test_binarios_y_generados() {
        listOf("logo.png", "foto.JPG", "doc.pdf", "app.apk", "lib.so", "a/b/c.zip", "Clase.class", "mod.pyc", "fuente.ttf", "datos.sqlite", "package-lock.json", "yarn.lock", "poetry.lock", "uv.lock", "min.js.map")
            .forEach { assertEquals("$it", MotivoExclusion.BINARIO, Exclusiones.motivo(it, null)) }
        assertNull(Exclusiones.motivo("src/main.py", null))
        assertNull(Exclusiones.motivo("Makefile", null))
        assertNull(Exclusiones.motivo("sin_extension", null))
    }

    @Test fun test_carpetas_ignoradas() {
        listOf(".git/config", "node_modules/x/index.js", "a/node_modules/y.js", ".venv/lib/x.py", "venv/bin/a", "__pycache__/m.pyc", "build/out.txt", "app/build/x.txt",
            "target/debug/x", ".gradle/x", "dist/bundle.js", ".idea/a.xml", ".mypy_cache/x", ".pytest_cache/x", ".ruff_cache/x").forEach {
            assertEquals("$it", MotivoExclusion.CARPETA, Exclusiones.motivo(it, null))
        }
        assertNull(Exclusiones.motivo("src/building/plan.md", null)) // «building» no es «build»
    }

    @Test fun test_gitignore_del_proyecto() {
        val g = ReglasGitignore.desde("""
            # comentario
            *.log
            /secreto-local.txt
            tmp/
            docs/*.tmp
            !importante.log
            **/cache/**
            """.trimIndent())
        assertTrue(g.ignora("error.log"))
        assertTrue(g.ignora("sub/dir/error.log"))
        assertFalse(g.ignora("importante.log"))              // la excepción gana
        assertTrue(g.ignora("secreto-local.txt"))
        assertFalse(g.ignora("sub/secreto-local.txt"))       // anclado a la raíz
        assertTrue(g.ignora("tmp/a.txt"))
        assertTrue(g.ignora("x/tmp/a.txt"))
        assertFalse(g.ignora("tmp.txt"))                      // «tmp/» solo es carpeta
        assertTrue(g.ignora("docs/a.tmp"))
        assertFalse(g.ignora("docs/sub/a.tmp"))
        assertTrue(g.ignora("a/cache/b/c.txt"))
        assertFalse(g.ignora("src/main.py"))
        assertEquals(MotivoExclusion.GITIGNORE, Exclusiones.motivo("error.log", g))
    }

    @Test fun test_gitignore_vacio_raro_o_enorme_no_rompe() {
        assertFalse(ReglasGitignore.desde("").ignora("a.py"))
        assertFalse(ReglasGitignore.desde("\n\n   \n#solo comentarios").ignora("a.py"))
        val g = ReglasGitignore.desde("[abc\n(\\\n***\n" + (1..5000).joinToString("\n") { "patron$it/" })
        g.ignora("a/b/c.py")
        assertTrue(ReglasGitignore.desde("patron4999/").ignora("patron4999/x"))
    }

    @Test fun test_un_secreto_gana_aunque_git_no_lo_ignore() {
        assertEquals(MotivoExclusion.SECRETO, Exclusiones.motivo(".env", ReglasGitignore.desde("")))
    }

    @Test fun test_gitignore_con_negacion_de_clase_y_patrones_hostiles() {
        val g = ReglasGitignore.desde("[!a]bc.txt")
        assertTrue(g.ignora("xbc.txt"))
        assertFalse(g.ignora("abc.txt"))
        val inicio = System.currentTimeMillis()
        val hostil = ReglasGitignore.desde("**/**/**/**/**/**/**/**/**/**/zzz")
        hostil.ignora("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x/y/z/no.txt")
        assertTrue(System.currentTimeMillis() - inicio < 2_000)
    }
}
