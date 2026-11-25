package dev.colmenide.app.git

import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.puente.CanalDeCliente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.ErrorPuente
import dev.colmenide.app.terminal.SesionesRemotas
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.time.Duration.Companion.seconds

class GitRemotoTest {
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var cliente: ClientePuenteOkHttp
    private lateinit var git: GitRemoto
    private lateinit var sesiones: SesionesRemotas
    private lateinit var remoto: File

    @Before fun arrancar() = runBlocking {
        puente = PuenteDePrueba.arrancar()
        File(puente.raiz, "p").mkdirs()
        cliente = ClientePuenteOkHttp(puente.puerto, puente.token)
        assertTrue(cliente.conectar())
        val canal = CanalDeCliente(cliente)
        git = GitRemoto(canal)
        sesiones = SesionesRemotas(canal)
        remoto = Files.createTempDirectory("remoto").toFile().resolve("remoto.git")
        check(ProcessBuilder("git", "init", "-q", "--bare", "-b", "main", remoto.path).start().waitFor() == 0)
    }

    @After fun detener() {
        cliente.cerrar()
        puente.detener()
        remoto.parentFile.deleteRecursively()
    }

    private suspend fun identidad() = git.configurarIdentidad("Prueba", "prueba@example.com")

    /** Espera a que termine una sesión (push, pull, clonar) y devuelve su código. */
    private suspend fun fin(id: String): Int = withTimeout(30.seconds) {
        while (true) {
            val s = sesiones.listar().single { it.id == id }
            if (!s.viva) return@withTimeout s.codigoSalida ?: -1
            delay(100)
        }
        @Suppress("UNREACHABLE_CODE") -1
    }

    @Test fun test_proyecto_sin_git() = runBlocking<Unit> {
        assertNull(git.estado("p"))
        git.iniciar("p")
        val e = git.estado("p")!!
        assertEquals("main", e.rama)
        assertNull(e.commit)
    }

    @Test fun test_repositorio_sin_commits() = runBlocking<Unit> {
        git.iniciar("p")
        File(puente.raiz, "p/a.py").writeText("print(1)\n")
        val e = git.estado("p")!!
        assertNull(e.commit)
        assertEquals(listOf("a.py"), e.cambios.map { it.ruta })
        assertTrue(e.cambios.single().sinSeguimiento)
        assertTrue(git.ramas("p").isEmpty() || git.ramas("p").all { it.nombre == "main" })
    }

    @Test fun test_preparar_commit_y_estado_limpio() = runBlocking<Unit> {
        identidad()
        git.iniciar("p")
        File(puente.raiz, "p/a.py").writeText("print(1)\n")
        git.preparar("p", listOf("a.py"))
        assertTrue(git.estado("p")!!.cambios.single().preparado)
        val hash = git.commit("p", "primer commit")
        assertTrue(hash, hash.matches(Regex("[0-9a-f]{40}")))
        val e = git.estado("p")!!
        assertEquals(emptyList<CambioGit>(), e.cambios)
        assertEquals(hash, e.commit)
        File(puente.raiz, "p/a.py").writeText("print(2)\n")
        assertTrue(git.diff("p", "a.py", preparado = false).contains("+print(2)"))
        git.preparar("p", listOf("a.py"))
        assertTrue(git.diff("p", "a.py", preparado = true).contains("-print(1)"))
        git.quitar("p", listOf("a.py"))
        assertFalse(git.estado("p")!!.cambios.single().preparado)
    }

    @Test fun test_sin_identidad_da_error_propio() = runBlocking<Unit> {
        git.iniciar("p")
        File(puente.raiz, "p/a.py").writeText("x\n")
        git.preparar("p", listOf("a.py"))
        try {
            git.commit("p", "sin identidad")
            fail("debía faltar la identidad")
        } catch (e: ErrorPuente) {
            assertEquals("SIN_IDENTIDAD", e.codigo)
        }
        identidad()
        assertTrue(git.commit("p", "ahora sí").isNotEmpty())
    }

