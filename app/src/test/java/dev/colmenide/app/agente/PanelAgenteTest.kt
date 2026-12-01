package dev.colmenide.app.agente

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import dev.colmenide.app.AlmacenMemoria
import dev.colmenide.app.git.Cifrador
import dev.colmenide.app.ui.Tema
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class PanelAgenteTest {
    @get:Rule val regla = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    private object CifradorFalso : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.reversedArray()
        override fun descifrar(datos: ByteArray) = datos.reversedArray()
    }

    private class ClienteFalso : ClienteIA {
        val enviados = mutableListOf<List<MensajeIA>>()
        override suspend fun modelos() = listOf(
            ModeloIA("m-chat", "Modelo Chat", 8_000, razonamiento = false, herramientas = null),
            ModeloIA("m-razona", "Modelo Razona", 100_000, razonamiento = true, herramientas = true),
        )
        override fun conversar(modelo: ModeloIA, mensajes: List<MensajeIA>, esfuerzo: Esfuerzo?): Flow<EventoIA> = flow {
            enviados += mensajes
            emit(EventoIA.Texto("Esto es **la respuesta** con `codigo`."))
            emit(EventoIA.Fin("stop", null, null))
        }
    }

    private val almacen = AlmacenMemoria()
    private val cliente = ClienteFalso()
    private lateinit var claves: AlmacenClavesIA

    @Before fun preparar() {
        claves = AlmacenClavesIA(almacen, CifradorFalso)
    }

    private var indiceFalla: Exception? = null

    private fun vm(conClave: Boolean = true, modelo: String? = null): AgenteViewModel {
        if (conClave) claves.guardar("openrouter", "sk-prueba-123")
        val ajustes = AjustesIA(almacen)
        if (modelo != null) ajustes.cambiarModelo("openrouter", modelo)
        return AgenteViewModel(
            EntornoAgente(
                proyecto = "demo",
                ajustes = ajustes,
                claves = claves,
                sesiones = SesionesChat(tmp.newFolder()),
                fabrica = { _, _ -> cliente },
                indice = { indiceFalla?.let { throw it }; listOf("main.py", "src/app.py", ".env") },
                leerArchivo = { if (it == "main.py") "print('hola')" else "x = 1" },
                gitignore = { null },
            ),
        )
    }

    private fun mostrar(vm: AgenteViewModel) = regla.setContent {
        Tema {
            PanelAgente(
                vm,
                TokenizadorTextMate(RuntimeEnvironment.getApplication()),
                TemasCodigo.de(RuntimeEnvironment.getApplication(), "dark-plus"),
                alCerrar = {},
            )
        }
    }

    private fun esperar(condicion: () -> Boolean) {
        repeat(150) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            regla.waitForIdle()
            if (condicion()) return
            Thread.sleep(20)
        }
        throw AssertionError("No pasó a tiempo")
    }

    private fun hay(texto: String, subcadena: Boolean = false) =
        regla.onAllNodesWithText(texto, substring = subcadena).fetchSemanticsNodes().isNotEmpty()

    @Test fun test_sin_clave_invita_a_configurar_y_el_dialogo_abre() {
        val v = vm(conClave = false)
        mostrar(v)
        regla.onNodeWithText("Conecta un proveedor de IA").assertExists()
        regla.onNodeWithText("Configurar").performClick()
        esperar { hay("Configurar ColmenAgent") }
        regla.onNodeWithText("OpenRouter").assertExists()
        regla.onNodeWithText("NVIDIA NIM").assertExists()
        regla.onNodeWithText("OpenAI").assertExists()
        regla.onNodeWithText("Otro (URL)").assertExists()
    }

    @Test fun test_con_clave_se_elige_modelo_de_la_lista_de_la_api() {
        val v = vm()
        mostrar(v)
        esperar { hay("Elegir modelo", subcadena = false) || v.ui.value.modelos.isNotEmpty() }
        regla.onNodeWithContentDescription("Elegir modelo").performClick()
        esperar { hay("Modelo Razona") }
        regla.onNodeWithText("Modelo Razona").performClick()
        esperar { v.ui.value.modeloId == "m-razona" }
    }

    @Test fun test_el_esfuerzo_solo_aparece_en_modelos_que_lo_admiten() {
        val v = vm(modelo = "m-chat")
        mostrar(v)
        esperar { v.ui.value.modelos.isNotEmpty() }
        regla.onAllNodesWithText("Medio").assertCountEquals(0)
        v.elegirModelo("m-razona")
        esperar { hay("Medio") }
        regla.onNodeWithText("Bajo").assertExists()
        regla.onNodeWithText("Alto").assertExists()
        regla.onNodeWithText("Medio").performClick()
        esperar { v.ui.value.esfuerzo == Esfuerzo.MEDIO }
    }

    @Test fun test_la_arroba_sugiere_archivos_y_elegir_uno_lo_escribe() {
        val v = vm(modelo = "m-chat")
        mostrar(v)
        esperar { v.indice.value.isNotEmpty() }
        regla.onNodeWithText("Pregunta algo… usa @ para adjuntar archivos").performTextInput("mira @ma")
        esperar { hay("main.py") }
        regla.onNodeWithText("main.py").performClick()
        esperar { hay("mira @main.py ", subcadena = true) }
        // El secreto no se sugiere.
        regla.onAllNodesWithText(".env").assertCountEquals(0)
    }

    @Test fun test_preguntar_muestra_la_pregunta_y_la_respuesta_con_los_archivos_leidos() {
        val v = vm(modelo = "m-chat")
        mostrar(v)
        esperar { v.indice.value.isNotEmpty() }
        regla.onNodeWithText("Pregunta algo… usa @ para adjuntar archivos").performTextInput("¿Qué hace @main.py?")
        regla.onNodeWithContentDescription("Enviar").performClick()
        esperar { hay("Leyó 1 archivo") && hay("la respuesta", subcadena = true) }
        assertTrue(cliente.enviados.last().last().texto.contains("print('hola')"))
        // Está en el título de la conversación y en la burbuja de la pregunta.
        assertTrue(regla.onAllNodesWithText("¿Qué hace @main.py?", substring = true).fetchSemanticsNodes().size >= 2)
    }

    @Test fun test_un_secreto_mencionado_pide_confirmar_y_no_se_envia_hasta_aceptar() {
        val v = vm(modelo = "m-chat")
        mostrar(v)
        esperar { v.indice.value.isNotEmpty() }
        regla.onNodeWithText("Pregunta algo… usa @ para adjuntar archivos").performTextInput("mira @.env y @main.py")
        regla.onNodeWithContentDescription("Enviar").performClick()
        esperar { hay("¿Enviar estos archivos?") }
        regla.onAllNodesWithText(".env: puede tener claves o secretos", substring = true).filter(hasAnyAncestor(isDialog())).assertCountEquals(1)
        assertTrue(cliente.enviados.isEmpty())
        regla.onNodeWithText("Enviar").performClick()
        esperar { cliente.enviados.size == 1 }
        assertEquals(false, cliente.enviados.single().last().texto.contains("CLAVE"))
    }

    @Test fun test_sin_conexion_con_error_de_modelos_se_puede_reintentar() {
        val malo = object : ClienteIA {
            override suspend fun modelos(): List<ModeloIA> = throw ErrorIA(TipoError.RED, "No se pudo conectar con OpenRouter.")
            override fun conversar(modelo: ModeloIA, mensajes: List<MensajeIA>, esfuerzo: Esfuerzo?): Flow<EventoIA> = flow { }
        }
        claves.guardar("openrouter", "sk-x-12345678")
        val v = AgenteViewModel(
            EntornoAgente("demo", AjustesIA(almacen), claves, SesionesChat(tmp.newFolder()), { _, _ -> malo }, { emptyList() }, { null }, { null }),
        )
        mostrar(v)
        esperar { hay("No se pudo conectar con OpenRouter.") }
        regla.onNodeWithText("Reintentar").assertExists()
    }

    @Test fun test_la_arroba_con_el_puente_caido_lo_dice_y_se_puede_reintentar() {
        indiceFalla = dev.colmenide.app.puente.ErrorPuente("DESCONECTADO", "Se perdió la conexión con el puente.")
        val v = vm(modelo = "m-chat")
        mostrar(v)
        esperar { v.ui.value.indiceEstado == EstadoIndice.ERROR }
        regla.onNodeWithText("Pregunta algo… usa @ para adjuntar archivos").performTextInput("mira @ma")
        esperar { hay("No pude leer los archivos del proyecto", subcadena = true) }
        indiceFalla = null
        regla.onNodeWithText("Reintentar").performClick()
        esperar { hay("main.py") }
    }

    @Test fun test_la_arroba_sin_coincidencias_lo_dice() {
        val v = vm(modelo = "m-chat")
        mostrar(v)
        esperar { v.indice.value.isNotEmpty() }
        regla.onNodeWithText("Pregunta algo… usa @ para adjuntar archivos").performTextInput("@zzzzqq")
        esperar { hay("Ningún archivo coincide", subcadena = true) }
    }

    @Test fun test_proyecto_completo_pide_permiso_una_vez_y_manda_el_mapa() {
        val v = vm(modelo = "m-razona")
        mostrar(v)
        esperar { v.indice.value.isNotEmpty() }
        regla.onNodeWithText("Proyecto completo").performClick()
        esperar { hay("¿Dejar que mire el proyecto?") }
        regla.onNodeWithText("Activar").performClick()
        esperar { v.ui.value.proyectoCompleto }
        // Quitarlo y volver a ponerlo ya no pregunta.
        regla.onNodeWithText("Proyecto completo").performClick()
        esperar { !v.ui.value.proyectoCompleto }
        regla.onNodeWithText("Proyecto completo").performClick()
        esperar { v.ui.value.proyectoCompleto }
        regla.onAllNodesWithText("¿Dejar que mire el proyecto?").assertCountEquals(0)
        regla.onNodeWithText("Pregunta algo… usa @ para adjuntar archivos").performTextInput("¿De qué va?")
        regla.onNodeWithContentDescription("Enviar").performClick()
        esperar { cliente.enviados.size == 1 && hay("la respuesta", subcadena = true) }
        val sistema = cliente.enviados.single().first().texto
        assertTrue(sistema.contains("<mapa>") && sistema.contains("main.py"))
    }

    @Test fun test_los_pasos_guardados_se_ven_plegados_y_se_abren() {
        val sesiones = SesionesChat(tmp.newFolder())
        val s = sesiones.nueva("demo").let {
            it.copy(mensajes = listOf(MensajeChat("user", "hola"), MensajeChat("assistant", "Listo.", pasos = listOf("Leyó main.py", "Buscó «def»: 2 resultados"))))
        }
        sesiones.guardar("demo", s)
        claves.guardar("openrouter", "sk-prueba-123")
        val v = AgenteViewModel(
            EntornoAgente("demo", AjustesIA(almacen), claves, sesiones, { _, _ -> cliente }, { emptyList() }, { null }, { null }),
        )
        mostrar(v)
        esperar { hay("2 pasos mirando el proyecto") }
        regla.onAllNodesWithText("· Leyó main.py").assertCountEquals(0)
        regla.onNodeWithText("2 pasos mirando el proyecto").performClick()
        esperar { hay("· Leyó main.py") }
    }
}
