package dev.colmenide.app.lenguajes

import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.CanalConFallos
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
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class LenguajesViewModelTest {
    private lateinit var principal: ExecutorCoroutineDispatcher
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var canal: CanalCambiable

    @Before fun preparar() = runBlocking {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        puente = PuenteDePrueba.arrancar(conPkgFalso = 1.0)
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
            withTimeout(20.seconds) { while (!condicion()) delay(50) }
        } catch (e: Exception) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    @Test fun test_instalar_sigue_la_sesion_y_recarga() = runBlocking<Unit> {
        val vm = LenguajesViewModel(canal)
        esperar("catálogo") { vm.ui.value.cargado }
        vm.instalar("rust")
        esperar("en curso") { vm.ui.value.enCurso?.id == "rust" }
        esperar("terminado") { vm.ui.value.enCurso == null && vm.ui.value.lenguajes.single { it.id == "rust" }.instalado }
        assertTrue(vm.ui.value.aviso!!, vm.ui.value.aviso!!.contains("Rust instalado"))
        vm.quitar("rust")
        esperar("quitado") { vm.ui.value.enCurso == null && !vm.ui.value.lenguajes.single { it.id == "rust" }.instalado }
    }

    @Test fun test_operacion_en_curso_se_retoma() = runBlocking<Unit> {
        // Otra pantalla (o la app antes de cerrarse) empezó a instalar Java.
        Lenguajes(canal).instalar("java")
        val vm = LenguajesViewModel(canal)
        esperar("retomada") { vm.ui.value.enCurso?.id == "java" }
        esperar("terminada") { vm.ui.value.enCurso == null && vm.ui.value.lenguajes.single { it.id == "java" }.instalado }
    }

    @Test fun test_un_corte_durante_la_instalacion_no_la_deja_colgada() = runBlocking<Unit> {
        val fallos = CanalConFallos(canal)
        val vm = LenguajesViewModel(fallos)
        esperar("catálogo") { vm.ui.value.cargado }
        vm.instalar("rust")
        esperar("en curso") { vm.ui.value.enCurso != null }
        fallos.fallar("sesiones.listar", 3)
        esperar("terminó pese al corte") { vm.ui.value.enCurso == null && vm.ui.value.lenguajes.single { it.id == "rust" }.instalado }
    }

    @Test fun test_instalar_un_complemento_lo_sigue() = runBlocking<Unit> {
        val vm = LenguajesViewModel(canal)
        esperar("catálogo") { vm.ui.value.cargado }
        vm.instalar("ruff", complemento = true)
        esperar("en curso") { vm.ui.value.enCurso?.let { it.id == "ruff" && it.complemento } == true }
        esperar("instalado") {
            vm.ui.value.enCurso == null && vm.ui.value.lenguajes.first().complementos.single { it.id == "ruff" }.instalado
        }
        assertTrue(vm.ui.value.aviso!!, vm.ui.value.aviso!!.contains("Ruff instalado"))
    }
}
