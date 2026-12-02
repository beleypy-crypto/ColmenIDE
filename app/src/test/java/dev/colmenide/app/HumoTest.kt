package dev.colmenide.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import dev.colmenide.app.ajustes.PantallaAjustes
import dev.colmenide.app.espacio.Borradores
import dev.colmenide.app.espacio.EspacioViewModel
import dev.colmenide.app.espacio.PantallaEspacio
import dev.colmenide.app.git.GitViewModel
import dev.colmenide.app.git.PantallaGit
import dev.colmenide.app.lenguajes.LenguajesViewModel
import dev.colmenide.app.lenguajes.PantallaLenguajes
import dev.colmenide.app.proyectos.InicioViewModel
import dev.colmenide.app.proyectos.PantallaInicio
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuente
import dev.colmenide.app.puente.EstadoConexion
import dev.colmenide.app.puente.Evento
import dev.colmenide.app.puente.PuenteViewModel
import dev.colmenide.app.terminal.TerminalesViewModel
import dev.colmenide.app.ui.Tema
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode
import java.util.Base64

/** Dibuja las pantallas principales con datos falsos: ninguna debe cerrar la app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class HumoTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temporal = TemporaryFolder()

    private object ClienteMudo : ClientePuente {
        override val estado: StateFlow<EstadoConexion> = MutableStateFlow(EstadoConexion.Conectado)
        override val eventos = MutableSharedFlow<Evento>()
        override suspend fun conectar() = true
        override suspend fun llamar(metodo: String, params: JsonObject) = JsonObject(emptyMap())
        override fun cerrar() = Unit
    }

    /** Un puente en memoria con un proyecto «demo», un repositorio con cambios y una terminal. */
    private object CanalFalso : CanalPuente {
        private fun j(texto: String) = Json.parseToJsonElement(texto).jsonObject
        private val historial = Base64.getEncoder().encodeToString("~/proyectos/demo \$ ".toByteArray())

        override suspend fun llamar(metodo: String, params: JsonObject): JsonObject = when (metodo) {
            "archivos.listar" -> when (params["ruta"]?.jsonPrimitive?.content) {
                "" -> j("""{"entradas":[{"nombre":"demo","tipo":"carpeta","tamano":0,"modificado":1}]}""")
                "demo" -> j("""{"entradas":[{"nombre":"src","tipo":"carpeta","tamano":0,"modificado":1},{"nombre":"main.py","tipo":"archivo","tamano":20,"modificado":1}]}""")
                else -> j("""{"entradas":[]}""")
            }
            "archivos.leer" -> j("""{"contenido":"def hola():\n    print(\"¡Hola desde ColmenIDE!\")\n","codificacion":"utf-8","modificado":1}""")
            "archivos.escribir" -> j("""{"modificado":2}""")
            "archivos.vigilar" -> j("""{"vigilancia_id":"v1"}""")
            "archivos.indice" -> j("""{"archivos":["demo/main.py","demo/src/util.py"],"truncado":false}""")
            "archivos.buscar" -> if (params["texto"]?.jsonPrimitive?.content == "\\p{L}") {
                throw dev.colmenide.app.puente.ErrorPuente("PARAMS_INVALIDOS", "La expresión regular no es válida. Se usa la sintaxis de Python.")
            } else j("""{"resultados":[{"ruta":"demo/main.py","linea":1,"columna":4,"largo":5,"texto":"    print(\"hola\")"}],"truncado":false}""")
            "git.estado" -> j("""{"rama":"main","commit":"abc","upstream":null,"adelante":0,"atras":0,"cambios":[{"ruta":"main.py","original":null,"indice":".","arbol":"M","conflicto":false,"sin_seguimiento":false}]}""")
            "git.ramas" -> j("""{"ramas":[{"nombre":"main","actual":true}]}""")
            "sesiones.listar" -> j("""{"sesiones":[{"sesion_id":"s1","tipo":"terminal","comando":null,"cwd":"demo","viva":true,"codigo_salida":null,"creada":1,"urls":[]}]}""")
            "sesiones.abrir" -> j("""{"sesion_id":"s9"}""")
            "sesiones.adjuntar" -> j("""{"historial_b64":"$historial","viva":true,"codigo_salida":null,"urls":[]}""")
            "paquetes.diagnostico" -> j("""{"comprobaciones":[
                {"id":"node","nombre":"Node","ok":true,"detalle":"v24.1.0"},
                {"id":"uv","nombre":"uv","ok":true,"detalle":"uv 0.9.0"},
                {"id":"pyright","nombre":"Pyright","ok":false,"detalle":"No está instalado: uv tool install pyright"},
                {"id":"ruff","nombre":"Ruff","ok":true,"detalle":"ruff 0.17.6"},
                {"id":"pyrefly","nombre":"Pyrefly","ok":false,"detalle":"No está instalado: pkg install pyrefly"}]}""")
            "paquetes.catalogo" -> j(
                """{"lenguajes":[
                {"id":"python","paquetes":["python"],"instalado":true,"version":"3.14.10","tamano_kib":102400,"complementos":[
                  {"id":"pyright","instalado":false,"version":null},{"id":"ruff","instalado":true,"version":"0.17.6"},{"id":"pyrefly","instalado":false,"version":null}]},
                {"id":"javascript","paquetes":["nodejs-lts"],"instalado":false,"version":null,"tamano_kib":0},
                {"id":"java","paquetes":["openjdk-21","maven","gradle"],"instalado":false,"version":null,"tamano_kib":0},
                {"id":"cpp","paquetes":["clang","cmake","make"],"instalado":false,"version":null,"tamano_kib":0},
                {"id":"rust","paquetes":["rust"],"instalado":false,"version":null,"tamano_kib":0}]}""",
            )
            // Un Pyrefly/Ruff en memoria: contesta initialize y marca un error al abrir un .py.
            "lsp.iniciar" -> j("""{"lsp_id":"${params["servidor"]!!.jsonPrimitive.content}","ruta":"/r/demo"}""")
            "lsp.enviar" -> {
                val id = params["lsp_id"]!!.jsonPrimitive.content
                val m = params["mensaje"]!!.jsonObject
                when (m["method"]?.jsonPrimitive?.content) {
                    "initialize" -> lspEventos.tryEmit(Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","id":${m["id"]},"result":{"capabilities":{}}}}""")))
                    "textDocument/didOpen" -> if (id != "ruff") lspEventos.tryEmit(
                        Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","method":"textDocument/publishDiagnostics","params":{"uri":"file:///r/demo/main.py","diagnostics":[{"range":{"start":{"line":1,"character":4},"end":{"line":1,"character":9}},"severity":1,"source":"Pyright","message":"«print» falla aquí"},{"range":{"start":{"line":0,"character":7},"end":{"line":0,"character":16}},"severity":1,"source":"Pyright","code":"missing-import","message":"Cannot find module `langchain`\n  Looked in these locations"}]}}}""")),
                    )
                    "textDocument/hover" -> lspEventos.tryEmit(
                        Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","id":${m["id"]},"result":{"contents":{"kind":"markdown","value":"```python\n(function) print: int\n```\n---\nEscribe en pantalla"}}}}""")),
                    )
                    "textDocument/definition" -> lspEventos.tryEmit(
                        Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","id":${m["id"]},"result":[{"uri":"file:///usr/lib/python3/builtins.py","range":{"start":{"line":41,"character":0},"end":{"line":41,"character":5}}}]}}""")),
                    )
                    "workspace/symbol" -> lspEventos.tryEmit(
                        Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","id":${m["id"]},"result":[{"name":"saludar","kind":12,"containerName":"otro","location":{"uri":"file:///r/demo/otro.py","range":{"start":{"line":4,"character":4},"end":{"line":4,"character":11}}}}]}}""")),
                    )
                    "textDocument/references" -> lspEventos.tryEmit(
                        Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","id":${m["id"]},"result":[{"uri":"file:///r/demo/main.py","range":{"start":{"line":0,"character":4},"end":{"line":0,"character":8}}},{"uri":"file:///r/demo/otro.py","range":{"start":{"line":2,"character":0},"end":{"line":2,"character":4}}}]}}""")),
                    )
                    "textDocument/documentSymbol" -> lspEventos.tryEmit(
                        Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","id":${m["id"]},"result":[{"name":"hola","kind":12,"range":{"start":{"line":0,"character":0},"end":{"line":1,"character":9}},"selectionRange":{"start":{"line":0,"character":4},"end":{"line":0,"character":8}}}]}}""")),
                    )
                    "textDocument/codeAction" -> lspEventos.tryEmit(
                        Evento("lsp.mensaje", j("""{"lsp_id":"$id","mensaje":{"jsonrpc":"2.0","id":${m["id"]},"result":[{"title":"Arreglo de prueba","kind":"quickfix","edit":{"changes":{"file:///r/demo/main.py":[{"range":{"start":{"line":0,"character":0},"end":{"line":0,"character":0}},"newText":"# arreglado\n"}]}}}]}}""")),
                    )
                }
                JsonObject(emptyMap())
            }
            else -> JsonObject(emptyMap())
        }

        val lspEventos = MutableSharedFlow<Evento>(extraBufferCapacity = 64)
        override val eventos: Flow<Evento> = lspEventos
        override val clientes: Flow<ClientePuente> = flowOf(ClienteMudo)
    }

    private val app get() = RuntimeEnvironment.getApplication() as Aplicacion
    private val puente by lazy { PuenteViewModel(app) }
    private val terminales by lazy { TerminalesViewModel(CanalFalso) }

    private fun dibujar(oscuro: Boolean, contenido: @Composable () -> Unit) {
        compose.setContent { Tema(oscuro) { androidx.compose.material3.Surface { contenido() } } }
        compose.waitForIdle()
    }

    @Test fun inicio_avisa_de_una_version_nueva() {
        val vm = InicioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        val v = dev.colmenide.app.comunidad.VersionPublicada("2.1.0", "https://p", "https://p/ColmenIDE-2.1.0.apk")
        var descargada: String? = null
        var ahoraNo = false
        var novedad by androidx.compose.runtime.mutableStateOf<dev.colmenide.app.comunidad.VersionPublicada?>(v)
        dibujar(oscuro = true) {
            PantallaInicio(vm, puente, alAbrir = {}, alPuente = {}, novedad = novedad, alDescargarNovedad = { descargada = it.apk }, alAhoraNo = { ahoraNo = true; novedad = null })
        }
        compose.onNodeWithText("Hay una versión nueva: 2.1.0").assertExists()
        compose.onNodeWithText("Descargar").performClick()
        org.junit.Assert.assertEquals("https://p/ColmenIDE-2.1.0.apk", descargada)
        compose.onNodeWithText("Ahora no").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertTrue(ahoraNo)
        compose.onAllNodesWithText("Hay una versión nueva: 2.1.0").assertCountEquals(0)
    }

    @Test fun reportar_un_fallo_muestra_el_informe_sin_secretos() {
        var abierta: String? = null
        dibujar(oscuro = true) {
            PantallaAjustes(
                Ajustes(AlmacenMemoria()), puente, credenciales = { null }, alGuardarCredenciales = {},
                alLenguajes = {}, alPuente = {}, alRepetirConfiguracion = {}, alAtras = {},
                alAbrirWeb = { abierta = it },
                datosInforme = { p ->
                    dev.colmenide.app.comunidad.DatosInforme("TECNO", "LH8n", "14", 34, "2.0.0", p, "10:00 algo falló\ntoken ghp_abcdefghijklmnopqrstuvwxyz0123")
                },
            )
        }
        compose.onNodeWithText("Reportar un fallo").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("TECNO LH8n", substring = true).assertExists()
        compose.onAllNodesWithText("ghp_abcdef", substring = true).assertCountEquals(0)
        compose.onNodeWithText("Abrir GitHub").performClick()
        org.junit.Assert.assertTrue(abierta.orEmpty(), abierta.orEmpty().startsWith("https://github.com/beleypy-crypto/ColmenIDE/issues/new?"))
    }

    @Test fun inicio_oscuro_y_claro() {
        val vm = InicioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        var oscuro = androidx.compose.runtime.mutableStateOf(true)
        compose.setContent { Tema(oscuro.value) { androidx.compose.material3.Surface { PantallaInicio(vm, puente, alAbrir = {}, alPuente = {}) } } }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("demo").fetchSemanticsNodes().isNotEmpty() }
        oscuro.value = false
        compose.waitForIdle()
        compose.onNodeWithText("Nuevo proyecto").assertExists()
    }

    @Test fun espacio_con_archivo_y_terminal() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("main.py").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Terminal").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Terminal 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Panel a pantalla completa").performClick()
        compose.waitForIdle()
    }

    @Test fun espacio_abre_y_cierra_colmenagent() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        // ColmenAgent es una pestaña del panel de abajo, hermana de la terminal.
        compose.onNodeWithContentDescription("ColmenAgent").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Conecta un proveedor de IA").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Solo lee: no cambia tus archivos").assertExists()
        compose.onNodeWithContentDescription("Cerrar ColmenAgent").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Conecta un proveedor de IA").assertCountEquals(0)
    }

    @Test fun problemas_de_python() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        try {
            val limite = System.currentTimeMillis() + 5_000
            while (vm.ayuda.value?.diagnosticos?.value.orEmpty().isEmpty()) {
                check(System.currentTimeMillis() < limite)
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
        } catch (e: Throwable) {
            throw AssertionError("aviso=${vm.aviso.value} proyecto=${vm.proyecto.value} pestanas=${vm.pestanas.value.abiertas} estado=${vm.ayuda.value?.estado?.value} docs=${vm.documentos.value.keys} diags=${vm.ayuda.value?.diagnosticos?.value}")
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Problemas: 2").performClick()
        compose.onNodeWithContentDescription("Panel a pantalla completa").performClick() // la pantalla de la prueba es pequeña
        compose.waitForIdle()
        compose.onNodeWithText("Línea 2: «print» falla aquí", substring = true).assertExists()
        compose.onNodeWithText("Línea 2: «print» falla aquí", substring = true).performClick()
        // El detalle: mensaje completo y los arreglos del servidor.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Arreglo de prueba", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Ir a la línea").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Ir a la línea").assertCountEquals(0)
    }

    @Test fun problemas_de_todo_el_proyecto() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        val limite = System.currentTimeMillis() + 5_000
        while (vm.ayuda.value?.diagnosticos?.value.orEmpty().isEmpty()) {
            check(System.currentTimeMillis() < limite)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Problemas: 2").performClick()
        compose.onNodeWithContentDescription("Panel a pantalla completa").performClick()
        compose.onNodeWithText("Todo el proyecto (2)").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("main.py (2)").assertExists() // agrupado por archivo
        compose.onNodeWithText("Línea 2: «print» falla aquí", substring = true).assertExists()
    }

    @Test fun informacion_y_definicion_desde_el_menu() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        val limite = System.currentTimeMillis() + 5_000
        while (vm.ayuda.value?.estado?.value != dev.colmenide.app.lsp.EstadoAyuda.Lista) {
            check(System.currentTimeMillis() < limite)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Información del símbolo").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Escribe en pantalla", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("(function) print: int", substring = true).assertExists()
        compose.onNodeWithText("Cerrar").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Ir a la definición", substring = true).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("fuera del proyecto", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("builtins.py", substring = true).assertExists()
    }

    @Test fun un_paquete_que_falta_se_instala_con_uv() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        val limite = System.currentTimeMillis() + 5_000
        while (vm.ayuda.value?.diagnosticos?.value.orEmpty().isEmpty()) {
            check(System.currentTimeMillis() < limite)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Problemas: 2").performClick()
        compose.onNodeWithText("Cannot find module `langchain`", substring = true).performClick()
        compose.onNodeWithText("Falta el paquete «langchain»").assertExists()
        compose.onNodeWithText("langchain").assertExists() // el nombre propuesto en el campo
        compose.onNodeWithText("Instalar con uv").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Falta el paquete «langchain»").assertCountEquals(0)
    }

    @Test fun abrir_por_nombre_buscar_en_el_proyecto_y_funciones() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        compose.waitUntil(5_000) { vm.proyecto.value == "demo" }
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Abrir archivo por nombre", substring = true).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("util.py").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Nombre del archivo").performTextInput("mai")
        compose.waitForIdle()
        org.junit.Assert.assertTrue(compose.onAllNodesWithText("util.py").fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithText("main.py").filter(hasAnyAncestor(isDialog())).assertCountEquals(1)
        compose.onNodeWithText("mai").performImeAction() // Intro abre el primero de la lista
        try {
            val limite0 = System.currentTimeMillis() + 5_000
            while (vm.pestanas.value.activa != "demo/main.py") {
                check(System.currentTimeMillis() < limite0)
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
        } catch (e: Throwable) {
            throw AssertionError("pestanas=${vm.pestanas.value} aviso=${vm.aviso.value} dialogo=${compose.onAllNodes(isDialog()).fetchSemanticsNodes().size}")
        }

        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Buscar en el proyecto", substring = true).performClick()
        compose.onNodeWithText("Buscar").performTextInput("print")
                // Un error que solo ve el puente (sintaxis de Python) sale dentro del diálogo.
        compose.onNodeWithText("print").performTextClearance()
        compose.onNodeWithContentDescription("Expresión regular").performClick()
        compose.onNodeWithText("Buscar").performTextInput("\\p{L}")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("La expresión regular no es válida", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Expresión regular").performClick()
        compose.onNodeWithText("\\p{L}").performTextClearance()
        compose.onNodeWithText("Buscar").performTextInput("print")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("1 resultado en 1 archivo.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("print(\"hola\")", substring = true).performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("Buscar en el proyecto").assertCountEquals(0)

        val limite = System.currentTimeMillis() + 5_000
        while (vm.ayuda.value?.estado?.value != dev.colmenide.app.lsp.EstadoAyuda.Lista) {
            check(System.currentTimeMillis() < limite)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Funciones y clases", substring = true).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("función · línea 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("hola").filter(hasAnyAncestor(isDialog())).onFirst().performClick() // la miga de pan también dice «hola»
        compose.waitForIdle()
        compose.onAllNodesWithText("función · línea 1").assertCountEquals(0)
    }

    @Test fun atajos_del_teclado_fisico() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        val receptor = checkNotNull(dev.colmenide.app.teclas.ReceptorAtajos.receptor) { "la pantalla no registró los atajos" }
        compose.runOnIdle { org.junit.Assert.assertTrue(receptor(dev.colmenide.app.teclas.AtajoGlobal.ABRIR_RAPIDO)) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Abrir archivo").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Cerrar").performClick()
        compose.runOnIdle { receptor(dev.colmenide.app.teclas.AtajoGlobal.TERMINAL) }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(dev.colmenide.app.espacio.Panel.MITAD, vm.panel.value)
        // Sin pestañas no hay a cuál pasar: el atajo no se atiende y la tecla sigue su camino.
        compose.runOnIdle { org.junit.Assert.assertFalse(receptor(dev.colmenide.app.teclas.AtajoGlobal.SIGUIENTE_PESTANA)) }
    }

    @Test fun barra_de_estado_y_migas_de_pan() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Ln 1, Col 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Python").assertExists() // lenguaje en la barra de estado
        compose.onNodeWithText("UTF-8").assertExists()
        compose.onNodeWithText("⊗", substring = true).assertExists()
        // Migas: proyecto › archivo › función (el cursor está en la línea 1 de «def hola»).
        compose.waitUntil(5_000) { compose.onAllNodesWithText("hola").fetchSemanticsNodes().isNotEmpty() }
        org.junit.Assert.assertTrue(compose.onAllNodesWithText("demo").fetchSemanticsNodes().isNotEmpty()) // la miga del proyecto
    }

    @Test fun usos_y_simbolos_del_proyecto() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        val limite = System.currentTimeMillis() + 5_000
        while (vm.ayuda.value?.estado?.value != dev.colmenide.app.lsp.EstadoAyuda.Lista) {
            check(System.currentTimeMillis() < limite)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        val receptor = checkNotNull(dev.colmenide.app.teclas.ReceptorAtajos.receptor)
        compose.runOnIdle { org.junit.Assert.assertTrue(receptor(dev.colmenide.app.teclas.AtajoGlobal.SIMBOLOS_PROYECTO)) }
        try {
            compose.waitUntil(5_000) { compose.onAllNodesWithText("función · otro.py:5", substring = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            throw AssertionError("ayuda=${vm.ayuda.value?.estado?.value} motor=${vm.ayuda.value?.motor?.value} " + compose.onAllNodes(androidx.compose.ui.test.isDialog()).fetchSemanticsNodes().size + " " +
                compose.onRoot().printToString().take(1500))
        }
        compose.onNodeWithText("saludar").performClick()
        val limite2 = System.currentTimeMillis() + 5_000
        while (vm.pestanas.value.activa != "demo/otro.py") {
            check(System.currentTimeMillis() < limite2) { "pestanas=${vm.pestanas.value} aviso=${vm.aviso.value}" }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        compose.waitForIdle()
        // Usos del símbolo: lista de sitios en el proyecto.
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Más opciones").performClick()
        compose.onNodeWithText("Buscar usos", substring = true).performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Usos de", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("2 usos en 2 archivos.").assertExists()
    }

    @Test fun la_x_cierra_el_panel_de_terminal() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        compose.onNodeWithContentDescription("Terminal").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Terminal 1").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Cerrar el panel de la terminal").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(dev.colmenide.app.espacio.Panel.OCULTO, vm.panel.value)
        compose.onNodeWithContentDescription("Terminal").assertExists() // la pestaña sigue para volver a abrirla
        org.junit.Assert.assertTrue(compose.onAllNodesWithText("Terminal 1").fetchSemanticsNodes().isEmpty())
    }

    @Test fun git_con_cambios() {
        val vm = GitViewModel(CanalFalso) { null }
        dibujar(oscuro = false) {
            PantallaGit(vm, terminales, "demo", credenciales = { null }, alGuardarCredenciales = {}, alAbrirArchivo = {}, alAtras = {})
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Rama: main").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("main.py").assertExists()
    }

    @Test fun lenguajes_y_ajustes() {
        val vm = LenguajesViewModel(CanalFalso)
        dibujar(oscuro = true) { PantallaLenguajes(vm, terminales, alAtras = {}) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Rust").fetchSemanticsNodes().isNotEmpty() }
        // La lista solo tiene lenguajes; Python › abre el lenguaje con sus complementos.
        compose.onAllNodesWithText("Pyright").assertCountEquals(0)
        compose.onNodeWithText("Python").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Lo usa ColmenIDE").assertExists()
        compose.onNodeWithText("Complementos").assertExists()
        compose.onNodeWithText("Pyright").assertExists()
        compose.onNodeWithText("Instalado · 0.17.6", substring = true).assertExists() // Ruff
        compose.onNodeWithContentDescription("Volver a los lenguajes").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Rust").assertExists()
    }

    @Test fun ajustes() {
        dibujar(oscuro = false) {
            PantallaAjustes(
                Ajustes(AlmacenMemoria()), puente, credenciales = { null }, alGuardarCredenciales = {},
                alLenguajes = {}, alPuente = {}, alRepetirConfiguracion = {}, alAtras = {},
            )
        }
        compose.onNodeWithText("Apariencia").assertExists()
    }

    @Test fun comprobar_la_instalacion_de_python() {
        val ajustes = Ajustes(AlmacenMemoria())
        dibujar(oscuro = true) {
            PantallaAjustes(
                ajustes, puente, credenciales = { null }, alGuardarCredenciales = {},
                alLenguajes = {}, alPuente = {}, alRepetirConfiguracion = {}, alAtras = {},
                canal = CanalFalso,
            )
        }
        compose.onNodeWithText("Comprobar la instalación").performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("v24.1.0", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Instalación de Python").assertExists()
        compose.onNodeWithText("No está instalado: uv tool install pyright").assertExists()
        compose.onNodeWithText("Copiar informe").assertExists()
    }

    @Test fun la_terminal_tiene_letra_tamano_y_cursor_propios() {
        val ajustes = Ajustes(AlmacenMemoria())
        dibujar(oscuro = true) {
            PantallaAjustes(
                ajustes, puente, credenciales = { null }, alGuardarCredenciales = {},
                alLenguajes = {}, alPuente = {}, alRepetirConfiguracion = {}, alAtras = {},
            )
        }
        compose.onNodeWithText("Terminal").assertExists()
        compose.onNodeWithContentDescription("Vista previa de la terminal").assertExists()
        // La fila de letras se desplaza en horizontal: se pulsa por su acción (como TalkBack), no por coordenadas.
        compose.onNodeWithText("Cascadia Code").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onNodeWithText("▁ Subrayado").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onNodeWithText("Cursor que parpadea").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        val t = ajustes.terminal.value
        org.junit.Assert.assertEquals(dev.colmenide.app.FuenteCodigo.CASCADIA_CODE, t.fuente)
        org.junit.Assert.assertEquals(dev.colmenide.app.EstiloCursor.SUBRAYADO, t.cursor)
        org.junit.Assert.assertEquals(false, t.parpadeo)
        // El editor no cambia de letra por esto.
        org.junit.Assert.assertEquals(dev.colmenide.app.FuenteCodigo.SISTEMA, ajustes.fuente.value)
    }

    @Test fun ajustes_por_grupos_y_buscador() {
        dibujar(oscuro = true) {
            PantallaAjustes(
                Ajustes(AlmacenMemoria()), puente, credenciales = { null }, alGuardarCredenciales = {},
                alLenguajes = {}, alPuente = {}, alRepetirConfiguracion = {}, alAtras = {},
            )
        }
        compose.onNodeWithText("PERSONALIZAR").assertExists()
        compose.onNodeWithText("Buscar en los ajustes").performTextInput("cursor")
        compose.waitForIdle()
        compose.onNodeWithText("Terminal").assertExists()
        compose.onAllNodesWithText("Apariencia").assertCountEquals(0)
        compose.onAllNodesWithText("PROGRAMAR").assertCountEquals(0) // un grupo sin coincidencias no sale
    }

    @Test fun elegir_un_tema_cambia_el_ajuste() {
        val ajustes = Ajustes(AlmacenMemoria())
        dibujar(oscuro = true) {
            PantallaAjustes(
                ajustes, puente, credenciales = { null }, alGuardarCredenciales = {},
                alLenguajes = {}, alPuente = {}, alRepetirConfiguracion = {}, alAtras = {},
            )
        }
        compose.onNodeWithText("Apariencia").assertExists()
        compose.onNodeWithContentDescription("Tema Monokai").performScrollTo().performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals("monokai", ajustes.temaOscuro.value)
        org.junit.Assert.assertEquals(dev.colmenide.app.ui.TEMA_CLARO_POR_DEFECTO, ajustes.temaClaro.value)
    }

    @Test fun configuracion_puente_y_vista_previa() {
        val configuracion = dev.colmenide.app.configuracion.ConfiguracionViewModel(app)
        dibujar(oscuro = true) { dev.colmenide.app.configuracion.PantallaConfiguracion(configuracion) }
        compose.onNodeWithText("Configuración de ColmenIDE").assertExists()
    }

    @Test fun el_paso_del_tema_cambia_los_colores_al_tocar_y_termina_la_configuracion() {
        // Termux «instalado» y con permiso para el gestor de paquetes de Robolectric.
        org.robolectric.Shadows.shadowOf(app.packageManager).installPackage(
            android.content.pm.PackageInfo().apply { packageName = "com.termux" },
        )
        org.robolectric.Shadows.shadowOf(app).grantPermissions("com.termux.permission.RUN_COMMAND")
        app.preferencias.migracionTema = true
        app.preferencias.pasosHechos = dev.colmenide.app.configuracion.Paso.entries
            .filter { it != dev.colmenide.app.configuracion.Paso.TEMA && it != dev.colmenide.app.configuracion.Paso.LISTO }.map { it.name }.toSet()
        val configuracion = dev.colmenide.app.configuracion.ConfiguracionViewModel(app)
        org.junit.Assert.assertEquals(dev.colmenide.app.configuracion.Paso.TEMA, configuracion.ui.value.paso)
        dibujar(oscuro = true) { dev.colmenide.app.configuracion.PantallaConfiguracion(configuracion) }
        compose.onNodeWithText("Elige tu tema").assertExists()
        compose.onNodeWithText("Paso 10 de 10").assertExists()
        compose.onNodeWithContentDescription("Tema Dracula").performScrollTo().performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals("dracula", app.ajustes.temaOscuro.value)
        compose.onNodeWithText("Empezar a programar").performScrollTo().performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(dev.colmenide.app.configuracion.Paso.LISTO, configuracion.ui.value.paso)
    }

    @Test fun pantalla_puente() {
        dibujar(oscuro = false) { dev.colmenide.app.puente.PantallaPuente(puente, alRepetirConfiguracion = {}, alAtras = {}) }
        compose.onNodeWithText("Probar").assertExists()
    }

    @Test fun vista_previa() {
        dibujar(oscuro = true) { dev.colmenide.app.vista.PantallaVistaPrevia("http://0.0.0.0:5173", alAtras = {}) }
        compose.onNodeWithText("http://127.0.0.1:5173/").assertExists()
    }

    @Test fun buscar_en_el_editor() {
        val vm = EspacioViewModel(CanalFalso, Borradores(temporal.newFolder()))
        dibujar(oscuro = true) {
            PantallaEspacio(vm, terminales, "demo", puente, alAtras = {}, alPuente = {}, alVistaPrevia = {})
        }
        vm.abrirArchivo("demo/main.py")
        compose.waitUntil(5_000) { compose.onAllNodesWithText("main.py").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Más opciones").performClick()
        // El menú agrupado es largo: en la pantalla pequeña de la prueba hay que desplazarlo.
        compose.onNodeWithText("Buscar y reemplazar").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Cerrar la búsqueda").assertExists()
    }
}
