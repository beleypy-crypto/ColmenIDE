package dev.colmenide.app.espacio

import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.PuenteDePrueba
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
import org.junit.Assert.assertTrue
import androidx.lifecycle.viewmodel.initializer
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

/** El espacio pasa los .py abiertos a la ayuda para Python (con el Pyright/Ruff falsos). */
@OptIn(ExperimentalCoroutinesApi::class)
class EspacioAyudaTest {
    @get:Rule val temporal = TemporaryFolder()
    private lateinit var principal: ExecutorCoroutineDispatcher
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var canal: CanalCambiable

    private fun arrancar(conLsp: Boolean) = runBlocking {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        puente = PuenteDePrueba.arrancar(conLspFalso = conLsp)
        File(puente.raiz, "p").mkdirs()
        File(puente.raiz, "p/a.py").writeText("x = 1\nERROR\n")
        File(puente.raiz, "p/notas.txt").writeText("ERROR\n")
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
            withTimeout(10.seconds) { while (!condicion()) delay(50) }
        } catch (e: Exception) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    private fun EspacioViewModel.diags(ruta: String) = ayuda.value?.diagnosticos?.value?.get(ruta).orEmpty()

    @Test fun test_ayuda_sigue_los_documentos() = runBlocking<Unit> {
        arrancar(conLsp = true)
        val vm = EspacioViewModel(canal, Borradores(temporal.newFolder()))
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        vm.abrirArchivo("p/notas.txt")
        esperar("diagnósticos al abrir") { vm.diags("p/a.py").size == 2 }
        vm.editar("p/a.py", "ERROR\nERROR\nERROR\n")
        esperar("diagnósticos al editar") { vm.diags("p/a.py").size == 6 }
        vm.cerrarPestana("p/a.py")
        esperar("sin diagnósticos al cerrar") { vm.diags("p/a.py").isEmpty() }
        assertTrue(vm.ayuda.value!!.diagnosticos.value.keys.none { it.endsWith(".txt") })
        vm.cerrarProyecto()
        esperar("ayuda parada") { vm.ayuda.value == null }
    }

    @Test fun test_sin_ayuda_instalada_avisa_una_vez() = runBlocking<Unit> {
        arrancar(conLsp = false)
        val vm = EspacioViewModel(canal, Borradores(temporal.newFolder()))
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("aviso de instalar la ayuda") { vm.aviso.value.orEmpty().contains("Ayuda para Python") }
        vm.descartarAviso()
        vm.abrirArchivo("p/b.py".also { File(puente.raiz, it).writeText("y = 2\n") })
        delay(800)
        assertTrue(vm.aviso.value == null)
    }

    private fun servidoresVivos(): Int {
        val p = ProcessBuilder("pgrep", "-f", File(puente.home, "lsp_falso.py").path).start()
        return p.inputStream.bufferedReader().readLines().count { it.isNotBlank() }.also { p.waitFor() }
    }

    @Test fun test_al_destruirse_para_los_servidores() = runBlocking<Unit> {
        arrancar(conLsp = true)
        val almacen = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider.create(
            almacen,
            androidx.lifecycle.viewmodel.viewModelFactory { initializer { EspacioViewModel(canal, Borradores(temporal.newFolder())) } },
        )[EspacioViewModel::class]
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("diagnósticos") { vm.diags("p/a.py").size == 2 }
        assertTrue(servidoresVivos() == 2)
        kotlinx.coroutines.withContext(Dispatchers.Main) { almacen.clear() }
        esperar("servidores parados") { servidoresVivos() == 0 }
    }
}
