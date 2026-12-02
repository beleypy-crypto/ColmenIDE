package dev.colmenide.app

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.colmenide.app.ajustes.PantallaAjustes
import dev.colmenide.app.configuracion.ConfiguracionViewModel
import dev.colmenide.app.configuracion.PantallaConfiguracion
import dev.colmenide.app.configuracion.Paso
import dev.colmenide.app.editor.RegistroTextMate
import dev.colmenide.app.espacio.EspacioViewModel
import dev.colmenide.app.espacio.PantallaEspacio
import dev.colmenide.app.git.GitViewModel
import dev.colmenide.app.git.PantallaGit
import dev.colmenide.app.lenguajes.LenguajesViewModel
import dev.colmenide.app.lenguajes.ListaLenguajes
import dev.colmenide.app.lenguajes.PantallaLenguajes
import dev.colmenide.app.proyectos.InicioViewModel
import dev.colmenide.app.proyectos.PantallaInicio
import dev.colmenide.app.puente.PantallaPuente
import dev.colmenide.app.terminal.TerminalesViewModel
import dev.colmenide.app.vista.PantallaVistaPrevia
import dev.colmenide.app.puente.PuenteViewModel
import dev.colmenide.app.teclas.DespachoAtajos
import dev.colmenide.app.teclas.ReceptorAtajos
import dev.colmenide.app.teclas.atajoGlobal
import dev.colmenide.app.terminal.MotorTerminal
import dev.colmenide.app.terminal.VistaTerminal
import dev.colmenide.app.ui.esquemaDeTemaConCache
import dev.colmenide.app.ui.temaPorId
import dev.colmenide.app.ui.Tema

class MainActivity : ComponentActivity() {
    /** Guarda o borra la cuenta de Git; avisa si el teléfono no deja cifrarla. */
    /** Abre una dirección en el navegador (descargar una versión, abrir un informe en GitHub). */
    private fun abrirWeb(url: String) {
        runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
            .onFailure { android.widget.Toast.makeText(this, "No hay un navegador para abrir la dirección.", android.widget.Toast.LENGTH_LONG).show() }
    }

