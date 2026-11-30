package dev.colmenide.app.lsp

import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertFalse
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import dev.colmenide.app.editor.Simbolo
import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.PuenteDePrueba
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** AyudaPython contra el puente real, con un Pyrefly y un Ruff falsos (PuenteDePrueba.lspFalso). */
class AyudaPythonTest {
    private lateinit var hilo: ExecutorCoroutineDispatcher
    private lateinit var alcance: CoroutineScope
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private lateinit var canal: CanalCambiable

    private fun arrancar(conLsp: Boolean = true, conPyright: Boolean = false, graciaLsp: Double? = null) = runBlocking {
        hilo = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        alcance = CoroutineScope(SupervisorJob() + hilo)
        puente = PuenteDePrueba.arrancar(conLspFalso = conLsp, conPyright = conPyright, graciaLsp = graciaLsp)
        File(puente.raiz, "p").mkdirs()
        canal = CanalCambiable(puente)
        canal.reconectar()
    }

    @After fun terminar() {
        alcance.cancel()
        canal.cerrarTodo()
        puente.detener()
        hilo.close()
    }

    private suspend fun esperar(motivo: String, condicion: suspend () -> Boolean) {
        try {
            withTimeout(10.seconds) { while (!condicion()) delay(50) }
        } catch (e: Exception) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    private fun registro() = File(puente.home, "lsp.log").takeIf { it.exists() }?.readLines().orEmpty()

    @Test fun test_abre_y_recibe_diagnosticos_de_ambos() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\nERROR aquí\n")
        esperar("diagnósticos de Pyrefly y Ruff") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 2 }
        val lista = ayuda.diagnosticos.value.getValue("p/a.py")
        assertEquals(setOf("Pyrefly", "Ruff"), lista.map { it.fuente }.toSet())
        assertTrue(lista.all { it.linea == 1 && it.columna == 0 })
        assertEquals(setOf(Severidad.ERROR, Severidad.AVISO), lista.map { it.severidad }.toSet())
        assertEquals("pyrefly: error en la línea 2", lista.single { it.fuente == "Pyrefly" }.mensaje) // solo la primera línea
        assertEquals("E1", lista.single { it.fuente == "Pyrefly" }.codigo)
        assertEquals(EstadoAyuda.Lista, ayuda.estado.value)
        // Un archivo que no es .py ni del proyecto no se envía.
        ayuda.abrir("p/notas.txt", "ERROR")
        ayuda.abrir("otro/b.py", "ERROR")
        delay(500)
        assertEquals(setOf("p/a.py"), ayuda.diagnosticos.value.keys)
        assertEquals(2, registro().count { "abrir" in it })
    }

    @Test fun test_los_cambios_actualizan_y_cerrar_limpia() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        ayuda.cambiar("p/a.py", "ERROR\nERROR\n")
        esperar("cuatro diagnósticos") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 4 }
        ayuda.cerrar("p/a.py")
        esperar("sin diagnósticos al cerrar") { ayuda.diagnosticos.value.isEmpty() }
    }

    @Test fun test_sugerencias_ven_el_ultimo_texto() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance, retardoCambios = 5.seconds)
        ayuda.abrir("p/a.py", "")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        ayuda.cambiar("p/a.py", "impr")
        val lista = ayuda.completar("p/a.py", 0, 4)!!
        assertTrue(lista.toString(), lista.any { it.etiqueta == "visto:impr" })
        val print = lista.single { it.etiqueta == "print" }
        assertEquals(TipoSugerencia.FUNCION, print.tipo)
        assertEquals("(*values) -> None", print.detalle)
        assertEquals("a", print.orden)
        // Con el texto del editor, aunque el último cambio aún no se haya avisado.
        assertTrue(ayuda.completar("p/a.py", 0, 3, texto = "abc")!!.any { it.etiqueta == "visto:abc" })
    }

    @Test fun test_responde_configuracion_con_el_venv() = runBlocking<Unit> {
        arrancar()
        val config = File(puente.home, "config-pyrefly.json")
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("Pyrefly pidió la configuración") { config.exists() }
        assertEquals("[null]", config.readText().replace(" ", ""))
        // Una ayuda nueva sobre un proyecto que ya tiene .venv le da su Python a Pyrefly.
        ayuda.detener()
        File(puente.raiz, "p/.venv/bin").mkdirs()
        File(puente.raiz, "p/.venv/bin/python").writeText("")
        config.delete()
        val otra = AyudaPython(canal, "p", alcance)
        otra.abrir("p/a.py", "x = 1\n")
        esperar("Pyrefly pidió la configuración con el venv") { config.exists() && config.readText().contains("pythonPath") }
        val ruta = File(puente.raiz, "p").canonicalPath
        assertTrue(config.readText(), config.readText().contains("$ruta/.venv/bin/python"))
    }

    private suspend fun terminarUnProceso() {
        canal.llamar("sesiones.abrir", kotlinx.serialization.json.buildJsonObject {
            put("tipo", kotlinx.serialization.json.JsonPrimitive("proceso"))
            put("comando", kotlinx.serialization.json.JsonPrimitive("true"))
            put("cwd", kotlinx.serialization.json.JsonPrimitive("p"))
        })
    }

    @Test fun test_reinicia_pyrefly_si_cambia_el_entorno() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        // Un proceso que no toca el entorno no reinicia nada.
        terminarUnProceso()
        delay(1500)
        assertEquals(1, registro().count { it.startsWith("pyrefly abrir") })
        // uv crea .venv y le instala algo: Pyrefly en marcha no lo vería, así que se reinicia.
        val sitio = File(puente.raiz, "p/.venv/lib/python3.14/site-packages").apply { mkdirs() }
        File(puente.raiz, "p/.venv/pyvenv.cfg").writeText("home = /usr/bin\n")
        File(puente.raiz, "p/.venv/bin").mkdirs()
        File(puente.raiz, "p/.venv/bin/python").writeText("")
        terminarUnProceso()
        esperar("Pyrefly se reinició") { registro().count { it.startsWith("pyrefly abrir") } == 2 }
        assertEquals(1, registro().count { it.startsWith("ruff abrir") }) // Ruff no se toca
        esperar("y sigue lista") { ayuda.estado.value == EstadoAyuda.Lista }
        File(sitio, "paquete-nuevo").mkdirs()
        File(sitio, "paquete-nuevo").setLastModified(System.currentTimeMillis() + 5_000)
        sitio.setLastModified(System.currentTimeMillis() + 5_000)
        terminarUnProceso()
        esperar("otra vez al instalar un paquete") { registro().count { it.startsWith("pyrefly abrir") } == 3 }
    }

    @Test fun test_pyrefly_recibe_sus_opciones_y_ruff_no() = runBlocking<Unit> {
        arrancar()
        File(puente.raiz, "p/.venv/bin").mkdirs()
        File(puente.raiz, "p/.venv/bin/python").writeText("")
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        val pyrefly = kotlinx.serialization.json.Json.parseToJsonElement(File(puente.home, "init-pyrefly.json").readText()).jsonObject
        // Sin esto Pyrefly no enseña errores de tipos en proyectos sin pyrefly.toml (comprobado con el real).
        assertEquals("force-on", pyrefly["pyrefly"]!!.jsonObject["displayTypeErrors"]!!.jsonPrimitive.content)
        assertEquals("openFilesOnly", pyrefly["analysis"]!!.jsonObject["diagnosticMode"]!!.jsonPrimitive.content)
        val ruta = File(puente.raiz, "p").canonicalPath
        assertEquals("$ruta/.venv/bin/python", pyrefly["pythonPath"]!!.jsonPrimitive.content)
        assertEquals("null", File(puente.home, "init-ruff.json").readText().trim())
    }

    @Test fun test_las_pistas_de_pyrefly_se_ocultan() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "import os HINT\nERROR\n")
        esperar("diagnósticos") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 2 }
        delay(300)
        assertTrue(ayuda.diagnosticos.value.getValue("p/a.py").none { it.mensaje == "pista" })
    }

    @Test fun test_sugerencias_traen_las_ediciones_del_import() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\nPa")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        val path = ayuda.completar("p/a.py", 1, 2, texto = "x = 1\nPa")!!.single { it.etiqueta == "Path" }
        assertEquals(listOf(EdicionTexto(0, 0, 0, 0, "from pathlib import Path\n")), path.ediciones)
        assertEquals("Path", path.insertar)
    }

    @Test fun test_sin_servidores_no_rompe() = runBlocking<Unit> {
        arrancar(conLsp = false)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "ERROR\n")
        esperar("avisa de que no está instalada") { ayuda.estado.value is EstadoAyuda.NoInstalada }
        assertTrue((ayuda.estado.value as EstadoAyuda.NoInstalada).mensaje.contains("Ajustes"))
        assertNull(ayuda.completar("p/a.py", 0, 1))
        ayuda.cambiar("p/a.py", "otra cosa\n")
        ayuda.cerrar("p/a.py")
        delay(300)
        assertTrue(ayuda.diagnosticos.value.isEmpty())
    }

    @Test fun test_reconexion_conserva_los_servidores_y_refresca_los_problemas() = runBlocking<Unit> {
        // Reiniciar Pyright/Ruff en cada caída de la conexión es lo que más carga al teléfono: se reanudan.
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "ERROR\n")
        esperar("diagnósticos") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 2 }
        ayuda.cambiar("p/a.py", "ERROR\nERROR\n")
        esperar("cambio aplicado") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 4 }
        val cambiosAntes = registro().count { "cambio" in it }
        canal.reconectar()
        esperar("se vuelven a enviar los textos a los servidores que siguen vivos") { registro().count { "cambio" in it } >= cambiosAntes + 2 }
        delay(500)
        assertEquals("no se reabrió nada: los servidores son los mismos", 2, registro().count { "abrir" in it })
        assertEquals(4, ayuda.diagnosticos.value["p/a.py"].orEmpty().size)
        assertEquals(EstadoAyuda.Lista, ayuda.estado.value)
        // Y siguen contestando.
        assertTrue(ayuda.completar("p/a.py", 0, 2, texto = "ab") != null)
    }

    @Test fun test_un_servidor_que_la_app_no_conoce_se_detiene_al_reanudar() = runBlocking<Unit> {
        // Si la caída pilló un `lsp.iniciar` en vuelo, el puente pudo arrancar un servidor que la app nunca llegó a conocer.
        arrancar()
        File(puente.raiz, "p2").mkdirs()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "ERROR\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        canal.llamar("lsp.iniciar", buildJsonObject { put("servidor", "ruff"); put("proyecto", "p2"); put("cliente_id", ayuda.clienteId) })
        fun suyos() = runBlocking { canal.llamar("lsp.reanudar", buildJsonObject { put("cliente_id", ayuda.clienteId) })["servidores"]!!.jsonArray.size }
        assertEquals(3, suyos())
        canal.reconectar()
        esperar("el huérfano desconocido se detuvo") { suyos() == 2 }
    }

    @Test fun test_si_el_puente_ya_olvido_los_servidores_se_arrancan_de_nuevo() = runBlocking<Unit> {
        arrancar(graciaLsp = 0.3)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "ERROR\n")
        esperar("diagnósticos") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 2 }
        canal.reconectar(pausaMs = 1500) // pasa más tiempo que la gracia: el puente los apagó
        esperar("se reabrió en servidores nuevos") { registro().count { "abrir" in it } == 4 }
        esperar("con problemas otra vez") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 2 }
        assertEquals(EstadoAyuda.Lista, ayuda.estado.value)
    }

    @Test fun test_detener_para_los_servidores() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        ayuda.detener()
        assertEquals(EstadoAyuda.Inactiva, ayuda.estado.value)
        assertNull(ayuda.completar("p/a.py", 0, 0))
    }

    @Test fun test_si_muere_solo_pyrefly_se_rearranca() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        ayuda.cambiar("p/a.py", "MORIR_PYREFLY\n")
        esperar("Pyrefly vuelve a abrir el archivo") { registro().count { it.startsWith("pyrefly abrir") } == 2 }
        esperar("sugerencias otra vez") { ayuda.completar("p/a.py", 0, 2, texto = "ab") != null }
    }

    @Test fun test_tras_instalar_se_puede_reintentar() = runBlocking<Unit> {
        arrancar()
        val prefijo = File(puente.home, "prefijo")
        File(prefijo, "bin/pyrefly").delete()
        File(prefijo, "bin/ruff").delete()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "ERROR\n")
        esperar("no instalada") { ayuda.estado.value is EstadoAyuda.NoInstalada }
        PuenteDePrueba.lspFalso(puente.home) // «se instala»
        ayuda.reintentar()
        esperar("lista tras reintentar") { ayuda.estado.value == EstadoAyuda.Lista }
        esperar("diagnósticos") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 2 }
    }

    @Test fun test_acciones_de_un_problema_las_da_su_servidor() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "ERROR\n")
        esperar("diagnósticos") { ayuda.diagnosticos.value["p/a.py"].orEmpty().size == 2 }
        val deTipos = ayuda.diagnosticos.value.getValue("p/a.py").single { it.fuente == "Pyrefly" }
        val acciones = ayuda.acciones("p/a.py", deTipos)!!
        // El «comando sin edición» no se ofrece; el arreglo trae su edición.
        assertEquals(listOf(Accion("pyrefly arregla E0", listOf(EdicionTexto(0, 0, 0, 5, "ARREGLADO")), preferida = true)), acciones)
        assertEquals(1, registro().count { it == "pyrefly codeAction" })
        assertEquals(0, registro().count { it == "ruff codeAction" }) // solo se pregunta a quien lo publicó
        val deRuff = ayuda.diagnosticos.value.getValue("p/a.py").single { it.fuente == "Ruff" }
        assertEquals("ruff arregla E0", ayuda.acciones("p/a.py", deRuff)!!.single().titulo)
        assertEquals(1, registro().count { it == "ruff codeAction" })
    }

    @Test fun test_formatear_ordenar_imports_y_arreglar_todo_usan_ruff() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        assertEquals(listOf(EdicionTexto(0, 0, 0, 0, "# formateado\n")), ayuda.formatear("p/a.py"))
        assertEquals(listOf(EdicionTexto(0, 0, 0, 0, "# organizado\n")), ayuda.ordenarImports("p/a.py"))
        assertEquals(listOf(EdicionTexto(0, 0, 0, 0, "# arreglado\n")), ayuda.arreglarTodo("p/a.py"))
        assertEquals(0, registro().count { it.startsWith("pyrefly ") && ("formatting" in it || "codeAction" in it) })
    }

    @Test fun test_acciones_sin_servidor_avisan() = runBlocking<Unit> {
        arrancar(conLsp = false)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("no instalada") { ayuda.estado.value is EstadoAyuda.NoInstalada }
        assertNull(ayuda.formatear("p/a.py"))
        assertNull(ayuda.ordenarImports("p/a.py"))
        assertNull(ayuda.arreglarTodo("p/a.py"))
        val d = Diagnostico(0, 0, 0, 1, Severidad.ERROR, "m", "Pyrefly")
        assertNull(ayuda.acciones("p/a.py", d))
    }

    @Test fun test_un_servidor_que_no_responde_no_cuelga() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "SIN_RESPUESTA\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        val t0 = System.currentTimeMillis()
        assertNull(ayuda.formatear("p/a.py", tiempo = 700.milliseconds))
        assertTrue(System.currentTimeMillis() - t0 < 5_000)
    }

    @Test fun test_informacion_de_un_simbolo() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = f(1)\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        // Markdown del servidor → texto llano: sin vallas de código ni rayas.
        assertEquals("(function) f: int\n\nDocumentación de f", ayuda.informacion("p/a.py", 0, 4))
    }

    @Test fun test_definicion_dentro_y_fuera_del_proyecto() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\ny = FUERA\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        assertEquals(Ubicacion.EnProyecto("p/a.py", 0, 4), ayuda.definicion("p/a.py", 0, 0))
        assertEquals(Ubicacion.Fuera("/usr/lib/python3/os.py", 11), ayuda.definicion("p/a.py", 1, 4))
    }

    @Test fun test_simbolos_del_archivo() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "class A:\n    def f(self): ...\n\ndef g(): ...\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        assertEquals(
            listOf(Simbolo("A", "clase", 0, 6, 0), Simbolo("f", "método", 1, 8, 1), Simbolo("g", "función", 3, 4, 0)),
            ayuda.simbolos("p/a.py"),
        )
        // Lista plana (SymbolInformation): también vale.
        assertEquals(listOf(Simbolo("PLANO", "variable", 2, 0, 0)), ayuda.simbolos("p/a.py", "PLANO = 1\n"))
    }

    @Test fun test_informacion_y_definicion_sin_servidor() = runBlocking<Unit> {
        arrancar(conLsp = false)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("no instalada") { ayuda.estado.value is EstadoAyuda.NoInstalada }
        assertNull(ayuda.informacion("p/a.py", 0, 0))
        assertNull(ayuda.definicion("p/a.py", 0, 0))
        assertNull(ayuda.simbolos("p/a.py"))
    }

    private fun cambiarElEntorno() {
        File(puente.raiz, "p/.venv/lib/python3.14/site-packages").mkdirs()
        File(puente.raiz, "p/.venv/pyvenv.cfg").writeText("home = /usr/bin\n")
        File(puente.raiz, "p/.venv/bin").mkdirs()
        File(puente.raiz, "p/.venv/bin/python").writeText("")
    }

    @Test fun test_reiniciar_pyrefly_mientras_aun_arranca_ruff_no_lo_deja_parado() = runBlocking<Unit> {
        arrancar()
        File(puente.home, "ruff-lento").writeText("")
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("Pyrefly arrancó (Ruff aún no)") { File(puente.home, "init-pyrefly.json").exists() }
        assertTrue(ayuda.estado.value != EstadoAyuda.Lista)
        cambiarElEntorno()
        terminarUnProceso() // → refrescarEntorno → reinicio de Pyrefly durante el arranque
        esperar("Pyrefly reabrió el archivo tras reiniciarse") { registro().count { it.startsWith("pyrefly abrir") } == 2 }
        esperar("todo listo") { ayuda.estado.value == EstadoAyuda.Lista }
        assertNotNull(ayuda.completar("p/a.py", 0, 1, texto = "x"))
    }

    @Test fun test_un_paquete_instalado_desde_una_terminal_tambien_se_nota() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance, intervaloEntorno = 300.milliseconds)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        // Nada termina ningún proceso (una pestaña de terminal sigue abierta), pero el .venv cambia.
        cambiarElEntorno()
        esperar("Pyrefly se reinició solo") { registro().count { it.startsWith("pyrefly abrir") } == 2 }
    }

    // --- Pyright -----------------------------------------------------------------------------

    @Test fun test_pyright_primero_con_su_configuracion_pro() = runBlocking<Unit> {
        arrancar(conPyright = true)
        File(puente.raiz, "p/.venv/bin").mkdirs()
        File(puente.raiz, "p/.venv/bin/python").writeText("")
        val opciones = MutableStateFlow(OpcionesPython(nivel = "strict", todoElProyecto = true))
        val ayuda = AyudaPython(canal, "p", alcance, opciones = { opciones.value })
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        assertEquals("pyright", ayuda.motor.value)
        val config = File(puente.home, "config-pyright.json")
        esperar("Pyright pidió su configuración") { config.exists() }
        val c = Json.parseToJsonElement(config.readText()).jsonArray
        assertEquals("${File(puente.raiz, "p").canonicalPath}/.venv/bin/python", c[0].jsonObject["pythonPath"]!!.jsonPrimitive.content)
        val analisis = c[0].jsonObject["analysis"]!!.jsonObject
        assertEquals("strict", analisis["typeCheckingMode"]!!.jsonPrimitive.content)
        assertEquals("workspace", analisis["diagnosticMode"]!!.jsonPrimitive.content)
        for (clave in listOf("autoImportCompletions", "autoSearchPaths", "useLibraryCodeForTypes")) {
            assertEquals(clave, true, analisis[clave]!!.jsonPrimitive.boolean)
        }
        assertEquals(true, c[1].jsonObject["disableOrganizeImports"]!!.jsonPrimitive.boolean) // eso lo hace Ruff
        // Cambiar un ajuste: Pyright vuelve a pedir la configuración y le llega la nueva.
        config.delete()
        opciones.value = OpcionesPython(nivel = "basic", todoElProyecto = false)
        ayuda.reconfigurar()
        esperar("configuración nueva") { config.exists() && config.readText().contains("basic") }
        assertTrue(config.readText().contains("openFilesOnly"))
    }

    @Test fun test_sin_pyright_se_usa_pyrefly() = runBlocking<Unit> {
        arrancar(conPyright = false)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        assertEquals("pyrefly", ayuda.motor.value)
    }

    @Test fun test_con_motor_pyrefly_elegido_no_se_usa_pyright() = runBlocking<Unit> {
        arrancar(conPyright = true)
        val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython(motor = MotorTipos.PYREFLY) })
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        assertEquals("pyrefly", ayuda.motor.value)
    }

    @Test fun test_problemas_de_todo_el_proyecto_sin_entornos() = runBlocking<Unit> {
        arrancar(conPyright = true)
        val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython(todoElProyecto = true) })
        ayuda.abrir("p/a.py", "PROYECTO = 1\n")
        esperar("problema de un archivo cerrado") { "p/otro.py" in ayuda.diagnosticos.value }
        assertEquals("en otro archivo", ayuda.diagnosticos.value.getValue("p/otro.py").single().mensaje)
        // Lo de los entornos virtuales no es del proyecto.
        assertTrue(ayuda.diagnosticos.value.keys.none { "venv" in it })
    }

    @Test fun test_solo_archivos_abiertos_si_no_se_revisa_todo() = runBlocking<Unit> {
        arrancar(conPyright = true)
        val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython(todoElProyecto = false) })
        ayuda.abrir("p/a.py", "PROYECTO = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        delay(800)
        assertFalse("p/otro.py" in ayuda.diagnosticos.value)
    }

    @Test fun test_ayuda_de_parametros() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "f(1, ")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        val f = ayuda.firma("p/a.py", 0, 5)!!
        assertEquals("f(a: int, b: str) -> None", f.etiqueta)
        assertEquals(1, f.activo)
        assertNull(ayuda.firma("p/a.txt", 0, 0))
    }

    @Test fun test_usos_renombrar_y_simbolos_del_proyecto() = runBlocking<Unit> {
        arrancar()
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        // Los usos fuera del proyecto (la librería) no se ofrecen.
        assertEquals(listOf(Ubicacion.EnProyecto("p/a.py", 0, 0), Ubicacion.EnProyecto("p/otro.py", 2, 4)), ayuda.usos("p/a.py", 0, 0))
        val cambios = ayuda.renombrar("p/a.py", 0, 0, "total")!!
        // Los entornos virtuales no se tocan, pero «build» y similares sí (puede ser código del usuario).
        assertEquals(setOf("p/a.py", "p/otro.py", "p/build/gen.py"), cambios.keys)
        assertEquals(listOf(EdicionTexto(0, 0, 0, 1, "total")), cambios.getValue("p/a.py"))
        assertEquals(listOf(EdicionTexto(2, 4, 2, 5, "total")), cambios.getValue("p/otro.py"))
        assertEquals(
            listOf(SimboloProyecto("saludar", "función", "p/otro.py", 4, 4, "modulo")),
            ayuda.simbolosProyecto("salu"),
        )
        assertNull(ayuda.renombrar("p/a.txt", 0, 0, "x"))
    }

    @Test fun test_avisa_a_pyright_de_los_archivos_que_cambiaron_en_el_disco() = runBlocking<Unit> {
        arrancar(conPyright = true)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("servidores listos") { ayuda.estado.value == EstadoAyuda.Lista }
        ayuda.archivosCambiaron(listOf("p/otro.py", "p/src/c.py", "p/notas.txt", "p/.venv/lib/x.py"))
        esperar("Pyright recibió el aviso") { registro().any { it == "pyright vigilados otro.py,c.py" } }
    }

    @Test fun test_instalar_pyright_con_pyrefly_en_marcha_se_nota_al_reintentar() = runBlocking<Unit> {
        arrancar(conPyright = false)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("Pyrefly en marcha") { ayuda.motor.value == "pyrefly" }
        // El dueño instala Pyright desde Ajustes y vuelve al proyecto.
        val prefijo = File(puente.home, "prefijo")
        File(prefijo, "uv-tools/pyright/lib/python3.13/site-packages/pyright/dist").mkdirs()
        File(prefijo, "uv-tools/pyright/lib/python3.13/site-packages/pyright/dist/langserver.index.js").writeText("//")
        File(prefijo, "bin/node").apply { writeText("#!/bin/bash\nexec python3 ${File(puente.home, "lsp_falso.py").path} pyright\n"); setExecutable(true) }
        ayuda.reintentar()
        esperar("ahora con Pyright") { ayuda.motor.value == "pyright" }
        assertEquals(EstadoAyuda.Lista, ayuda.estado.value)
    }

    @Test fun test_si_pyright_no_arranca_se_usa_pyrefly() = runBlocking<Unit> {
        arrancar(conPyright = true)
        File(puente.home, "pyright-roto").writeText("")
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("Pyrefly de respaldo") { ayuda.motor.value == "pyrefly" && ayuda.estado.value == EstadoAyuda.Lista }
    }

    @Test fun test_si_pyright_se_cae_una_y_otra_vez_se_pasa_a_pyrefly() = runBlocking<Unit> {
        arrancar(conPyright = true)
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "MORIR_PYRIGHT\n")
        try {
            kotlinx.coroutines.withTimeout(25.seconds) { while (ayuda.motor.value != "pyrefly") delay(100) }
        } catch (e: Exception) {
            throw AssertionError("motor=${ayuda.motor.value} estado=${ayuda.estado.value}")
        }
        assertEquals(EstadoAyuda.Lista, ayuda.estado.value)
    }

    @Test fun test_muchos_archivos_con_problemas_se_publican_agrupados() = runBlocking<Unit> {
        arrancar(conPyright = true)
        val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython(todoElProyecto = true) })
        var emisiones = 0
        val recolector = launch(Dispatchers.Unconfined) { ayuda.diagnosticos.collect { emisiones++ } }
        ayuda.abrir("p/a.py", "GRANDE\n")
        esperar("los 200 archivos") { ayuda.diagnosticos.value.keys.count { it.startsWith("p/m") } == 200 }
        recolector.cancel()
        // Antes se juntaba y ordenaba todo con cada aviso (200 veces, en el hilo principal).
        assertTrue("emisiones=$emisiones", emisiones < 100)
        assertEquals("problema 7", ayuda.diagnosticos.value.getValue("p/m7.py").single().mensaje)
    }

    @Test fun test_cambiar_un_ajuste_no_reinicia_si_el_preferido_no_esta_instalado() = runBlocking<Unit> {
        arrancar(conPyright = false) // solo Pyrefly y Ruff
        val ayuda = AyudaPython(canal, "p", alcance)
        ayuda.abrir("p/a.py", "x = 1\n")
        esperar("Pyrefly en marcha") { ayuda.motor.value == "pyrefly" && ayuda.estado.value == EstadoAyuda.Lista }
        ayuda.reconfigurar()
        delay(800)
        // Antes se reiniciaba todo (Pyrefly y Ruff) con cada ajuste, porque Pyright «no era» el motor en marcha.
        assertEquals(1, registro().count { it.startsWith("pyrefly abrir") })
    }

    @Test fun test_cambiar_de_motor_mientras_arranca_deja_el_elegido() = runBlocking<Unit> {
        arrancar(conPyright = true)
        File(puente.home, "pyright-lento").writeText("") // Pyright tarda 2 s en contestar a initialize
        val opciones = MutableStateFlow(OpcionesPython())
        val ayuda = AyudaPython(canal, "p", alcance, opciones = { opciones.value })
        ayuda.abrir("p/a.py", "x = 1\n")
        delay(500) // Pyright está arrancando
        opciones.value = OpcionesPython(motor = MotorTipos.PYREFLY)
        ayuda.reconfigurar()
        esperar("Pyrefly, que es el elegido") { ayuda.motor.value == "pyrefly" && ayuda.estado.value == EstadoAyuda.Lista }
        delay(2500) // y Pyright, al terminar de arrancar, no se queda como segundo motor
        assertEquals("pyrefly", ayuda.motor.value)
    }
}
