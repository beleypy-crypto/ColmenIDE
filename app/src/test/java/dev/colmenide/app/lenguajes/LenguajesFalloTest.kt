package dev.colmenide.app.lenguajes

import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.terminal.quitarAnsi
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
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

/** Si una instalación falla, la salida de `pkg` queda a la vista (antes solo se decía «mira la salida»). */
@OptIn(ExperimentalCoroutinesApi::class)
class LenguajesFalloTest {
    private lateinit var principal: ExecutorCoroutineDispatcher
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var canal: CanalCambiable

    private val PKG_QUE_FALLA = """
        |#!/bin/bash
        |printf '\033[1;31mE: Unable to locate package pyrefly\033[0m\r\n'
        |echo 'E: Some index files failed to download'
        |exit 100
        |""".trimMargin()

    @Before fun preparar() = runBlocking {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        puente = PuenteDePrueba.arrancar(guiones = mapOf("pkg" to PKG_QUE_FALLA, "dpkg-query" to "#!/bin/bash\nexit 1\n"))
        canal = CanalCambiable(puente)
        canal.reconectar()
    }

    @After fun terminar() {
        canal.cerrarTodo()
        puente.detener()
        Dispatchers.resetMain()
        principal.close()
    }

    @Test fun test_conserva_la_salida_si_falla() = runBlocking<Unit> {
        val vm = LenguajesViewModel(canal)
        withTimeout(15.seconds) { while (!vm.ui.value.cargado) delay(50) }
        vm.instalar("pyrefly", complemento = true)
        withTimeout(20.seconds) { while (vm.ui.value.enCurso != null || vm.ui.value.aviso == null) delay(50) }
        val ui = vm.ui.value
        assertTrue(ui.aviso!!, ui.aviso!!.contains("No se pudo instalar Pyrefly (código 100)"))
        val salida = ui.salidaFallida!!
        assertTrue(salida, salida.contains("E: Unable to locate package pyrefly"))
        assertTrue(salida, salida.contains("Some index files failed"))
        assertTrue("sin códigos de color", !salida.contains('\u001B') && !salida.contains('\r'))
        // Cerrar el aviso la quita; empezar otra operación también.
        vm.descartarAviso()
        assertNull(vm.ui.value.salidaFallida)
    }

    @Test fun test_quitar_ansi() {
        assertEquals("hola mundo", quitarAnsi("\u001B[1;31mhola\u001B[0m \u001B]0;titulo\u0007mundo"))
    }
}
