package dev.colmenide.app.espacio

import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.ErrorPuente
import dev.colmenide.app.puente.Evento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class EspacioViewModelTest {
    @get:Rule val temporal = TemporaryFolder()

    /** Canal cuyo cliente se puede cambiar, como cuando la app reconecta. */
    private class CanalCambiable : CanalPuente {
        val actual = MutableStateFlow<ClientePuente?>(null)
        override suspend fun llamar(metodo: String, params: JsonObject): JsonObject =
            (actual.value ?: throw ErrorPuente("DESCONECTADO", "sin conexión")).llamar(metodo, params)
        override val eventos: Flow<Evento> = actual.flatMapLatest { it?.eventos ?: emptyFlow() }
        override val clientes: Flow<ClientePuente> = actual.filterNotNull()
    }

    private lateinit var principal: ExecutorCoroutineDispatcher
    private lateinit var puente: PuenteDePrueba.EnMarcha
    private val canal = CanalCambiable()
    private val clientes = mutableListOf<ClientePuenteOkHttp>()
    private lateinit var borradores: Borradores

    private suspend fun conectarNuevo() {
        val c = ClientePuenteOkHttp(puente.puerto, puente.token)
        assertTrue(c.conectar())
        clientes += c
        canal.actual.value = c
    }

    @Before fun preparar() = runBlocking {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
        puente = PuenteDePrueba.arrancar()
        File(puente.raiz, "p/src").mkdirs()
        File(puente.raiz, "p/a.py").writeText("a = 1\n")
        File(puente.raiz, "p/b.py").writeText("b = 1\n")
        File(puente.raiz, "p/src/c.py").writeText("c = 1\n")
        borradores = Borradores(temporal.newFolder("borradores"))
        conectarNuevo()
    }

    @After fun terminar() {
        // Se cierran los proyectos antes de matar el puente y soltar el «Main» de la prueba: si no, lo que
        // aún corre dentro de cada ViewModel acaba despachando a un «Main» que ya no existe (y rompe la prueba siguiente).
        runBlocking { vms.forEach { v -> v.proyecto.value?.let { runCatching { v.olvidarProyecto(it) } } } }
        clientes.forEach { it.cerrar() }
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

    private val vms = mutableListOf<EspacioViewModel>()

    private fun vm(retardoGuardado: kotlin.time.Duration = 1.5.seconds) =
        EspacioViewModel(canal, borradores, retardoGuardado = retardoGuardado).also { vms += it }

    @Test fun test_abre_el_proyecto_y_sus_archivos() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        esperar("árbol cargado") { vm.arbol.value.map { it.ruta } == listOf("p/src", "p/a.py", "p/b.py") }
        vm.abrirArchivo("p/a.py")
        esperar("pestaña abierta") { vm.documentos.value["p/a.py"]?.texto == "a = 1\n" }
        assertEquals("p/a.py", vm.pestanas.value.activa)
    }

    @Test fun test_al_reconectar_se_vuelve_a_vigilar() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("documento abierto") { vm.documentos.value.containsKey("p/a.py") }
        // Se corta la conexión: la vigilancia del cliente viejo muere con él.
        clientes.last().cerrar()
        conectarNuevo()
        delay(1500) // la nueva vigilancia toma su foto inicial
        File(puente.raiz, "p/a.py").writeText("a = 2\n")
        esperar("cambio externo recargado") { vm.documentos.value["p/a.py"]?.texto == "a = 2\n" }
        File(puente.raiz, "p/nuevo.py").writeText("")
        esperar("árbol refrescado") { vm.arbol.value.any { it.ruta == "p/nuevo.py" } }
    }

    @Test fun test_ejecutar_proyecto_uv_lee_pyproject() = runBlocking<Unit> {
        File(puente.raiz, "uvp").mkdirs()
        File(puente.raiz, "uvp/pyproject.toml").writeText("[project]\nname = \"uvp\"\ndependencies = []\n")
        File(puente.raiz, "uvp/main.py").writeText("print(1)\n")
        val vm = vm()
        vm.abrirProyecto("uvp")
        esperar("árbol cargado") { vm.arbol.value.isNotEmpty() }
        assertEquals(dev.colmenide.app.ejecucion.conUv("uv run main.py"), vm.prepararEjecucion()!!.comando)
        assertEquals(dev.colmenide.app.ejecucion.conUv("uv sync"), vm.planEntornoPython()!!.comando)
    }

    @Test fun test_plan_para_instalar_un_paquete_con_uv() = runBlocking<Unit> {
        File(puente.raiz, "uvp2").mkdirs()
        File(puente.raiz, "uvp2/pyproject.toml").writeText("[project]\nname = \"uvp2\"\ndependencies = []\n")
        val vm = vm()
        vm.abrirProyecto("uvp2")
        esperar("árbol cargado") { vm.arbol.value.isNotEmpty() }
        assertEquals(dev.colmenide.app.ejecucion.conUv("uv add langchain"), vm.planInstalar("langchain")!!.comando)
        // Sin pyproject (proyecto «p» de la prueba): se crea .venv y uv pip install.
        val otro = vm()
        otro.abrirProyecto("p")
        esperar("árbol de p") { otro.arbol.value.isNotEmpty() }
        assertEquals(
            dev.colmenide.app.ejecucion.conUv("${dev.colmenide.app.ejecucion.CREAR_VENV} && uv pip install langchain"),
            otro.planInstalar("langchain")!!.comando,
        )
    }

    @Test fun test_entorno_python_en_proyecto_sin_python_avisa() = runBlocking<Unit> {
        File(puente.raiz, "web").mkdirs()
        File(puente.raiz, "web/index.html").writeText("<p>hola</p>\n")
        val vm = vm()
        vm.abrirProyecto("web")
        esperar("árbol cargado") { vm.arbol.value.isNotEmpty() }
        org.junit.Assert.assertNull(vm.planEntornoPython())
        org.junit.Assert.assertTrue(vm.aviso.value.orEmpty().contains("Python"))
    }

    @Test fun test_cambiar_de_pestana_guarda_la_anterior() = runBlocking<Unit> {
        val vm = vm(retardoGuardado = 60.seconds)
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("a.py abierto") { vm.documentos.value.containsKey("p/a.py") }
        vm.editar("p/a.py", "a = 99\n")
        vm.abrirArchivo("p/b.py")
        esperar("a.py guardado al cambiar") { File(puente.raiz, "p/a.py").readText() == "a = 99\n" }
        assertEquals("p/b.py", vm.pestanas.value.activa)
    }

    @Test fun test_borrar_carpeta_cierra_sus_pestanas_y_borradores() = runBlocking<Unit> {
        val vm = vm(retardoGuardado = 60.seconds)
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/src/c.py")
        esperar("c.py abierto") { vm.documentos.value.containsKey("p/src/c.py") }
        vm.editar("p/src/c.py", "c = 2\n")
        esperar("borrador escrito") { borradores.leer("p/src/c.py") != null }
        vm.borrar("p/src")
        esperar("pestaña cerrada") { vm.pestanas.value.abiertas.isEmpty() }
        assertFalse(File(puente.raiz, "p/src").exists())
        assertNull(borradores.leer("p/src/c.py"))
        assertFalse(vm.documentos.value.containsKey("p/src/c.py"))
    }

    @Test fun test_crear_y_renombrar_archivo() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        esperar("árbol cargado") { vm.arbol.value.isNotEmpty() }
        vm.crear("p/src", "nuevo.py", carpeta = false)
        esperar("nuevo abierto") { vm.pestanas.value.activa == "p/src/nuevo.py" }
        assertTrue(vm.arbol.value.any { it.ruta == "p/src/nuevo.py" })
        vm.renombrar("p/src/nuevo.py", "otro.py")
        esperar("renombrado") { vm.pestanas.value.activa == "p/src/otro.py" }
        assertTrue(File(puente.raiz, "p/src/otro.py").exists())
        assertTrue(vm.documentos.value.containsKey("p/src/otro.py"))
    }

    @Test fun test_nuevo_archivo_no_vacia_uno_existente() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        esperar("árbol cargado") { vm.arbol.value.isNotEmpty() }
        vm.crear("p", "a.py", carpeta = false)
        esperar("aviso") { vm.aviso.value != null }
        assertEquals("a = 1\n", File(puente.raiz, "p/a.py").readText())
        assertTrue(vm.aviso.value!!.contains("Ya existe"))
        // Tampoco en una carpeta contraída (el explorador no conoce sus archivos).
        vm.descartarAviso()
        vm.crear("p/src", "c.py", carpeta = false)
        esperar("aviso en src") { vm.aviso.value != null }
        assertEquals("c = 1\n", File(puente.raiz, "p/src/c.py").readText())
    }

    @Test fun test_reemplazar_guarda_antes_y_recarga_abiertos() = runBlocking<Unit> {
        val vm = vm(retardoGuardado = 60.seconds)
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("a.py abierto") { vm.documentos.value.containsKey("p/a.py") }
        vm.editar("p/a.py", "a = 1  # mío\n") // sin guardar todavía
        assertEquals(3, vm.reemplazarEnProyecto("1", "7", dev.colmenide.app.archivos.OpcionesBusqueda()).getOrThrow())
        assertEquals("a = 7  # mío\n", File(puente.raiz, "p/a.py").readText())
        assertEquals("b = 7\n", File(puente.raiz, "p/b.py").readText())
        val doc = vm.documentos.value.getValue("p/a.py")
        assertEquals("a = 7  # mío\n", doc.texto)
        assertFalse(doc.sucio)
        assertFalse(doc.conflicto)
    }

    @Test fun test_buscar_e_indice_del_proyecto() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        val b = vm.buscarEnProyecto("= 1", dev.colmenide.app.archivos.OpcionesBusqueda()).getOrThrow()
        assertEquals(listOf("p/a.py", "p/b.py", "p/src/c.py"), b.resultados.map { it.ruta })
        assertEquals(listOf("p/a.py", "p/b.py", "p/src/c.py"), vm.indiceProyecto().archivos)
        // El error vuelve a quien buscó (el diálogo lo muestra), no al aviso de detrás.
        val error = vm.buscarEnProyecto("(", dev.colmenide.app.archivos.OpcionesBusqueda(regex = true)).exceptionOrNull()
        assertTrue(error!!.message!!.contains("expresión regular"))
        assertNull(vm.aviso.value)
        assertTrue(vm.reemplazarEnProyecto("(a)", "\\2", dev.colmenide.app.archivos.OpcionesBusqueda(regex = true)).isFailure)
    }

    @Test fun test_aplicar_cambios_a_archivos_cerrados() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        val e = { n: String -> listOf(dev.colmenide.app.lsp.EdicionTexto(0, 0, 0, 1, n)) }
        val r = vm.aplicarCambiosProyecto(
            mapOf("p/a.py" to e("z"), "p/b.py" to e("y"), "p/src/c.py" to e("w")),
            abierto = { it == "p/a.py" },
        )
        assertEquals(2, r.getOrThrow())
        assertEquals("a = 1\n", File(puente.raiz, "p/a.py").readText()) // la abierta la cambia el editor, no el disco
        assertEquals("y = 1\n", File(puente.raiz, "p/b.py").readText())
        assertEquals("w = 1\n", File(puente.raiz, "p/src/c.py").readText())
        assertTrue(vm.aplicarCambiosProyecto(mapOf("p/nada.py" to e("q")), abierto = { false }).isFailure)
    }

    @Test fun test_cambios_en_un_documento_abierto_sin_editor_van_al_documento_y_no_al_disco() = runBlocking<Unit> {
        val vm = vm(retardoGuardado = 60.seconds)
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("a.py abierto") { vm.documentos.value.containsKey("p/a.py") }
        vm.editar("p/a.py", "a = 1  # borrador\n") // cambios sin guardar de una pestaña que no se ha visto (sin editor)
        val r = vm.aplicarCambiosProyecto(mapOf("p/a.py" to listOf(dev.colmenide.app.lsp.EdicionTexto(0, 0, 0, 1, "z"))), abierto = { false })
        assertEquals(1, r.getOrThrow())
        assertEquals("z = 1  # borrador\n", vm.documentos.value.getValue("p/a.py").texto)
        assertEquals("a = 1\n", File(puente.raiz, "p/a.py").readText()) // el disco no se toca
    }

    @Test fun test_existe_archivo() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        assertTrue(vm.existeArchivo("p/src/c.py"))
        assertFalse(vm.existeArchivo("p/src"))
        assertFalse(vm.existeArchivo("p/nada.py"))
        assertFalse(vm.existeArchivo("p/nada/x.py"))
    }

    @Test fun test_cambio_mientras_no_hay_conexion_se_recarga() = runBlocking<Unit> {
        val vm = vm()
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("documento abierto") { vm.documentos.value.containsKey("p/a.py") }
        clientes.last().cerrar()
        File(puente.raiz, "p/a.py").writeText("a = 3\n") // p. ej. git pull mientras la app estaba cortada
        conectarNuevo()
        esperar("recargado al reconectar") { vm.documentos.value["p/a.py"]?.texto == "a = 3\n" }
    }

    @Test fun test_borradores_del_proyecto_se_reabren() = runBlocking<Unit> {
        val base = File(puente.raiz, "p/b.py").let { java.nio.file.Files.getLastModifiedTime(it.toPath()) }
        val modificado = base.to(java.util.concurrent.TimeUnit.NANOSECONDS)
        borradores.guardar(Borrador("p/b.py", modificado, "b = 99\n"))
        borradores.guardar(Borrador("otro/x.py", 1L, "no es de p"))
        val vm = vm()
        vm.abrirProyecto("p")
        esperar("borrador reabierto") { vm.documentos.value["p/b.py"]?.recuperado == true }
        assertEquals("b = 99\n", vm.documentos.value["p/b.py"]?.texto)
        assertTrue(vm.pestanas.value.abiertas.contains("p/b.py"))
        assertFalse(vm.pestanas.value.abiertas.contains("otro/x.py"))
    }

    @Test fun test_olvidar_proyecto_espera_los_guardados() = runBlocking<Unit> {
        val vm = vm(retardoGuardado = 60.seconds)
        vm.abrirProyecto("p")
        vm.abrirArchivo("p/a.py")
        esperar("a.py abierto") { vm.documentos.value.containsKey("p/a.py") }
        vm.editar("p/a.py", "a = 5\n")
        withContext(Dispatchers.Main) { vm.olvidarProyecto("p") }
        assertEquals("a = 5\n", File(puente.raiz, "p/a.py").readText())
        assertNull(vm.proyecto.value)
    }
}