    @Test fun test_estado_con_nombres_raros() = runBlocking<Unit> {
        git.iniciar("p")
        // Se crea a través del puente: la JVM de las pruebas no siempre escribe nombres con tildes.
        ArchivosRemotos(CanalDeCliente(cliente)).escribir("p/mi archivo ñ.txt", "hola\n")
        assertEquals(listOf("mi archivo ñ.txt"), git.estado("p")!!.cambios.map { it.ruta })
        git.preparar("p", listOf("mi archivo ñ.txt"))
        assertTrue(git.diff("p", "mi archivo ñ.txt", preparado = true).contains("+hola"))
    }

    @Test fun test_ramas_cambiar_y_crear() = runBlocking<Unit> {
        identidad()
        git.iniciar("p")
        File(puente.raiz, "p/a.py").writeText("x\n")
        git.preparar("p", listOf("a.py"))
        git.commit("p", "base")
        git.cambiarRama("p", "nueva", crear = true)
        assertEquals("nueva", git.estado("p")!!.rama)
        assertEquals(setOf("main", "nueva"), git.ramas("p").map { it.nombre }.toSet())
        assertEquals("nueva", git.ramas("p").single { it.actual }.nombre)
        git.cambiarRama("p", "main", crear = false)
        assertEquals("main", git.estado("p")!!.rama)
    }

    @Test fun test_clonar_push_y_pull() = runBlocking<Unit> {
        identidad()
        assertEquals(0, fin(git.clonar(remoto.path, "a", null)))
        File(puente.raiz, "a/hola.txt").writeText("hola\n")
        git.preparar("a", listOf("hola.txt"))
        git.commit("a", "hola")
        assertEquals(0, fin(git.push("a", null)))
        assertEquals(0, fin(git.clonar(remoto.path, "b", null)))
        assertEquals("hola\n", File(puente.raiz, "b/hola.txt").readText())
        File(puente.raiz, "a/hola.txt").writeText("hola 2\n")
        git.preparar("a", listOf("hola.txt"))
        git.commit("a", "dos")
        assertEquals(0, fin(git.push("a", null)))
        assertEquals(0, fin(git.pull("b", null)))
        assertEquals("hola 2\n", File(puente.raiz, "b/hola.txt").readText())
        assertEquals("origin/main", git.estado("b")!!.upstream)
    }

    @Test fun test_conflicto_se_marca_y_se_resuelve() = runBlocking<Unit> {
        identidad()
        assertEquals(0, fin(git.clonar(remoto.path, "a", null)))
        File(puente.raiz, "a/x.txt").writeText("base\n")
        git.preparar("a", listOf("x.txt"))
        git.commit("a", "base")
        assertEquals(0, fin(git.push("a", null)))
        assertEquals(0, fin(git.clonar(remoto.path, "b", null)))
        File(puente.raiz, "a/x.txt").writeText("de a\n")
        git.preparar("a", listOf("x.txt")); git.commit("a", "a"); assertEquals(0, fin(git.push("a", null)))
        File(puente.raiz, "b/x.txt").writeText("de b\n")
        git.preparar("b", listOf("x.txt")); git.commit("b", "b")
        assertTrue(fin(git.pull("b", null)) != 0)
        val estadoB = git.estado("b")!!
        val conflicto = estadoB.cambios.single { it.ruta == "x.txt" }
        assertTrue(conflicto.conflicto)
        assertTrue(estadoB.fusionEnCurso)
        assertEquals(remoto.path, estadoB.origen)
        assertTrue(File(puente.raiz, "b/x.txt").readText().contains("<<<<<<<"))
        File(puente.raiz, "b/x.txt").writeText("de a y de b\n")
        git.preparar("b", listOf("x.txt"))
        assertFalse(git.estado("b")!!.cambios.single { it.ruta == "x.txt" }.conflicto)
    }
}
