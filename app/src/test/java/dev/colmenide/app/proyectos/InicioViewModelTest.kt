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
}