    private fun guardarCuenta(app: Aplicacion, c: dev.colmenide.app.git.Credenciales?) {
        if (c == null) {
            app.credenciales.borrar()
        } else if (!app.credenciales.guardar(c)) {
            android.widget.Toast.makeText(this, "No se pudo guardar la cuenta de forma segura en este teléfono.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private val despacho = DespachoAtajos()

    /** Atajos de teclado físico (Ctrl+S, Ctrl+P, F12…): antes que el editor o la terminal. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.action) {
            KeyEvent.ACTION_UP -> if (despacho.soltar(event.keyCode)) return true
            KeyEvent.ACTION_DOWN -> {
                val enTerminal = currentFocus is VistaTerminal
                val caracter = event.getUnicodeChar(event.metaState and KeyEvent.META_CTRL_MASK.inv()).takeIf { it > 0 }?.toChar()
                val atajo = atajoGlobal(event.keyCode, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, enTerminal, caracter)
                if (despacho.pulsar(event.keyCode, event.repeatCount, atajo, ReceptorAtajos.receptor)) return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private val enlaceTermux by lazy { dev.colmenide.app.termux.EnlaceTermux(this, { dev.colmenide.app.Aplicacion.de(this).termux.instalado() }) { dev.colmenide.app.Aplicacion.de(this).registro.agregar(it) } }

    override fun onStart() {
        super.onStart()
        enlaceTermux.enlazar() // mientras la app está a la vista, Termux (y el puente) no se aparcan
    }

    override fun onStop() {
        enlaceTermux.desenlazar()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        val app = Aplicacion.de(this)
        setContent {
            val modo by app.ajustes.tema.collectAsStateWithLifecycle()
            val tamanoLetra by app.ajustes.tamanoLetra.collectAsStateWithLifecycle()
            val fuente by app.ajustes.fuente.collectAsStateWithLifecycle()
            val terminal by app.ajustes.terminal.collectAsStateWithLifecycle()
            val novedad by app.versiones.novedad.collectAsStateWithLifecycle()
            // Una vez al día, como mucho, se mira en GitHub si hay versión nueva.
            androidx.compose.runtime.LaunchedEffect(Unit) { app.versiones.comprobar() }
            androidx.compose.runtime.LaunchedEffect(terminal.cursor, terminal.parpadeo) {
                dev.colmenide.app.terminal.MotorTerminal.cambiarCursor(terminal.cursor, terminal.parpadeo)
            }
            val oscuro = when (modo) {
                ModoTema.OSCURO -> true
                ModoTema.CLARO -> false
                ModoTema.SISTEMA -> isSystemInDarkTheme()
            }
            val temaOscuro by app.ajustes.temaOscuro.collectAsStateWithLifecycle()
            val temaClaro by app.ajustes.temaClaro.collectAsStateWithLifecycle()
            val tema = remember(oscuro, temaOscuro, temaClaro) { temaPorId(if (oscuro) temaOscuro else temaClaro)!! }
            val colores = remember(tema.id) {
                esquemaDeTemaConCache(tema) { ruta -> runCatching { assets.open(ruta).bufferedReader().use { it.readText() } }.getOrNull() }
            }
            LaunchedEffect(tema.id) {
                // Todo cambia a la vez: interfaz (abajo), colores del código y de las terminales.
                RegistroTextMate.usarTema(tema.editorId, tema.oscuro)
                MotorTerminal.aplicarEsquema(colores.terminalFondo, colores.terminalTexto, colores.terminalCursor, colores.ansi)
                // Iconos de la barra de estado legibles con el tema elegido.
                val barras = if (tema.oscuro) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(barras, barras)
            }
            Tema(colores) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val configuracion: ConfiguracionViewModel = viewModel(factory = ConfiguracionViewModel.fabrica(app))
                    val ui by configuracion.ui.collectAsStateWithLifecycle()
                    val terminales: TerminalesViewModel = viewModel(factory = TerminalesViewModel.fabrica(app.canal))
                    val lenguajes: LenguajesViewModel = viewModel(factory = LenguajesViewModel.fabrica(app.canal))
                    if (ui.paso != Paso.LISTO) {
                        PantallaConfiguracion(configuracion, lenguajes = {
                            LaunchedEffect(Unit) { lenguajes.recargar() }
                            ListaLenguajes(lenguajes, terminales)
                        })
                    } else {
                        // El puente vive a nivel de la Activity: reconecta solo en cualquier pantalla.
                        val puente: PuenteViewModel = viewModel(factory = PuenteViewModel.fabrica(app))
                        val navegacion: Navegacion = viewModel()
                        val espacio: EspacioViewModel = viewModel(factory = EspacioViewModel.fabrica(app))
                        val git: GitViewModel = viewModel(factory = GitViewModel.fabrica(app.canal) { app.credenciales.leer() })
                        val pila by navegacion.pila.collectAsStateWithLifecycle()
                        LifecycleResumeEffect(Unit) {
                            puente.alVolver()
                            onPauseOrDispose { puente.alSalir() }
                        }
                        BackHandler(enabled = pila.size > 1) { navegacion.atras() }
                        when (val pantalla = pila.last()) {
                            Pantalla.Inicio -> {
                                val inicio: InicioViewModel = viewModel(factory = InicioViewModel.fabrica(app.canal, app.borradores, app.sesionesIA))
                                PantallaInicio(
                                    inicio,
                                    puente,
                                    alAbrir = { navegacion.ir(Pantalla.Espacio(it)) },
                                    alPuente = { navegacion.ir(Pantalla.Puente) },
                                    alAjustes = { navegacion.ir(Pantalla.Ajustes) },
                                    alQuitarProyecto = espacio::olvidarProyecto,
                                    credenciales = { app.credenciales.leer() },
                                    novedad = novedad,
                                    alDescargarNovedad = { v -> abrirWeb(v.apk ?: v.pagina) },
                                    alAhoraNo = app.versiones::ahoraNo,
                                )
                            }
                            is Pantalla.Espacio -> PantallaEspacio(
                                espacio,
                                terminales,
                                pantalla.proyecto,
                                puente,
                                alAtras = { navegacion.atras() },
                                alPuente = { navegacion.ir(Pantalla.Puente) },
                                alVistaPrevia = { navegacion.ir(Pantalla.VistaPrevia(it)) },
                                alGit = { navegacion.ir(Pantalla.Git(pantalla.proyecto)) },
                                tamanoLetra = tamanoLetra,
                                fuente = fuente,
                                terminal = terminal,
                                alCambiarTamanoTerminal = { t -> app.ajustes.cambiarTerminal(app.ajustes.terminal.value.copy(tamano = t)) },
                            )
                            is Pantalla.Git -> PantallaGit(
                                git,
                                terminales,
                                pantalla.proyecto,
                                credenciales = { app.credenciales.leer() },
                                alGuardarCredenciales = { c -> guardarCuenta(app, c) },
                                alAbrirArchivo = { ruta ->
                                    espacio.abrirArchivo("${pantalla.proyecto}/$ruta")
                                    navegacion.atras()
                                },
                                alAtras = { navegacion.atras() },
                            )
                            is Pantalla.VistaPrevia -> PantallaVistaPrevia(pantalla.url, alAtras = { navegacion.atras() })
                            Pantalla.Lenguajes -> PantallaLenguajes(lenguajes, terminales, alAtras = { navegacion.atras() })
                            Pantalla.Ajustes -> PantallaAjustes(
                                ajustes = app.ajustes,
                                puente = puente,
                                credenciales = { app.credenciales.leer() },
                                alGuardarCredenciales = { c -> guardarCuenta(app, c) },
                                alLenguajes = { navegacion.ir(Pantalla.Lenguajes) },
                                alPuente = { navegacion.ir(Pantalla.Puente) },
                                alRepetirConfiguracion = configuracion::repetir,
                                alAtras = { navegacion.atras() },
                                canal = app.canal,
                                versiones = app.versiones,
                                alAbrirWeb = ::abrirWeb,
                                datosInforme = app::datosInforme,
                            )
                            Pantalla.Puente -> PantallaPuente(
                                puente,
                                alRepetirConfiguracion = configuracion::repetir,
                                alAtras = { navegacion.atras() },
                            )
                        }
                    }
                }
            }
        }
    }
}
