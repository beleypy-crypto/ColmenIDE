package dev.colmenide.app.git

import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.terminal.SesionesRemotas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class GitViewModelTest {
    private lateinit var principal: ExecutorCoroutineDispatcher
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var canal: CanalCambiable

    @Before fun preparar() = runBlocking {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        puente = PuenteDePrueba.arrancar()
        File(puente.raiz, "p").mkdirs()
        File(puente.raiz, "p/a.py").writeText("print(1)\n")
        canal = CanalCambiable(puente)
        canal.reconectar()
    }

    @After fun terminar() {
        canal.cerrarTodo()
        puente.detener()
        Dispatchers.resetMain()
        principal.close()
    }

    private suspend fun esperar(motivo: String, condicion: suspend () -> Boolean) {
        try {
            withTimeout(20.seconds) { while (!condicion()) delay(50) }
        } catch (e: Exception) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    private fun vm(credenciales: Credenciales? = null) = GitViewModel(canal) { credenciales }

    @Test fun test_proyecto_sin_git_e_iniciar() = runBlocking<Unit> {
        val vm = vm()
        vm.usarProyecto("p")
        esperar("cargado") { vm.ui.value.cargado }
        assertNull(vm.ui.value.estado)
        vm.iniciar()
        esperar("iniciado") { vm.ui.value.estado?.rama == "main" }
    }

    @Test fun test_commit_pide_identidad_y_lo_repite() = runBlocking<Unit> {
        val vm = vm()
        vm.usarProyecto("p")
        esperar("cargado") { vm.ui.value.cargado }
        vm.iniciar()
        esperar("iniciado") { vm.ui.value.estado != null }
        vm.prepararTodo()
        esperar("preparado") { vm.ui.value.estado?.cambios?.singleOrNull()?.preparado == true }
        vm.commit("primero")
        esperar("pide identidad") { vm.ui.value.pideIdentidad }
        vm.identidad("Yo", "yo@example.com")
        esperar("commit hecho") { vm.ui.value.estado?.let { it.commit != null && it.cambios.isEmpty() } == true }
        assertFalse(vm.ui.value.pideIdentidad)
    }

    @Test fun test_sin_credenciales_falla_con_pista() = runBlocking<Unit> {
        val vm = vm()
        vm.usarProyecto("p")
        esperar("cargado") { vm.ui.value.cargado }
        vm.iniciar()
        esperar("iniciado") { vm.ui.value.estado != null }
        check(ProcessBuilder("git", "-C", File(puente.raiz, "p").path, "remote", "add", "origin", "https://127.0.0.1:9/x.git").start().waitFor() == 0)
        val id = vm.push()
        assertNotNull(id)
        // No se queda colgado esperando una contraseña: termina con error y deja un aviso.
        esperar("aviso tras el push") { vm.ui.value.aviso != null }
        assertEquals(
            "Git pidió usuario y contraseña. Pon tu usuario y un token personal en «Cuenta de Git».",
            pistaDeFallo("fatal: could not read Username for 'https://github.com': terminal prompts disabled"),
        )
        assertEquals("Primero haz pull para traer los cambios del servidor.", pistaDeFallo(" ! [rejected]        main -> main (non-fast-forward)"))
        assertTrue(pistaDeFallo("CONFLICT (content): Merge conflict in x.txt")!!.contains("conflictos"))
        assertNull(pistaDeFallo("Everything up-to-date"))
    }

    @Test fun test_la_salida_no_muestra_el_token() = runBlocking<Unit> {
        val vm = vm(Credenciales("yo", "tok-secreto-123"))
        vm.usarProyecto("p")
        esperar("cargado") { vm.ui.value.cargado }
        vm.iniciar()
        esperar("iniciado") { vm.ui.value.estado != null }
        check(ProcessBuilder("git", "-C", File(puente.raiz, "p").path, "remote", "add", "origin", "https://127.0.0.1:9/x.git").start().waitFor() == 0)
        val id = vm.push()!!
        val sesiones = SesionesRemotas(canal)
        esperar("push terminado") { sesiones.listar().single { it.id == id }.viva.not() }
        assertFalse(sesiones.adjuntar(id).historial.toString(Charsets.UTF_8).contains("tok-secreto-123"))
        assertFalse(vm.ui.value.toString().contains("tok-secreto-123"))
    }

    @Test fun test_preparar_todo_quitar_y_ramas() = runBlocking<Unit> {
        val vm = vm()
        vm.usarProyecto("p")
        esperar("cargado") { vm.ui.value.cargado }
        vm.iniciar()
        esperar("iniciado") { vm.ui.value.estado != null }
        vm.identidad("Yo", "yo@example.com")
        vm.prepararTodo()
        esperar("preparado") { vm.ui.value.estado?.cambios?.singleOrNull()?.preparado == true }
        vm.quitar(listOf("a.py"))
        esperar("quitado") { vm.ui.value.estado?.cambios?.singleOrNull()?.preparado == false }
        vm.prepararTodo()
        esperar("preparado otra vez") { vm.ui.value.estado?.cambios?.singleOrNull()?.preparado == true }
        vm.commit("base")
        esperar("commit") { vm.ui.value.estado?.cambios?.isEmpty() == true }
        vm.crearRama("nueva")
        esperar("rama nueva") { vm.ui.value.estado?.rama == "nueva" && vm.ui.value.ramas.size == 2 }
        vm.cambiarRama("main")
        esperar("vuelta a main") { vm.ui.value.estado?.rama == "main" }
        assertTrue(vm.diff("a.py", preparado = false).isEmpty())
    }

    @Test fun test_pistas_sin_falsos_positivos() {
        // «403» como contador de objetos no es un error de permisos.
        assertNull(pistaDeFallo("Receiving objects: 100% (403/403), done.\nAlready up to date."))
        assertEquals(
            "Git pidió usuario y contraseña. Pon tu usuario y un token personal en «Cuenta de Git».",
            pistaDeFallo("remote: Permission denied\nfatal: unable to access 'https://github.com/a/b.git/': The requested URL returned error: 403"),
        )
        assertTrue(pistaDeFallo("Auto-merging a.txt\nCONFLICT (content): Merge conflict in a.txt\nAutomatic merge failed")!!.contains("conflictos"))
        assertTrue(pistaDeFallo("error: You have not concluded your merge (MERGE_HEAD exists).")!!.contains("fusión sin terminar"))
        assertTrue(pistaDeFallo("*** Please tell me who you are.")!!.contains("nombre y correo"))
        assertTrue(pistaDeFallo("fatal: You are not currently on a branch.")!!.contains("rama"))
    }
}
