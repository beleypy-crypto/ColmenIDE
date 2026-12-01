package dev.colmenide.app.terminal

import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.PuenteDePrueba
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import dev.colmenide.app.CanalConFallos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TerminalesViewModelTest {
    private lateinit var principal: ExecutorCoroutineDispatcher
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var canal: CanalCambiable

    @Before fun preparar() = runBlocking {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        puente = PuenteDePrueba.arrancar()
        File(puente.raiz, "p").mkdirs()
        File(puente.raiz, "q").mkdirs()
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
            withTimeout(15.seconds) { while (!condicion()) delay(50) }
        } catch (e: Exception) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    private suspend fun texto(vm: TerminalesViewModel, id: String) = withContext(Dispatchers.Main) { vm.motor(id)?.texto().orEmpty() }

    @Test fun test_nueva_terminal_recibe_salida() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        vm.nuevaTerminal()
        esperar("pestaña creada") { vm.pestanas.value.size == 1 }
        val id = vm.pestanas.value.single().id
        assertEquals("Terminal 1", vm.pestanas.value.single().titulo)
        assertEquals(id, vm.activa.value)
        vm.escribir(id, "echo hola-$((40+2))\r".toByteArray())
        esperar("salida en el motor") { texto(vm, id).contains("hola-42") }
    }

    @Test fun test_renombrar_una_pestana() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        vm.nuevaTerminal()
        esperar("pestaña creada") { vm.pestanas.value.size == 1 }
        val id = vm.pestanas.value.single().id
        vm.renombrar(id, "  Servidor web  ")
        assertEquals("Servidor web", vm.pestanas.value.single().titulo)
        vm.renombrar(id, "   ") // en blanco no cambia nada
        assertEquals("Servidor web", vm.pestanas.value.single().titulo)
    }

    @Test fun test_nueva_terminal_activa_el_venv() = runBlocking<Unit> {
        File(puente.raiz, "p/.venv/bin").mkdirs()
        File(puente.raiz, "p/.venv/bin/activate").writeText("export PRUEBA_VENV=activado\n")
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        vm.nuevaTerminal()
        esperar("pestaña creada") { vm.pestanas.value.size == 1 }
        val id = vm.pestanas.value.single().id
        vm.escribir(id, "echo valor=\$PRUEBA_VENV\r".toByteArray())
        esperar("venv activado") { texto(vm, id).contains("valor=activado") }
    }

    @Test fun test_salida_temprana_no_se_pierde() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        val id = vm.ejecutar("eco", "echo inmediato")!!
        esperar("salida temprana") { texto(vm, id).contains("inmediato") }
    }

    @Test fun test_ejecutar_muestra_el_codigo_de_salida() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        val id = vm.ejecutar("▶ prueba", "exit 3")!!
        esperar("terminó") { vm.pestanas.value.single { it.id == id }.let { !it.viva && it.codigoSalida == 3 } }
        assertEquals(TipoSesion.PROCESO, vm.pestanas.value.single().tipo)
    }

    @Test fun test_reconectar_rehace_la_terminal_con_el_historial() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        val id = vm.ejecutar("x", "echo antes; sleep 3; echo despues")!!
        esperar("primera salida") { texto(vm, id).contains("antes") }
        canal.reconectar()
        esperar("historial y salida posterior") { texto(vm, id).let { it.contains("antes") && it.contains("despues") } }
        esperar("terminó") { vm.pestanas.value.single().let { !it.viva && it.codigoSalida == 0 } }
    }

    @Test fun test_usar_proyecto_recupera_sesiones_vivas() = runBlocking<Unit> {
        val vm1 = TerminalesViewModel(canal)
        vm1.usarProyecto("q")
        vm1.nuevaTerminal()
        esperar("terminal de q") { vm1.pestanas.value.size == 1 }
        val idQ = vm1.pestanas.value.single().id
        vm1.usarProyecto("p")
        vm1.nuevaTerminal()
        esperar("terminal de p") { vm1.pestanas.value.let { it.size == 1 && it.single().id != idQ } }
        val idP = vm1.pestanas.value.single().id
        val vm2 = TerminalesViewModel(canal)
        vm2.usarProyecto("p")
        esperar("recuperada") { vm2.pestanas.value.map { it.id } == listOf(idP) }
    }

    @Test fun test_detener_manda_int_y_luego_kill() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        val id = vm.ejecutar("terco", "trap '' INT; sleep 60")!!
        delay(500)
        vm.detener(id)
        esperar("detenido") { !vm.pestanas.value.single().viva }
    }

    @Test fun test_cerrar_quita_la_pestana_y_la_sesion() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        vm.nuevaTerminal()
        esperar("pestaña creada") { vm.pestanas.value.size == 1 }
        val id = vm.pestanas.value.single().id
        vm.cerrar(id)
        esperar("cerrada") { vm.pestanas.value.isEmpty() }
        esperar("sesión cerrada en el puente") { SesionesRemotas(canal).listar().none { it.id == id } }
    }

    @Test fun test_la_misma_web_avisa_en_cada_ejecucion() = runBlocking<Unit> {
        val vm = TerminalesViewModel(canal)
        vm.usarProyecto("p")
        val urls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val recolector = launch { vm.urls.collect { urls += it } }
        delay(200)
        vm.ejecutar("uno", "echo 'en http://127.0.0.1:5173/'; sleep 1")
        esperar("primer aviso") { urls.size == 1 }
        vm.ejecutar("dos", "echo 'en http://127.0.0.1:5173/'; sleep 1")
        esperar("segundo aviso") { urls.size == 2 }
        recolector.cancel()
    }

    @Test fun test_si_adjuntar_falla_se_reintenta() = runBlocking<Unit> {
        val fallos = CanalConFallos(canal)
        val vm = TerminalesViewModel(fallos)
        vm.usarProyecto("p")
        val id = vm.ejecutar("x", "echo antes; sleep 4; echo despues")!!
        esperar("primera salida") { texto(vm, id).contains("antes") }
        fallos.fallar("sesiones.adjuntar", 1, "TIEMPO_AGOTADO")
        canal.reconectar()
        esperar("sigue recibiendo tras reintentar") { texto(vm, id).contains("despues") }
    }
}
