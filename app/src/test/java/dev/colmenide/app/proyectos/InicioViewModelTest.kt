package dev.colmenide.app.proyectos

import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.espacio.Borrador
import dev.colmenide.app.espacio.Borradores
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class InicioViewModelTest {
    @get:Rule val temporal = TemporaryFolder()
    private lateinit var principal: ExecutorCoroutineDispatcher
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var canal: CanalCambiable

    @Before fun preparar() = runBlocking {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        puente = PuenteDePrueba.arrancar()
        File(puente.raiz, "p").mkdirs()
        File(puente.raiz, "p/a.py").writeText("a\n")
        canal = CanalCambiable(puente)
        canal.reconectar()
    }

    @After fun terminar() {
        canal.cerrarTodo()
        puente.detener()
        Dispatchers.resetMain()
        principal.close()
    }

    private suspend fun esperar(motivo: String, condicion: () -> Boolean) {
        try {
            withTimeout(8.seconds) { while (!condicion()) delay(50) }
        } catch (e: Exception) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    @Test fun test_crear_python_prepara_el_entorno_con_uv() = runBlocking<Unit> {
        val vm = InicioViewModel(canal, Borradores(temporal.newFolder()))
        var abierto: String? = null
        vm.crear("py1", Plantilla.PYTHON) { abierto = it }
        esperar("proyecto creado") { abierto == "py1" }
        val sesiones = dev.colmenide.app.terminal.SesionesRemotas(canal)
        esperar("uv sync lanzado en el proyecto") {
            runBlocking { sesiones.listar() }.any { it.cwd == "py1" && it.comando.orEmpty().endsWith("uv sync") }
        }
    }

    @Test fun test_crear_otros_no_lanza_uv() = runBlocking<Unit> {
        val vm = InicioViewModel(canal, Borradores(temporal.newFolder()))
        var abierto: String? = null
        vm.crear("js1", Plantilla.NODE) { abierto = it }
        esperar("proyecto creado") { abierto == "js1" }
        delay(300)
        assertTrue(dev.colmenide.app.terminal.SesionesRemotas(canal).listar().none { it.cwd == "js1" })
    }

    @Test fun test_renombrar_cierra_antes_y_mueve_los_borradores() = runBlocking<Unit> {
        val borradores = Borradores(temporal.newFolder("b"))
        borradores.guardar(Borrador("p/a.py", 1L, "sin guardar"))
        val vm = InicioViewModel(canal, borradores)
        val orden = mutableListOf<String>()
        vm.renombrar("p", "q", antes = { orden += "cerrar $it"; delay(300); orden += "cerrado" })
        esperar("renombrado") { vm.ui.value.proyectos.map { it.nombre } == listOf("q") }
        assertEquals(listOf("cerrar p", "cerrado"), orden)
        assertNull(borradores.leer("p/a.py"))
        assertEquals("sin guardar", borradores.leer("q/a.py")?.texto)
    }

    @Test fun test_borrar_quita_los_borradores() = runBlocking<Unit> {
        val borradores = Borradores(temporal.newFolder("b"))
        borradores.guardar(Borrador("p/a.py", 1L, "sin guardar"))
        val vm = InicioViewModel(canal, borradores)
        vm.borrar("p", antes = {})
        esperar("borrado") { vm.ui.value.cargado && vm.ui.value.proyectos.isEmpty() && !File(puente.raiz, "p").exists() }
        assertNull(borradores.leer("p/a.py"))
    }

    @Test fun test_renombrar_y_borrar_arrastran_las_conversaciones_del_agente() = runBlocking<Unit> {
        val chats = dev.colmenide.app.agente.SesionesChat(temporal.newFolder("chats"))
        val s = chats.nueva("p", 1000).copy(mensajes = listOf(dev.colmenide.app.agente.MensajeChat("user", "hola")))
        chats.guardar("p", s)
        val vm = InicioViewModel(canal, Borradores(temporal.newFolder("b")), chats)
        vm.renombrar("p", "q", antes = {})
        esperar("renombrado") { vm.ui.value.proyectos.map { it.nombre } == listOf("q") }
        assertEquals(listOf(s.id), chats.listar("q").map { it.id })
        assertTrue(chats.listar("p").isEmpty())
        vm.borrar("q", antes = {})
        esperar("borrado") { vm.ui.value.cargado && vm.ui.value.proyectos.isEmpty() }
        assertTrue(chats.listar("q").isEmpty())
    }

    private fun repoConCommit(): File {
        val dir = temporal.newFolder("origen")
        fun git(vararg a: String) = check(ProcessBuilder(listOf("git", "-C", dir.path) + a).redirectErrorStream(true).start().waitFor() == 0)
        git("init", "-q", "-b", "main")
        File(dir, "hola.txt").writeText("hola\n")
        git("add", "hola.txt")
        git("-c", "user.name=x", "-c", "user.email=x@x", "commit", "-q", "-m", "base")
        return dir
    }

    @Test fun test_clonar_crea_el_proyecto() = runBlocking<Unit> {
        val vm = InicioViewModel(canal, Borradores(temporal.newFolder("b")))
        var abierto: String? = null
        vm.clonar(repoConCommit().path, "clon", null) { abierto = it }
        esperar("clonado") { abierto == "clon" }
        assertTrue(vm.ui.value.proyectos.any { it.nombre == "clon" })
        assertEquals("hola\n", File(puente.raiz, "clon/hola.txt").readText())
        assertNull(vm.ui.value.clonando)
    }

    @Test fun test_clonar_url_mala_da_error_con_pista() = runBlocking<Unit> {
        val vm = InicioViewModel(canal, Borradores(temporal.newFolder("b")))
        vm.clonar("https://127.0.0.1:9/x.git", "malo", null) { }
        esperar("error") { vm.ui.value.error != null }
        assertTrue(vm.ui.value.error!!, vm.ui.value.error!!.contains("servidor"))
        assertNull(vm.ui.value.clonando)
    }

    @Test fun test_progreso_legible() {
        assertEquals("Receiving objects: 100% (3/3), done.", progresoLegible("Cloning into 'x'...\r\nReceiving objects:  50% (1/3)\rReceiving objects: 100% (3/3), done.\r\n"))
        assertEquals("hola", progresoLegible("\u001b[32mhola\u001b[0m\n\n"))
        assertEquals("", progresoLegible(""))
    }

    @Test fun test_clonar_se_puede_cancelar() = runBlocking<Unit> {
        canal.cerrarTodo()
        puente.detener()
        // Un git que se queda «clonando» sin terminar (red colgada).
        puente = PuenteDePrueba.arrancar(guiones = mapOf("git" to "#!/bin/bash\nfor a in \"$@\"; do [ \"${'$'}a\" = clone ] && { echo 'Cloning into...'; mkdir -p \"${'$'}{@: -1}\"; sleep 60; exit 0; }; done\nexec /usr/bin/git \"$@\"\n"))
        canal = CanalCambiable(puente)
        canal.reconectar()
        val vm = InicioViewModel(canal, Borradores(temporal.newFolder("b")))
        vm.clonar("https://example.com/x.git", "colgado", null) { }
        esperar("clonando") { vm.ui.value.clonando != null }
        delay(800)
        vm.cancelarClon()
        esperar("cancelado") { vm.ui.value.clonando == null && vm.ui.value.error != null }
        assertTrue(vm.ui.value.error!!, vm.ui.value.error!!.contains("cancel"))
        esperar("carpeta a medias borrada") { !File(puente.raiz, "colgado").exists() }
    }
}
