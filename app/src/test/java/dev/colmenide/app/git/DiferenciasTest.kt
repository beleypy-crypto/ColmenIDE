package dev.colmenide.app.git

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiferenciasTest {
    @Test fun test_lineas_del_diff() {
        val texto = """
            diff --git a/a.py b/a.py
            index 1234567..89abcde 100644
            --- a/a.py
            +++ b/a.py
            @@ -1,2 +1,2 @@
             igual
            -viejo
            +nuevo
        """.trimIndent()
        val lineas = lineasDiff(texto)
        assertEquals(TipoLinea.CABECERA, lineas[0].tipo)
        assertEquals(TipoLinea.CABECERA, lineas[2].tipo)
        assertEquals(TipoLinea.CABECERA, lineas[3].tipo)
        assertEquals(TipoLinea.CABECERA, lineas[4].tipo)
        assertEquals(LineaDiff(TipoLinea.CONTEXTO, " igual"), lineas[5])
        assertEquals(LineaDiff(TipoLinea.QUITADA, "-viejo"), lineas[6])
        assertEquals(LineaDiff(TipoLinea.AGREGADA, "+nuevo"), lineas[7])
        assertEquals(emptyList<LineaDiff>(), lineasDiff(""))
    }

    @Test fun test_validar_rama() {
        listOf("main", "feature/login", "arreglo-1", "v2.0").forEach { assertNull(it, validarRama(it)) }
        listOf("", "mi rama", "a..b", "-x", "x/", "/x", "x.lock", "a~1", "a^b", "a:b", "a?b", "a*b", "a[b", "a\\b", "x.", "@").forEach {
            assertNotNull("debía rechazar «$it»", validarRama(it))
        }
    }

    @Test fun test_validar_url() {
        assertNull(validarUrlGit("https://github.com/yo/proyecto.git"))
        assertNull(validarUrlGit("http://192.168.1.5/repo.git"))
        assertNotNull(validarUrlGit(""))
        assertNotNull(validarUrlGit("no es una url"))
        assertNotNull(validarUrlGit("ftp://x/y"))
        val ssh = validarUrlGit("git@github.com:yo/proyecto.git")
        assertNotNull(ssh)
        assertTrue(ssh!!, ssh.contains("HTTPS"))
    }

    @Test fun test_nombre_desde_url() {
        assertEquals("mi-repo", nombreDesdeUrl("https://github.com/a/mi-repo.git"))
        assertEquals("mi-repo", nombreDesdeUrl("https://github.com/a/mi-repo"))
        assertEquals("mi-repo", nombreDesdeUrl("https://github.com/a/mi-repo/"))
        assertEquals("b", nombreDesdeUrl("git@github.com:a/b.git"))
        assertEquals("repo", nombreDesdeUrl("/tmp/x/repo.git"))
        assertEquals("proyecto", nombreDesdeUrl("https://"))
    }

    @Test fun test_descripcion_y_estado_de_cambios() {
        val nuevo = CambioGit("a.py", null, '.', '.', conflicto = false, sinSeguimiento = true)
        assertEquals("sin seguimiento", nuevo.descripcion())
        assertTrue(nuevo.pendiente)
        val preparado = CambioGit("b.py", null, 'A', '.', conflicto = false, sinSeguimiento = false)
        assertEquals("nuevo", preparado.descripcion())
        assertTrue(preparado.preparado)
        assertTrue(!preparado.pendiente)
        val ambos = CambioGit("c.py", null, 'M', 'M', conflicto = false, sinSeguimiento = false)
        assertTrue(ambos.preparado && ambos.pendiente)
        assertEquals("modificado", ambos.descripcion())
        assertEquals("borrado", CambioGit("d.py", null, '.', 'D', false, false).descripcion())
        assertEquals("renombrado", CambioGit("e.py", "viejo.py", 'R', '.', false, false).descripcion())
        assertEquals("en conflicto", CambioGit("f.py", null, 'U', 'U', true, false).descripcion())
    }

    @Test fun test_el_token_solo_va_a_su_servidor() {
        val c = Credenciales("yo", "ghp_x", host = "github.com")
        assertEquals(c, credencialesPara("https://github.com/yo/repo.git", c))
        assertEquals(c, credencialesPara("https://GitHub.com/yo/repo", c))
        assertNull(credencialesPara("https://gitlab.com/yo/repo.git", c))
        assertNull(credencialesPara("https://github.com.malo.net/x.git", c))
        assertNull(credencialesPara("http://github.com/yo/repo.git", c))
        assertNull(credencialesPara("git@github.com:yo/repo.git", c))
        assertNull(credencialesPara(null, c))
        assertNull(credencialesPara("https://github.com/x.git", null))
        assertEquals("github.com", hostDeUrl("https://ana@github.com:443/a/b.git"))
    }

    @Test fun test_url_con_usuario_o_token_se_rechaza() {
        val r = validarUrlGit("https://yo:ghp_secreto@github.com/yo/repo.git")
        assertNotNull(r)
        assertTrue(r!!, r.contains("Cuenta de Git"))
        assertNotNull(validarUrlGit("https://yo@github.com/yo/repo.git"))
    }
}
