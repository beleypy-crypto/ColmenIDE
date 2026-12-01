package dev.colmenide.app

import dev.colmenide.app.lsp.MotorTipos
import dev.colmenide.app.ui.TEMA_CLARO_POR_DEFECTO
import dev.colmenide.app.ui.TEMA_OSCURO_POR_DEFECTO
import dev.colmenide.app.ui.temaPorId
import dev.colmenide.app.lsp.OpcionesPython
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class ModoTema { OSCURO, CLARO, SISTEMA }

/** La letra del editor y de la terminal. */
enum class FuenteCodigo(val nombre: String) {
    SISTEMA("La del teléfono"),
    JETBRAINS_MONO("JetBrains Mono"),
    FIRA_CODE("Fira Code"),
    CASCADIA_CODE("Cascadia Code"),
    SOURCE_CODE_PRO("Source Code Pro"),
}

/** Forma del cursor de la terminal. */
enum class EstiloCursor(val nombre: String) { BLOQUE("Bloque"), BARRA("Barra"), SUBRAYADO("Subrayado") }

/** Cómo se ve la terminal: su letra y tamaño (aparte de los del editor) y su cursor. */
data class OpcionesTerminal(
    val fuente: FuenteCodigo = FuenteCodigo.JETBRAINS_MONO,
    val tamano: Float = Ajustes.POR_DEFECTO - 1,
    val cursor: EstiloCursor = EstiloCursor.BARRA,
    val parpadeo: Boolean = true,
)

/** Preferencias de la interfaz, guardadas y observables. Los valores raros se corrigen al leer. */
class Ajustes(private val almacen: Almacen) {
    private val _tamanoLetra = MutableStateFlow(limitar(almacen.leer(CLAVE_TAMANO)?.toFloatOrNull() ?: POR_DEFECTO))
    /** Tamaño de letra del editor en sp (la terminal usa 1 menos). */
    val tamanoLetra: StateFlow<Float> = _tamanoLetra.asStateFlow()

    private val _terminal = MutableStateFlow(leerTerminal())
    /** Letra, tamaño y cursor de la terminal. Mientras no se elija un tamaño, es uno menos que el del editor. */
    val terminal: StateFlow<OpcionesTerminal> = _terminal.asStateFlow()

    fun cambiarTerminal(o: OpcionesTerminal) {
        val valor = o.copy(tamano = limitarTerminal(o.tamano))
        if (valor.tamano != _terminal.value.tamano) almacen.escribir(CLAVE_TERMINAL_TAMANO, valor.tamano.toString())
        _terminal.value = valor
        almacen.escribir(CLAVE_TERMINAL_FUENTE, valor.fuente.name)
        almacen.escribir(CLAVE_TERMINAL_CURSOR, valor.cursor.name)
        almacen.escribir(CLAVE_TERMINAL_PARPADEO, valor.parpadeo.toString())
    }

    private fun leerTerminal(): OpcionesTerminal {
        val d = OpcionesTerminal()
        return OpcionesTerminal(
            fuente = almacen.leer(CLAVE_TERMINAL_FUENTE)?.let { v -> FuenteCodigo.entries.firstOrNull { it.name == v } } ?: d.fuente,
            tamano = almacen.leer(CLAVE_TERMINAL_TAMANO)?.toFloatOrNull()?.let(::limitarTerminal) ?: limitarTerminal(_tamanoLetra.value - 1),
            cursor = almacen.leer(CLAVE_TERMINAL_CURSOR)?.let { v -> EstiloCursor.entries.firstOrNull { it.name == v } } ?: d.cursor,
            parpadeo = almacen.leer(CLAVE_TERMINAL_PARPADEO)?.toBooleanStrictOrNull() ?: d.parpadeo,
        )
    }

    private val _tema = MutableStateFlow(almacen.leer(CLAVE_TEMA)?.let { v -> ModoTema.entries.firstOrNull { it.name == v } } ?: ModoTema.OSCURO)
    val tema: StateFlow<ModoTema> = _tema.asStateFlow()

    private val _python = MutableStateFlow(leerPython())
    /** Motor de tipos de Python, nivel de comprobación y si se revisa todo el proyecto. */
    val python: StateFlow<OpcionesPython> = _python.asStateFlow()

    fun cambiarPython(o: OpcionesPython) {
        _python.value = o
        almacen.escribir(CLAVE_MOTOR, o.motor.name)
        almacen.escribir(CLAVE_NIVEL, o.nivel)
        almacen.escribir(CLAVE_TODO, o.todoElProyecto.toString())
    }

