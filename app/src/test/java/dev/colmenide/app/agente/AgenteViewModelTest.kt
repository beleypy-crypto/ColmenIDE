package dev.colmenide.app.agente

import dev.colmenide.app.AlmacenMemoria
import dev.colmenide.app.git.Cifrador
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AgenteViewModelTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var principal: ExecutorCoroutineDispatcher

    private object CifradorFalso : Cifrador {
        override fun cifrar(datos: ByteArray) = datos.reversedArray()
        override fun descifrar(datos: ByteArray) = datos.reversedArray()
    }

    /** Un proveedor falso: responde lo que se le dé y apunta lo que recibe. */
    private class ClienteFalso : ClienteIA {
        var listaModelos = listOf(
            ModeloIA("m-chat", "Chat", 8_000, razonamiento = false, herramientas = null),
            ModeloIA("m-razona", "Razona", 100_000, razonamiento = true, herramientas = true),
        )
        var errorModelos: ErrorIA? = null
        var respuesta: List<String> = listOf("Hola", ", ", "mundo")
        var errorAlFinal: ErrorIA? = null
        var esperar: CompletableDeferred<Unit>? = null      // si se pone, la respuesta se queda a medias hasta que se complete
        val llamadas = mutableListOf<Triple<ModeloIA, List<MensajeIA>, Esfuerzo?>>()
        @Volatile var cancelado = false

        override suspend fun modelos(): List<ModeloIA> {
            errorModelos?.let { throw it }
            return listaModelos
        }

        /** Si se pone, cada llamada con herramientas responde lo que dé para su número de ronda (desde 0). */
        var guion: ((Int, Boolean) -> List<EventoIA>)? = null
        val conHerramientas = mutableListOf<Pair<List<MensajeIA>, List<Herramienta>>>()
        val ultimas = mutableListOf<Boolean>()
        val esfuerzos = mutableListOf<Esfuerzo?>()

        override fun conversarConHerramientas(
            modelo: ModeloIA, mensajes: List<MensajeIA>, esfuerzo: Esfuerzo?, herramientas: List<Herramienta>, sinMasLlamadas: Boolean,
        ): Flow<EventoIA> {
            val g = guion ?: return conversar(modelo, mensajes, esfuerzo)
            return flow {
                val ronda = conHerramientas.size
                conHerramientas += mensajes to herramientas
                ultimas += sinMasLlamadas
                esfuerzos += esfuerzo
                g(ronda, sinMasLlamadas).forEach { emit(it) }
            }
        }

        override fun conversar(modelo: ModeloIA, mensajes: List<MensajeIA>, esfuerzo: Esfuerzo?): Flow<EventoIA> = flow {
            llamadas += Triple(modelo, mensajes, esfuerzo)
            try {
                respuesta.forEachIndexed { i, t ->
                    emit(EventoIA.Texto(t))
                    if (i == 0) esperar?.await()
                }
                errorAlFinal?.let { throw it }
                emit(EventoIA.Fin("stop", 10, 5))
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelado = true
                throw e
            }
        }
    }

    private val cliente = ClienteFalso()
    private val almacen = AlmacenMemoria()
    private lateinit var ajustes: AjustesIA
    private lateinit var claves: AlmacenClavesIA
    private lateinit var sesiones: SesionesChat
    private val archivos = mutableMapOf<String, String>()
    private val leidos = mutableListOf<String>()
    private var seleccion: Seleccionado? = null
    private var abiertos = listOf<String>()
    private var gitignore: ReglasGitignore? = null
    private var bloqueoLectura: CompletableDeferred<Unit>? = null
    private var bloqueoIndice: CompletableDeferred<Unit>? = null
    private var indiceFalla: Exception? = null

    @Before fun preparar() {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        ajustes = AjustesIA(almacen)
        claves = AlmacenClavesIA(almacen, CifradorFalso)
        sesiones = SesionesChat(tmp.newFolder())
        claves.guardar("openrouter", "sk-secreta")
        archivos["main.py"] = "print('hola')\n"
        archivos["src/app.py"] = "def app(): pass\n"
        archivos[".env"] = "CLAVE=123"
    }

    @After fun terminar() {
        bloqueoIndice?.complete(Unit)
        bloqueoLectura?.complete(Unit)
        // Hasta que no termine cada corrutina (también las que vuelven de Dispatchers.Default) no se suelta el «Main» de la prueba.
        runBlocking { creados.forEach { it.detenerTodoYEsperar() } }
        Dispatchers.resetMain()
        principal.close()
    }

    private val creados = mutableListOf<AgenteViewModel>()

    private fun crear(proyecto: String = "demo") = crearSuelto(proyecto).also { creados += it }

    private fun crearSuelto(proyecto: String) = AgenteViewModel(
        EntornoAgente(
            proyecto = proyecto,
            ajustes = ajustes,
            claves = claves,
            sesiones = sesiones,
            fabrica = { _, _ -> cliente },
            indice = { bloqueoIndice?.await(); indiceFalla?.let { throw it }; archivos.keys.toList() },
            leerArchivo = { r -> leidos += r; bloqueoLectura?.await(); archivos[r] },
            gitignore = { gitignore },
            esperaPuente = 500,
            enlace = EnlaceEditor().apply { seleccion = { this@AgenteViewModelTest.seleccion }; abiertos = { this@AgenteViewModelTest.abiertos } },
        ),
    )

    private suspend fun esperar(motivo: String, condicion: () -> Boolean) {
        try {
            withTimeout(10.seconds) { while (!condicion()) delay(20) }
        } catch (e: Exception) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    private suspend fun listo(vm: AgenteViewModel) {
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.elegirModelo("m-chat")
    }

    @Test fun test_pregunta_y_respuesta_se_guardan_con_titulo() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.enviar("¿Qué es esto?")
        esperar("respuesta") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val m = vm.ui.value.sesion.mensajes
        assertEquals("user", m[0].rol)
        assertEquals("Hola, mundo", m[1].texto)
        assertEquals("¿Qué es esto?", vm.ui.value.sesion.titulo)
        assertEquals(listOf(vm.ui.value.sesion.id), sesiones.listar("demo").map { it.id })
        assertNull(vm.ui.value.respuesta)
        // La primera línea de la conversación es el sistema; el modelo recibe la pregunta tal cual.
        assertEquals("system", cliente.llamadas.single().second.first().rol)
        assertEquals("¿Qué es esto?", cliente.llamadas.single().second.last().texto)
    }

    @Test fun test_la_respuesta_se_ve_mientras_llega() = runBlocking<Unit> {
        cliente.esperar = CompletableDeferred()
        val vm = crear()
        listo(vm)
        vm.enviar("hola")
        esperar("texto parcial") { vm.ui.value.respuesta == "Hola" }
        assertTrue(vm.ui.value.enCurso)
        cliente.esperar!!.complete(Unit)
        esperar("fin") { !vm.ui.value.enCurso }
    }

    @Test fun test_se_envian_los_archivos_mencionados_y_se_anota_cuantos_se_leyeron() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.enviar("explica @main.py y @src/app.py")
        esperar("fin") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val enviado = cliente.llamadas.single().second.last().texto
        assertTrue(enviado.contains("<archivo ruta=\"main.py\">"))
        assertTrue(enviado.contains("def app(): pass"))
        val m = vm.ui.value.sesion.mensajes
        assertEquals(listOf("main.py", "src/app.py"), m[0].menciones)
        assertEquals(2, m[1].archivosLeidos)
    }

    @Test fun test_mas_de_tres_archivos_pide_confirmar_y_no_envia_hasta_confirmar() = runBlocking<Unit> {
        listOf("a", "b", "c", "d").forEach { archivos["$it.py"] = "x = 1" }
        val vm = crear()
        listo(vm)
        vm.enviar("mira @a.py @b.py @c.py @d.py")
        esperar("pendiente") { vm.ui.value.confirmar != null }
        assertEquals(4, vm.ui.value.confirmar!!.archivos.size)
        assertTrue(cliente.llamadas.isEmpty())
        vm.cancelarEnvio()
        assertNull(vm.ui.value.confirmar)
        assertTrue(cliente.llamadas.isEmpty())
        assertTrue(vm.ui.value.sesion.mensajes.isEmpty())
        vm.enviar("mira @a.py @b.py @c.py @d.py")
        esperar("pendiente otra vez") { vm.ui.value.confirmar != null }
        vm.confirmarEnvio()
        esperar("enviado") { !vm.ui.value.enCurso && cliente.llamadas.size == 1 && vm.ui.value.sesion.mensajes.size == 2 }
        assertNull(vm.ui.value.confirmar)
    }

    @Test fun test_un_secreto_mencionado_nunca_se_lee_ni_se_envia() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.enviar("mira @.env y @main.py")
        esperar("pendiente por el secreto") { vm.ui.value.confirmar != null }
        assertTrue(vm.ui.value.confirmar!!.omitidos.any { it.ruta == ".env" && it.motivo == MotivoExclusion.SECRETO })
        vm.confirmarEnvio()
        esperar("enviado") { cliente.llamadas.size == 1 && !vm.ui.value.enCurso }
        assertFalse(leidos.contains(".env"))
        assertFalse(cliente.llamadas.single().second.last().texto.contains("CLAVE=123"))
    }

    @Test fun test_seleccionado_envia_lo_que_hay_en_el_editor() = runBlocking<Unit> {
        seleccion = Seleccionado("src/app.py", "def f(): pass", esSeleccion = true, desdeLinea = 3)
        val vm = crear()
        listo(vm)
        vm.enviar("¿Qué hace @Seleccionado?")
        esperar("fin") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val enviado = cliente.llamadas.single().second.last().texto
        assertTrue(enviado.contains("desde_la_linea=\"3\""))
        assertTrue(enviado.contains("def f(): pass"))
        assertTrue(leidos.isEmpty())
    }

    @Test fun test_sin_clave_no_se_envia_nada_y_avisa() = runBlocking<Unit> {
        claves.borrar("openrouter")
        val vm = crear()
        vm.enviar("hola")
        esperar("aviso") { vm.ui.value.aviso != null }
        assertTrue(vm.ui.value.aviso!!.contains("clave", ignoreCase = true))
        assertTrue(cliente.llamadas.isEmpty())
        assertFalse(vm.ui.value.hayClave)
    }

    @Test fun test_un_proveedor_personalizado_funciona_sin_clave() = runBlocking<Unit> {
        claves.borrar("openrouter")
        ajustes.cambiarProveedor("personalizado")
        ajustes.cambiarUrlPersonalizada("http://localhost:11434/v1")
        val vm = crear()
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.elegirModelo("m-chat")
        vm.enviar("hola")
        esperar("fin") { cliente.llamadas.size == 1 && !vm.ui.value.enCurso }
    }

    @Test fun test_sin_modelo_elegido_pide_elegir_uno() = runBlocking<Unit> {
        val vm = crear()
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.enviar("hola")
        esperar("aviso") { vm.ui.value.aviso != null }
        assertTrue(vm.ui.value.aviso!!.contains("modelo", ignoreCase = true))
        assertTrue(cliente.llamadas.isEmpty())
    }

    @Test fun test_error_del_proveedor_conserva_lo_recibido_y_muestra_el_error() = runBlocking<Unit> {
        cliente.errorAlFinal = ErrorIA(TipoError.LIMITE, "Demasiadas peticiones")
        val vm = crear()
        listo(vm)
        vm.enviar("hola")
        esperar("error") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 3 }
        val m = vm.ui.value.sesion.mensajes
        assertEquals("Hola, mundo", m[1].texto)
        assertFalse(m[1].error)
        assertTrue(m[2].error)
        assertEquals("Demasiadas peticiones", m[2].texto)
        // El error no se manda al modelo en la siguiente pregunta.
        cliente.errorAlFinal = null
        vm.enviar("otra vez")
        esperar("segunda") { !vm.ui.value.enCurso && cliente.llamadas.size == 2 }
        assertTrue(cliente.llamadas[1].second.none { it.texto == "Demasiadas peticiones" })
    }

    @Test fun test_reintentar_repite_la_ultima_pregunta_sin_duplicarla() = runBlocking<Unit> {
        cliente.errorAlFinal = ErrorIA(TipoError.RED, "Sin conexión")
        cliente.respuesta = emptyList()
        val vm = crear()
        listo(vm)
        vm.enviar("hola")
        esperar("error") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.lastOrNull()?.error == true }
        cliente.errorAlFinal = null
        cliente.respuesta = listOf("ahora sí")
        vm.reintentar()
        esperar("ok") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.lastOrNull()?.texto == "ahora sí" }
        assertEquals(listOf("user", "assistant"), vm.ui.value.sesion.mensajes.map { it.rol })
    }

    @Test fun test_detener_corta_la_conexion_y_guarda_lo_que_habia() = runBlocking<Unit> {
        cliente.esperar = CompletableDeferred()
        val vm = crear()
        listo(vm)
        vm.enviar("hola")
        esperar("parcial") { vm.ui.value.respuesta == "Hola" }
        vm.detener()
        esperar("detenido") { !vm.ui.value.enCurso }
        esperar("conexión cerrada") { cliente.cancelado }
        val m = vm.ui.value.sesion.mensajes
        assertEquals(2, m.size)
        assertEquals("Hola", m[1].texto)
        assertEquals(2, sesiones.leer("demo", vm.ui.value.sesion.id)!!.mensajes.size)
    }

    @Test fun test_no_se_puede_enviar_otra_mientras_responde() = runBlocking<Unit> {
        cliente.esperar = CompletableDeferred()
        val vm = crear()
        listo(vm)
        vm.enviar("uno")
        esperar("en curso") { vm.ui.value.enCurso }
        vm.enviar("dos")
        cliente.esperar!!.complete(Unit)
        esperar("fin") { !vm.ui.value.enCurso }
        assertEquals(1, cliente.llamadas.size)
        assertEquals(2, vm.ui.value.sesion.mensajes.size)
    }

    @Test fun test_los_modelos_se_leen_se_ordenan_y_la_eleccion_se_recuerda() = runBlocking<Unit> {
        val vm = crear()
        esperar("modelos") { vm.ui.value.modelos.size == 2 }
        vm.elegirModelo("m-razona")
        assertEquals("m-razona", vm.ui.value.modelo?.id)
        assertEquals("m-razona", ajustes.modeloDe("openrouter"))
        val otra = crear()
        esperar("modelos") { otra.ui.value.modelos.isNotEmpty() }
        assertEquals("m-razona", otra.ui.value.modelo?.id)
    }

    @Test fun test_error_al_leer_modelos_se_muestra_y_se_puede_reintentar() = runBlocking<Unit> {
        cliente.errorModelos = ErrorIA(TipoError.CLAVE, "El proveedor no aceptó la clave")
        val vm = crear()
        esperar("error") { vm.ui.value.errorModelos != null }
        assertTrue(vm.ui.value.errorModelos!!.contains("clave"))
        cliente.errorModelos = null
        vm.cargarModelos()
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() && vm.ui.value.errorModelos == null }
    }

    @Test fun test_el_esfuerzo_solo_se_manda_a_modelos_que_lo_admiten() = runBlocking<Unit> {
        ajustes.cambiarEsfuerzo(Esfuerzo.ALTO)
        val vm = crear()
        listo(vm)
        vm.enviar("a")
        esperar("1") { cliente.llamadas.size == 1 && !vm.ui.value.enCurso }
        assertNull(cliente.llamadas[0].third)
        vm.elegirModelo("m-razona")
        vm.enviar("b")
        esperar("2") { cliente.llamadas.size == 2 && !vm.ui.value.enCurso }
        assertEquals(Esfuerzo.ALTO, cliente.llamadas[1].third)
        assertTrue(vm.ui.value.admiteEsfuerzo)
        vm.elegirModelo("m-chat")
        assertFalse(vm.ui.value.admiteEsfuerzo)
    }

    @Test fun test_guardar_clave_cambia_de_proveedor_y_recarga_los_modelos() = runBlocking<Unit> {
        val vm = crear()
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.cambiarProveedor("openai")
        esperar("sin clave") { !vm.ui.value.hayClave && vm.ui.value.modelos.isEmpty() }
        assertTrue(vm.guardarClave("sk-openai-123"))
        esperar("con clave") { vm.ui.value.hayClave && vm.ui.value.modelos.isNotEmpty() }
        assertEquals("sk-openai-123", claves.leer("openai"))
        assertEquals("sk-secreta", claves.leer("openrouter"))
    }

    @Test fun test_borrar_la_clave_vacia_los_modelos() = runBlocking<Unit> {
        val vm = crear()
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.borrarClave()
        esperar("sin clave") { !vm.ui.value.hayClave && vm.ui.value.modelos.isEmpty() }
        assertFalse(claves.hay("openrouter"))
    }

    @Test fun test_sesiones_nueva_abrir_y_borrar() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.enviar("primera")
        esperar("1") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val primera = vm.ui.value.sesion.id
        vm.nuevaSesion()
        assertTrue(vm.ui.value.sesion.mensajes.isEmpty())
        assertTrue(vm.ui.value.sesion.id != primera)
        vm.enviar("segunda")
        esperar("2") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val segunda = vm.ui.value.sesion.id
        assertEquals(2, vm.ui.value.sesiones.size)
        vm.abrirSesion(primera)
        assertEquals("primera", vm.ui.value.sesion.mensajes.first().texto)
        vm.borrarSesion(primera)
        assertEquals(listOf(segunda), vm.ui.value.sesiones.map { it.id })
        assertEquals(segunda, vm.ui.value.sesion.id)
    }

    @Test fun test_una_sesion_nueva_vacia_no_se_guarda_y_al_volver_se_retoma_la_ultima() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.nuevaSesion(); vm.nuevaSesion()
        assertTrue(sesiones.listar("demo").isEmpty())
        vm.enviar("hola")
        esperar("1") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val otra = crear()
        assertEquals(vm.ui.value.sesion.id, otra.ui.value.sesion.id)
        assertEquals(2, otra.ui.value.sesion.mensajes.size)
    }

    @Test fun test_cada_proyecto_tiene_sus_conversaciones() = runBlocking<Unit> {
        val a = crear("uno")
        listo(a)
        a.enviar("en uno")
        esperar("1") { !a.ui.value.enCurso && a.ui.value.sesion.mensajes.size == 2 }
        val b = crear("dos")
        assertTrue(b.ui.value.sesion.mensajes.isEmpty())
        assertTrue(b.ui.value.sesiones.isEmpty())
    }

    @Test fun test_el_historial_viaja_en_la_segunda_pregunta() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.enviar("primera")
        esperar("1") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        vm.enviar("segunda")
        esperar("2") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 4 }
        val m = cliente.llamadas[1].second
        assertEquals(listOf("system", "user", "assistant", "user"), m.map { it.rol })
        assertEquals("primera", m[1].texto)
    }

    @Test fun test_texto_en_blanco_no_se_envia() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.enviar("   \n ")
        delay(100)
        assertTrue(cliente.llamadas.isEmpty())
        assertTrue(vm.ui.value.sesion.mensajes.isEmpty())
    }

    @Test fun test_la_clave_nunca_aparece_en_el_estado() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.enviar("hola")
        esperar("fin") { !vm.ui.value.enCurso }
        assertFalse(vm.ui.value.toString().contains("sk-secreta"))
    }

    @Test fun test_uso_del_contexto_crece_con_la_conversacion() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        val antes = vm.ui.value.tokensUsados
        vm.enviar("x".repeat(4_000))
        esperar("fin") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        assertTrue(vm.ui.value.tokensUsados >= antes + 1_000)
        assertEquals(8_000, vm.ui.value.modelo?.contexto)
    }

    @Test fun test_el_indice_se_pide_para_las_sugerencias() = runBlocking<Unit> {
        val vm = crear()
        vm.refrescarIndice()
        esperar("índice") { vm.indice.value.isNotEmpty() }
        assertNotNull(vm.indice.value.firstOrNull { it == "main.py" })
        abiertos = listOf("main.py")
        val s = vm.sugerir("")
        assertEquals(Sugerencia.Seleccionado, s[0])            // hay un archivo abierto
        assertEquals("main.py", (s[1] as Sugerencia.Ruta).ruta)
    }

    @Test fun test_enviar_dice_si_acepto_el_texto() = runBlocking<Unit> {
        val sinModelo = crear()
        esperar("modelos") { sinModelo.ui.value.modelos.isNotEmpty() }
        assertFalse(sinModelo.enviar("hola"))                 // falta elegir modelo: la pregunta no debe borrarse
        assertFalse(sinModelo.enviar("   "))
        sinModelo.elegirModelo("m-chat")
        assertTrue(sinModelo.enviar("hola"))
        assertFalse(sinModelo.enviar("otra a la vez"))        // ya está respondiendo
        claves.borrar("openrouter")
        val sinClave = crear()
        assertFalse(sinClave.enviar("hola"))
    }

    @Test fun test_cancelar_la_confirmacion_devuelve_la_pregunta() = runBlocking<Unit> {
        listOf("a", "b", "c", "d").forEach { archivos["$it.py"] = "x = 1" }
        val vm = crear()
        listo(vm)
        assertTrue(vm.enviar("mira @a.py @b.py @c.py @d.py"))
        esperar("pendiente") { vm.ui.value.confirmar != null }
        assertEquals("mira @a.py @b.py @c.py @d.py", vm.cancelarEnvio())
        assertNull(vm.cancelarEnvio())
    }

    @Test fun test_reintentar_y_cancelar_la_confirmacion_no_pierde_la_pregunta() = runBlocking<Unit> {
        listOf("a", "b", "c", "d").forEach { archivos["$it.py"] = "x = 1" }
        cliente.errorAlFinal = ErrorIA(TipoError.RED, "Sin conexión")
        cliente.respuesta = emptyList()
        val vm = crear()
        listo(vm)
        vm.enviar("mira @a.py @b.py @c.py @d.py")
        esperar("pendiente") { vm.ui.value.confirmar != null }
        vm.confirmarEnvio()
        esperar("error") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.lastOrNull()?.error == true }
        vm.reintentar()
        esperar("pendiente otra vez") { vm.ui.value.confirmar != null }
        vm.cancelarEnvio()
        assertEquals(listOf("user", "assistant"), vm.ui.value.sesion.mensajes.map { it.rol })
        assertEquals("mira @a.py @b.py @c.py @d.py", vm.ui.value.sesion.mensajes.first().texto)
    }

    @Test fun test_si_el_proveedor_cambia_mientras_se_confirma_el_chat_no_se_bloquea() = runBlocking<Unit> {
        listOf("a", "b", "c", "d").forEach { archivos["$it.py"] = "x = 1" }
        val vm = crear()
        listo(vm)
        vm.enviar("mira @a.py @b.py @c.py @d.py")
        esperar("pendiente") { vm.ui.value.confirmar != null }
        vm.cambiarProveedor("personalizado")                  // sin dirección: ya no hay proveedor
        vm.confirmarEnvio()
        esperar("libre") { !vm.ui.value.enCurso }
        assertNotNull(vm.ui.value.aviso)
        assertTrue(cliente.llamadas.isEmpty())
    }

    @Test fun test_detener_mientras_se_leen_los_archivos_cancela_el_envio() = runBlocking<Unit> {
        bloqueoLectura = CompletableDeferred()
        val vm = crear()
        listo(vm)
        vm.enviar("mira @main.py")
        esperar("leyendo") { vm.ui.value.enCurso && leidos.isNotEmpty() }
        vm.detener()
        esperar("libre") { !vm.ui.value.enCurso }
        bloqueoLectura!!.complete(Unit)
        delay(200)
        assertTrue(cliente.llamadas.isEmpty())
        assertTrue(vm.ui.value.sesion.mensajes.isEmpty())
    }

    @Test fun test_renombrar_mientras_responde_no_se_pierde() = runBlocking<Unit> {
        cliente.esperar = CompletableDeferred()
        val vm = crear()
        listo(vm)
        vm.enviar("hola")
        esperar("parcial") { vm.ui.value.respuesta == "Hola" }
        vm.renombrarSesion(vm.ui.value.sesion.id, "Mi título")
        cliente.esperar!!.complete(Unit)
        esperar("fin") { !vm.ui.value.enCurso }
        assertEquals("Mi título", vm.ui.value.sesion.titulo)
        assertEquals("Mi título", sesiones.leer("demo", vm.ui.value.sesion.id)!!.titulo)
    }

    @Test fun test_una_pregunta_sin_arrobas_no_espera_al_puente() = runBlocking<Unit> {
        bloqueoIndice = CompletableDeferred()                  // el puente no contesta
        val vm = crear()
        listo(vm)
        vm.enviar("explícame las listas")
        esperar("mensaje y envío") { vm.ui.value.sesion.mensajes.isNotEmpty() && cliente.llamadas.size == 1 }
        assertEquals("user", vm.ui.value.sesion.mensajes.first().rol)
        bloqueoIndice!!.complete(Unit)
    }

    @Test fun test_detener_mientras_se_espera_al_puente_no_envia_nada() = runBlocking<Unit> {
        val vm0 = crear()
        listo(vm0)
        indiceFalla = null
        bloqueoIndice = CompletableDeferred()
        val vm = crear("otro")
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.elegirModelo("m-chat")
        vm.enviar("mira @main.py")
        esperar("preparando") { vm.ui.value.enCurso && vm.ui.value.preparando }
        vm.detener()
        esperar("libre") { !vm.ui.value.enCurso }
        assertFalse(vm.ui.value.preparando)
        bloqueoIndice!!.complete(Unit)
        delay(300)
        assertTrue(cliente.llamadas.isEmpty())
        assertTrue(vm.ui.value.sesion.mensajes.isEmpty())
    }

    @Test fun test_si_el_puente_no_contesta_el_indice_marca_error_y_se_reintenta() = runBlocking<Unit> {
        bloqueoIndice = CompletableDeferred()
        val vm = crear()
        esperar("error por tiempo") { vm.ui.value.indiceEstado == EstadoIndice.ERROR }
        assertTrue(vm.ui.value.indiceError!!.contains("puente", ignoreCase = true))
        bloqueoIndice!!.complete(Unit)
        vm.refrescarIndice()
        esperar("listo") { vm.ui.value.indiceEstado == EstadoIndice.LISTO && vm.indice.value.isNotEmpty() }
        assertNull(vm.ui.value.indiceError)
    }

    @Test fun test_error_del_puente_al_leer_el_indice() = runBlocking<Unit> {
        indiceFalla = dev.colmenide.app.puente.ErrorPuente("DESCONECTADO", "Se perdió la conexión con el puente.")
        val vm = crear()
        esperar("error") { vm.ui.value.indiceEstado == EstadoIndice.ERROR }
        assertTrue(vm.ui.value.indiceError!!.contains("conexión"))
        indiceFalla = null
        vm.refrescarIndice()
        esperar("listo") { vm.ui.value.indiceEstado == EstadoIndice.LISTO }
    }

    @Test fun test_mencion_sin_poder_leer_los_archivos_avisa_pero_envia_la_pregunta() = runBlocking<Unit> {
        indiceFalla = dev.colmenide.app.puente.ErrorPuente("DESCONECTADO", "Se perdió la conexión con el puente.")
        val vm = crear()
        listo(vm)
        vm.enviar("mira @main.py")
        esperar("enviada") { cliente.llamadas.size == 1 && !vm.ui.value.enCurso }
        assertTrue(vm.ui.value.aviso!!.contains("@"))
        assertFalse(cliente.llamadas.single().second.last().texto.contains("<archivo"))
    }

    // ---------- Proyecto completo (herramientas de solo lectura) ----------

    private fun llamada(id: String, nombre: String, args: String) = EventoIA.Herramientas(listOf(LlamadaHerramienta(id, nombre, args)))

    private suspend fun listoConHerramientas(vm: AgenteViewModel) {
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.elegirModelo("m-razona")
        vm.cambiarProyectoCompleto(true)
        esperar("índice") { vm.ui.value.indiceEstado == EstadoIndice.LISTO }
    }

    @Test fun test_proyecto_completo_lee_con_herramientas_y_guarda_los_pasos() = runBlocking<Unit> {
        cliente.guion = { ronda, _ ->
            if (ronda == 0) listOf(EventoIA.Texto("Voy a mirar."), llamada("c1", "leer_archivo", """{"ruta":"main.py"}"""), EventoIA.Fin("tool_calls", null, null))
            else listOf(EventoIA.Texto("Imprime un saludo."), EventoIA.Fin("stop", null, null))
        }
        val vm = crear()
        listoConHerramientas(vm)
        vm.enviar("¿Qué hace el proyecto?")
        esperar("respuesta") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val r = vm.ui.value.sesion.mensajes[1]
        assertEquals("Imprime un saludo.", r.texto)
        assertEquals(listOf("Leyó main.py"), r.pasos)
        assertEquals(1, r.archivosLeidos)
        assertTrue(vm.ui.value.pasos.isEmpty()) // los pasos en vivo se limpian al terminar
        // Primera ronda: el sistema lleva el mapa del proyecto y se ofrecen las cuatro herramientas.
        val (primeros, herramientas) = cliente.conHerramientas[0]
        assertTrue(primeros.first().texto.contains("main.py"))
        assertFalse(primeros.first().texto.contains("CLAVE=123"))
        assertEquals(4, herramientas.size)
        // Segunda ronda: va la llamada del modelo y la respuesta de la herramienta con el mismo id.
        val segundos = cliente.conHerramientas[1].first
        val asistente = segundos.first { it.llamadas.isNotEmpty() }
        assertEquals("c1", asistente.llamadas.single().id)
        val herramienta = segundos.last()
        assertEquals("tool", herramienta.rol)
        assertEquals("c1", herramienta.idLlamada)
        assertTrue(herramienta.texto.contains("1| print('hola')"))
    }

    @Test fun test_proyecto_completo_no_entrega_secretos() = runBlocking<Unit> {
        cliente.guion = { ronda, _ ->
            if (ronda == 0) listOf(llamada("c1", "leer_archivo", """{"ruta":".env"}"""), EventoIA.Fin("tool_calls", null, null))
            else listOf(EventoIA.Texto("No puedo."), EventoIA.Fin("stop", null, null))
        }
        val vm = crear()
        listoConHerramientas(vm)
        vm.enviar("lee la configuración")
        esperar("respuesta") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        assertFalse(leidos.contains(".env"))
        assertTrue(cliente.conHerramientas[1].first.last().texto.startsWith("No se puede leer"))
    }

    @Test fun test_proyecto_completo_tiene_tope_de_pasos() = runBlocking<Unit> {
        cliente.guion = { ronda, ultima ->
            if (ultima) listOf(EventoIA.Texto("Con lo que vi: es un saludo."), EventoIA.Fin("stop", null, null))
            else listOf(llamada("c$ronda", "listar_carpeta", """{"ruta":""}"""), EventoIA.Fin("tool_calls", null, null))
        }
        val vm = crear()
        listoConHerramientas(vm)
        vm.enviar("explora todo")
        esperar("respuesta") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        assertEquals(MAX_PASOS_AGENTE + 1, cliente.conHerramientas.size)
        // La última ronda sigue declarando las herramientas (lo exigen algunos proveedores) pero con tool_choice «none»,
        // y no añade un mensaje de usuario tras los de herramienta: el aviso va en el último resultado.
        assertEquals(listOf(true), cliente.ultimas.filter { it })
        assertTrue(cliente.ultimas.last())
        assertTrue(cliente.conHerramientas.last().second.isNotEmpty())
        val ultimos = cliente.conHerramientas.last().first
        assertEquals("tool", ultimos.last().rol)
        assertTrue(ultimos.last().texto.contains("contesta ahora"))
        assertEquals("Con lo que vi: es un saludo.", vm.ui.value.sesion.mensajes[1].texto)
        assertEquals(MAX_PASOS_AGENTE, vm.ui.value.sesion.mensajes[1].pasos.size)
    }

    @Test fun test_modelo_sin_herramientas_recibe_solo_el_mapa_y_avisa() = runBlocking<Unit> {
        cliente.listaModelos = listOf(ModeloIA("m-simple", "Simple", 8_000, razonamiento = false, herramientas = false))
        val vm = crear()
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.elegirModelo("m-simple")
        vm.cambiarProyectoCompleto(true)
        vm.enviar("¿qué hay?")
        esperar("respuesta") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        assertTrue(cliente.conHerramientas.isEmpty())
        assertTrue(cliente.llamadas.single().second.first().texto.contains("src/"))
        assertTrue(vm.ui.value.aviso.orEmpty(), vm.ui.value.aviso.orEmpty().contains("herramientas"))
    }

    @Test fun test_detener_en_medio_de_las_herramientas_guarda_lo_que_habia() = runBlocking<Unit> {
        cliente.guion = { ronda, _ ->
            if (ronda == 0) listOf(llamada("c1", "leer_archivo", """{"ruta":"main.py"}"""), EventoIA.Fin("tool_calls", null, null))
            else listOf(EventoIA.Texto("no debería llegar"), EventoIA.Fin("stop", null, null))
        }
        bloqueoLectura = CompletableDeferred()
        val vm = crear()
        listoConHerramientas(vm)
        vm.enviar("mira")
        esperar("leyendo") { leidos.contains("main.py") }
        vm.detener()
        esperar("parado") { !vm.ui.value.enCurso }
        assertEquals(1, vm.ui.value.sesion.mensajes.size) // la pregunta queda; no hay respuesta inventada
    }

    @Test fun test_si_el_proveedor_rechaza_las_herramientas_se_pregunta_con_el_mapa() = runBlocking<Unit> {
        cliente.guion = { _, _ -> throw ErrorIA(TipoError.OTRO, "El proveedor rechazó la petición (HTTP 400).", codigo = 400) }
        val vm = crear()
        listoConHerramientas(vm)
        vm.enviar("¿qué hay?")
        esperar("respuesta") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        assertEquals("Hola, mundo", vm.ui.value.sesion.mensajes[1].texto)
        assertTrue(cliente.llamadas.single().second.first().texto.contains("no puede usar herramientas"))
        assertTrue(vm.ui.value.aviso.orEmpty(), vm.ui.value.aviso.orEmpty().contains("herramientas"))
        // La siguiente pregunta ya no las intenta con este modelo.
        vm.enviar("¿y ahora?")
        esperar("segunda") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 4 }
        assertEquals(1, cliente.conHerramientas.size)
    }

    @Test fun test_con_herramientas_no_se_manda_esfuerzo() = runBlocking<Unit> {
        cliente.guion = { _, _ -> listOf(EventoIA.Texto("ok"), EventoIA.Fin("stop", null, null)) }
        val vm = crear()
        listoConHerramientas(vm)
        vm.cambiarEsfuerzo(Esfuerzo.ALTO)
        vm.enviar("hola")
        esperar("respuesta") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        assertEquals(listOf<Esfuerzo?>(null), cliente.esfuerzos)
    }

    @Test fun test_sin_texto_final_quedan_los_pasos_con_un_aviso() = runBlocking<Unit> {
        cliente.guion = { ronda, _ ->
            if (ronda == 0) listOf(llamada("c1", "leer_archivo", """{"ruta":"main.py"}"""), EventoIA.Fin("tool_calls", null, null))
            else listOf(EventoIA.Fin("stop", null, null))
        }
        val vm = crear()
        listoConHerramientas(vm)
        vm.enviar("mira")
        esperar("fin") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val m = vm.ui.value.sesion.mensajes[1]
        assertTrue(m.error)
        assertEquals(listOf("Leyó main.py"), m.pasos)
    }

    @Test fun test_el_tope_de_lectura_no_pasa_de_la_mitad_del_contexto_del_modelo() = runBlocking<Unit> {
        cliente.listaModelos = listOf(ModeloIA("m-corto", "Corto", 4_000, razonamiento = false, herramientas = true))
        archivos["grande.py"] = "valor_muy_largo_de_ejemplo = 12345678901\n".repeat(300)
        cliente.guion = { ronda, _ ->
            if (ronda == 0) listOf(llamada("c1", "leer_archivo", """{"ruta":"grande.py"}"""), EventoIA.Fin("tool_calls", null, null))
            else listOf(EventoIA.Texto("ok"), EventoIA.Fin("stop", null, null))
        }
        val vm = crear()
        esperar("modelos") { vm.ui.value.modelos.isNotEmpty() }
        vm.elegirModelo("m-corto")
        vm.cambiarProyectoCompleto(true)
        vm.enviar("lee grande.py")
        esperar("fin") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        val resultado = cliente.conHerramientas[1].first.last().texto
        assertTrue(resultado.takeLast(200), resultado.contains("límite"))
        assertTrue(resultado.length < 9_000)
    }

    @Test fun test_el_borrador_vive_en_el_viewmodel_y_se_vacia_al_enviar() = runBlocking<Unit> {
        val vm = crear()
        listo(vm)
        vm.cambiarBorrador("hola a medias")
        assertEquals("hola a medias", vm.borrador.value) // sobrevive aunque el panel salga de pantalla
        vm.prepararPregunta("Explícame este error")
        assertEquals("hola a medias\n\nExplícame este error", vm.borrador.value) // se añade debajo de lo escrito
        vm.enviar(vm.borrador.value)
        esperar("enviado") { !vm.ui.value.enCurso && vm.ui.value.sesion.mensajes.size == 2 }
        assertEquals("", vm.borrador.value)
    }

    @Test fun test_preparar_una_pregunta_no_borra_lo_que_ya_habia_escrito() = runBlocking<Unit> {
        val vm = crear()
        vm.cambiarBorrador("mi duda de antes")
        vm.prepararPregunta("Explícame este error")
        assertEquals("mi duda de antes\n\nExplícame este error", vm.borrador.value)
        // Cada preparación avisa una vez a la caja de texto (aunque el texto se repita).
        assertEquals(1, vm.preparadas.value)
        vm.prepararPregunta("otra")
        assertEquals(2, vm.preparadas.value)
    }
}