    private fun leerPython(): OpcionesPython {
        val defecto = OpcionesPython()
        return OpcionesPython(
            motor = almacen.leer(CLAVE_MOTOR)?.let { v -> MotorTipos.entries.firstOrNull { it.name == v } } ?: defecto.motor,
            nivel = almacen.leer(CLAVE_NIVEL)?.takeIf { it in NIVELES } ?: defecto.nivel,
            todoElProyecto = almacen.leer(CLAVE_TODO)?.toBooleanStrictOrNull() ?: defecto.todoElProyecto,
        )
    }

    fun cambiarTamano(sp: Float) {
        val valor = limitar(sp)
        _tamanoLetra.value = valor
        almacen.escribir(CLAVE_TAMANO, valor.toString())
        // Si la terminal aún no tiene tamaño propio, sigue al editor (uno menos), como antes.
        if (almacen.leer(CLAVE_TERMINAL_TAMANO) == null) _terminal.value = _terminal.value.copy(tamano = limitarTerminal(valor - 1))
    }

    private val _temaOscuro = MutableStateFlow(leerTema(CLAVE_TEMA_OSCURO, oscuro = true))
    /** Id del tema (de [TEMAS]) que se usa cuando la app está en modo oscuro. */
    val temaOscuro: StateFlow<String> = _temaOscuro.asStateFlow()
    private val _temaClaro = MutableStateFlow(leerTema(CLAVE_TEMA_CLARO, oscuro = false))
    val temaClaro: StateFlow<String> = _temaClaro.asStateFlow()

    private fun leerTema(clave: String, oscuro: Boolean): String =
        almacen.leer(clave)?.let(::temaPorId)?.takeIf { it.oscuro == oscuro }?.id
            ?: if (oscuro) TEMA_OSCURO_POR_DEFECTO else TEMA_CLARO_POR_DEFECTO

    fun cambiarTemaOscuro(id: String) {
        val t = temaPorId(id)?.takeIf { it.oscuro } ?: return
        _temaOscuro.value = t.id
        almacen.escribir(CLAVE_TEMA_OSCURO, t.id)
    }

    fun cambiarTemaClaro(id: String) {
        val t = temaPorId(id)?.takeIf { !it.oscuro } ?: return
        _temaClaro.value = t.id
        almacen.escribir(CLAVE_TEMA_CLARO, t.id)
    }

    private val _fuente = MutableStateFlow(almacen.leer(CLAVE_FUENTE)?.let { v -> FuenteCodigo.entries.firstOrNull { it.name == v } } ?: FuenteCodigo.SISTEMA)
    /** Letra del editor y de la terminal. */
    val fuente: StateFlow<FuenteCodigo> = _fuente.asStateFlow()

    fun cambiarFuente(f: FuenteCodigo) {
        _fuente.value = f
        almacen.escribir(CLAVE_FUENTE, f.name)
    }

    fun cambiarTema(t: ModoTema) {
        _tema.value = t
        almacen.escribir(CLAVE_TEMA, t.name)
    }

    private fun limitarTerminal(sp: Float): Float =
        if (sp.isNaN()) POR_DEFECTO - 1 else ((sp.coerceIn(MINIMO_TERMINAL, MAXIMO) * 2).roundToInt() / 2f)

    private fun limitar(sp: Float): Float =
        if (sp.isNaN()) POR_DEFECTO else ((sp.coerceIn(MINIMO, MAXIMO) * 2).roundToInt() / 2f)

    companion object {
        const val MINIMO = 11f
        const val MAXIMO = 24f
        const val POR_DEFECTO = 15f
        /** La terminal puede ir más pequeña que el editor (para que quepan más columnas). */
        const val MINIMO_TERMINAL = 8f
        private const val CLAVE_TERMINAL_FUENTE = "terminal_fuente"
        private const val CLAVE_TERMINAL_TAMANO = "terminal_tamano"
        private const val CLAVE_TERMINAL_CURSOR = "terminal_cursor"
        private const val CLAVE_TERMINAL_PARPADEO = "terminal_parpadeo"
        private const val CLAVE_TAMANO = "tamano_letra"
        private const val CLAVE_TEMA = "tema"
        private const val CLAVE_FUENTE = "fuente"
        private const val CLAVE_TEMA_OSCURO = "tema_oscuro"
        private const val CLAVE_TEMA_CLARO = "tema_claro"
        private const val CLAVE_MOTOR = "python_motor"
        private const val CLAVE_NIVEL = "python_nivel"
        private const val CLAVE_TODO = "python_todo"
        /** Los `typeCheckingMode` de Pyright. */
        val NIVELES = listOf("off", "basic", "standard", "strict")
    }
}
