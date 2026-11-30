package dev.colmenide.app.lsp

import dev.colmenide.app.editor.Firma
import dev.colmenide.app.editor.Simbolo
import dev.colmenide.app.editor.firmaDeRespuesta
import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

enum class Severidad { ERROR, AVISO, INFO }

/** Un problema del código (posiciones LSP: línea y columna desde 0, en unidades UTF-16). */
data class Diagnostico(
    val linea: Int,
    val columna: Int,
    val lineaFin: Int,
    val columnaFin: Int,
    val severidad: Severidad,
    val mensaje: String,
    val fuente: String?,
    /** Código del servidor (p. ej. `missing-import`, `F401`). */
    val codigo: String? = null,
    /** El diagnóstico tal como llegó: los servidores lo piden de vuelta para dar sus arreglos. */
    val crudo: JsonObject? = null,
)

/** Una edición de texto LSP (rango desde 0, UTF-16) que sustituye lo que haya por [texto]. */
data class EdicionTexto(val linea: Int, val columna: Int, val lineaFin: Int, val columnaFin: Int, val texto: String)

enum class TipoSugerencia { FUNCION, METODO, CLASE, VARIABLE, MODULO, PALABRA_CLAVE, PROPIEDAD, OTRA }

/** Una sugerencia de código de Pyrefly. */
data class Sugerencia(
    val etiqueta: String,
    val insertar: String,
    val detalle: String?,
    val tipo: TipoSugerencia,
    val orden: String,
    val filtro: String,
    /** Ediciones extra al elegirla (p. ej. el `import` de un nombre de otro módulo). */
    val ediciones: List<EdicionTexto> = emptyList(),
)

/** Dónde está definido un símbolo. */
sealed interface Ubicacion {
    /** En un archivo del proyecto ([ruta] relativa a la raíz del puente; línea y columna desde 0). */
    data class EnProyecto(val ruta: String, val linea: Int, val columna: Int) : Ubicacion

    /** En otro sitio (una librería): [archivo] absoluto en Termux y [linea] desde 1. */
    data class Fuera(val archivo: String, val linea: Int) : Ubicacion
}

/** Un arreglo que ofrece un servidor para un problema: sus ediciones sobre el documento. */
data class Accion(val titulo: String, val ediciones: List<EdicionTexto>, val preferida: Boolean = false)

sealed interface EstadoAyuda {
    data object Inactiva : EstadoAyuda
    data object Arrancando : EstadoAyuda
    data object Lista : EstadoAyuda
    data class NoInstalada(val mensaje: String) : EstadoAyuda
    data class Fallo(val mensaje: String) : EstadoAyuda
}

/** Los que saben de tipos y paquetes (uno a la vez): hay que reiniciarlo cuando cambia el `.venv`. */
private val TIPOS = setOf("pyright", "pyrefly")
private const val ESTILO = "ruff"
private const val MAX_REINTENTOS = 3

/** Qué motor de tipos se prefiere: Pyright (el estándar) o Pyrefly (más ligero, sin Node). */
enum class MotorTipos { PYRIGHT, PYREFLY }

/**
 * Ajustes de Python del editor. [nivel] es el `typeCheckingMode` de Pyright (`off`, `basic`,
 * `standard`, `strict`); con [todoElProyecto] Pyright revisa todos los archivos, no solo los abiertos.
 */
data class OpcionesPython(
    val motor: MotorTipos = MotorTipos.PYRIGHT,
    val nivel: String = "standard",
    /** Por defecto solo los archivos abiertos: revisar todo el proyecto gasta mucha CPU y memoria en un teléfono. */
    val todoElProyecto: Boolean = false,
)

/** Entornos virtuales y cosas de herramientas: nunca se renombra ni se listan usos ahí. */
private val CARPETAS_DE_ENTORNO = setOf(".venv", "venv", "node_modules", "__pycache__", ".git", "site-packages")

private fun esEntorno(ruta: String): Boolean = ruta.split('/').drop(1).dropLast(1).any { it in CARPETAS_DE_ENTORNO }

/** Carpetas cuyos problemas no son del proyecto (entornos y cosas generadas). */
private val CARPETAS_AJENAS = setOf(".venv", "venv", "env", ".env", "node_modules", "__pycache__", ".git", "build", "dist", "target")

private fun esAjena(ruta: String): Boolean = ruta.split('/').drop(1).dropLast(1).any { it in CARPETAS_AJENAS }

/**
 * Ayuda para Python de un proyecto: Pyright o Pyrefly (el motor de tipos: sugerencias, errores, paquetes) y Ruff (estilo, arreglos
 * y formato); corren en Termux.
 * Los `.py` abiertos se mantienen sincronizados con los servidores; los diagnósticos de ambos se
 * juntan por archivo. Las rutas son relativas a la raíz del puente («proyecto/carpeta/a.py»).
 */
class AyudaPython(
    private val canal: CanalPuente,
    private val proyecto: String,
    private val alcance: CoroutineScope,
    private val retardoCambios: Duration = 150.milliseconds,
    /** Cada cuánto se mira si el `.venv` cambió aunque no haya terminado ningún proceso. */
    private val intervaloEntorno: Duration = 8.seconds,
    /** Los ajustes de Python (se leen al arrancar y en cada `workspace/configuration`). */
    private val opciones: () -> OpcionesPython = { OpcionesPython() },
) {
    private class Doc(var texto: String, var version: Int = 1)

    private val archivos = ArchivosRemotos(canal)
    private val cerrojo = Mutex()
    /** Un solo envío de cambios a la vez: si no, una versión vieja podría llegar después. */
    private val envioCambios = Mutex()
    private val escuchas = mutableMapOf<ClienteLsp, Job>()
    private val docs = mutableMapOf<String, Doc>()
    /** Textos por enviar; se protege con synchronized: [cambiar] lo llama cualquier hilo y al momento. */
    private val pendientes = mutableMapOf<String, String>()
    private val clientes = mutableMapOf<String, ClienteLsp>()
    /** Problemas de cada servidor por archivo; cada mapa se modifica en sitio (con [cerrojo]) para no copiarlo con cada aviso. */
    private val porServidor = mutableMapOf<String, MutableMap<String, List<Diagnostico>>>()
    /** Pide juntar y publicar los problemas (se agrupan los avisos que llegan de golpe). */
    private val senalDiagnosticos = Channel<Unit>(Channel.CONFLATED)
    private val senal = Channel<Unit>(Channel.CONFLATED)
    private var arranque: Job? = null
    private var clienteDelPuente: ClientePuente? = null

    /** Identifica a esta ayuda ante el puente para reanudar sus servidores tras una caída de la conexión. */
    internal val clienteId = java.util.UUID.randomUUID().toString()
    /** Servidores que el puente dijo que no están instalados (hasta [reintentar]). */
    private val noInstalados = mutableSetOf<String>()
    /** Motores de tipos que arrancaron mal o se cayeron sin parar: se pasa al siguiente (hasta [reintentar]). */
    private val fallidos = mutableSetOf<String>()
    private var mensajeNoInstalado: String? = null
    private val reintentos = mutableMapOf<String, Int>()
    private val inicios = mutableMapOf<String, Long>()
    /** Cómo estaba el `.venv` cuando arrancó Pyrefly (para saber si hay que reiniciarlo). */
    private var huellaEntorno: String? = null
    private var reinicioPendiente: Job? = null

    private val _estado = MutableStateFlow<EstadoAyuda>(EstadoAyuda.Inactiva)
    val estado: StateFlow<EstadoAyuda> = _estado.asStateFlow()
    private val _motor = MutableStateFlow<String?>(null)
    /** El motor de tipos en marcha («pyright» o «pyrefly»), o `null`. */
    val motor: StateFlow<String?> = _motor.asStateFlow()
    private val _diagnosticos = MutableStateFlow<Map<String, List<Diagnostico>>>(emptyMap())
    val diagnosticos: StateFlow<Map<String, List<Diagnostico>>> = _diagnosticos.asStateFlow()

    private val trabajos = mutableListOf<Job>()

    init {
        // Un solo trabajo junta y publica los problemas: el primer aviso sale al momento y los que
        // llegan de golpe después (Pyright manda uno por archivo) se agrupan, uno cada 120 ms.
        trabajos += alcance.launch {
            for (s in senalDiagnosticos) {
                runCatching { juntarDiagnosticos() }
                delay(120.milliseconds)
            }
        }
        trabajos += alcance.launch {
            for (s in senal) {
                delay(retardoCambios)
                runCatching { vaciar() }
            }
        }
        // Al reconectar, el puente ya mató los servidores de la conexión anterior: se rehacen.
        trabajos += alcance.launch {
            canal.clientes.collect { c ->
                val anterior = clienteDelPuente
                clienteDelPuente = c
                if (anterior != null && anterior !== c && _estado.value != EstadoAyuda.Inactiva) recuperarTrasCaida()
            }
        }
        // Un paquete instalado desde una terminal (que sigue abierta) no termina ningún proceso:
        // se mira de vez en cuando. Son dos listados pequeños y solo si hay un .py abierto.
        trabajos += alcance.launch {
            while (true) {
                delay(intervaloEntorno)
                if (cerrojo.withLock { docs.isNotEmpty() && tiposEnMarcha() != null }) runCatching { comprobarEntorno() }
            }
        }
        // Al terminar un proceso (▶, uv) puede haber paquetes nuevos en .venv: Pyrefly en marcha no los ve.
        trabajos += alcance.launch {
            canal.eventos.collect { e -> if (e.nombre == "sesion.terminada") refrescarEntorno() }
        }
    }

    private fun esPython(ruta: String) = ruta.endsWith(".py") && ruta.startsWith("$proyecto/")

    /** Empieza a seguir un archivo abierto en el editor. */
    fun abrir(ruta: String, texto: String) {
        if (!esPython(ruta)) return
        alcance.launch {
            val existentes = cerrojo.withLock {
                if (ruta in docs) return@launch
                docs[ruta] = Doc(texto)
                clientes.values.toList()
            }
            // Sin servidores aún: al registrarse cada uno abre todos los documentos (este incluido).
            if (existentes.isEmpty()) asegurarArranque() else existentes.forEach { c -> runCatching { abrirEn(c, ruta) } }
        }
    }

    /** El texto de [ruta] cambió en el editor (se envía agrupado, cada [retardoCambios]). */
    fun cambiar(ruta: String, texto: String) {
        if (!esPython(ruta)) return
        synchronized(pendientes) { pendientes[ruta] = texto }
        senal.trySend(Unit)
    }

    /** Deja de seguir [ruta] (pestaña cerrada). */
    fun cerrar(ruta: String) {
        if (!esPython(ruta)) return
        alcance.launch {
            synchronized(pendientes) { pendientes.remove(ruta) }
            val (estaba, lista) = cerrojo.withLock {
                (docs.remove(ruta) != null) to clientes.values.toList()
            }
            if (!estaba) return@launch
            lista.forEach { c ->
                runCatching { c.avisar("textDocument/didClose", buildJsonObject { putJsonObject("textDocument") { put("uri", uri(c, ruta)) } }) }
            }
            val todo = opciones().todoElProyecto
            cerrojo.withLock { porServidor.forEach { (servidor, m) -> if (!(servidor == "pyright" && todo)) m.remove(ruta) } }
            publicarDiagnosticos()
        }
    }

    /** Envía ya los cambios pendientes (las sugerencias deben ver el último texto). */
    private suspend fun vaciar() = envioCambios.withLock {
        val porEnviar = synchronized(pendientes) { pendientes.toMap().also { pendientes.clear() } }
        val (cambios, lista) = cerrojo.withLock {
            val c = porEnviar.mapNotNull { (ruta, texto) ->
                docs[ruta]?.takeIf { it.texto != texto }?.let { d ->
                    d.texto = texto
                    d.version++
                    Triple(ruta, texto, d.version)
                }
            }
            c to clientes.values.toList()
        }
        for ((ruta, texto, version) in cambios) {
            for (c in lista) {
                runCatching {
                    c.avisar("textDocument/didChange", buildJsonObject {
                        putJsonObject("textDocument") {
                            put("uri", uri(c, ruta))
                            put("version", version)
                        }
                        putJsonArray("contentChanges") { addJsonObject { put("text", texto) } }
                    })
                }
            }
        }
    }

    /**
     * Sugerencias de Pyrefly en ([linea], [columna]) de [ruta], tal como las da el servidor (sin
     * filtrar). `null` si Pyrefly no está disponible o no contesta a tiempo.
     */
    suspend fun completar(
        ruta: String,
        linea: Int,
        columna: Int,
        /** Texto actual del editor, si se tiene: así la sugerencia nunca ve una versión anterior. */
        texto: String? = null,
        tiempo: Duration = 4.seconds,
    ): List<Sugerencia>? {
        if (!esPython(ruta)) return null
        if (texto != null) cambiar(ruta, texto)
        val tipos = tipos() ?: return null
        vaciar()
        val resultado = try {
            tipos.pedir("textDocument/completion", buildJsonObject {
                putJsonObject("textDocument") { put("uri", uri(tipos, ruta)) }
                putJsonObject("position") {
                    put("line", linea)
                    put("character", columna)
                }
            }, tiempo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        return sugerencias(resultado)
    }

    // --- Arreglos, formato y orden de imports ------------------------------------------------

    /** Cliente vivo de [nombre], o `null`. */
    private suspend fun vivo(nombre: String): ClienteLsp? =
        cerrojo.withLock { clientes[nombre] }?.takeIf { !it.terminado.value }

    /** El motor de tipos en marcha (con [cerrojo] tomado). */
    private fun tiposEnMarcha(): String? = clientes.keys.firstOrNull { it in TIPOS }

    /** Cliente vivo del motor de tipos (Pyright o Pyrefly), o `null`. */
    private suspend fun tipos(): ClienteLsp? = cerrojo.withLock { tiposEnMarcha()?.let { clientes[it] } }?.takeIf { !it.terminado.value }

    /** En qué orden se prueban los motores de tipos según el ajuste. */
    private fun candidatosTipos(): List<String> =
        if (opciones().motor == MotorTipos.PYRIGHT) listOf("pyright", "pyrefly") else listOf("pyrefly", "pyright")

    /**
     * Los ajustes cambiaron: Pyright vuelve a pedir su configuración (`didChangeConfiguration`).
     * Si cambió el motor elegido, se reinicia todo para arrancar el nuevo.
     */
    suspend fun reconfigurar() {
        val (enMarcha, preferido) = cerrojo.withLock {
            // El preferido que se puede usar: si Pyright no está instalado, el que cuenta es Pyrefly.
            tiposEnMarcha() to candidatosTipos().firstOrNull { it !in noInstalados && it !in fallidos }
        }
        if (enMarcha != null && preferido != null && enMarcha != preferido) {
            reiniciar()
            return
        }
        val c = tipos() ?: return
        runCatching { c.avisar("workspace/didChangeConfiguration", buildJsonObject { putJsonObject("settings") {} }) }
        if (!opciones().todoElProyecto) {
            // Ya no se quieren los problemas de los archivos cerrados.
            cerrojo.withLock { porServidor.values.forEach { m -> m.keys.retainAll(docs.keys) } }
            publicarDiagnosticos()
        }
    }

    /** Como [ClienteLsp.pedir] pero devuelve `null` si falla o tarda (nunca cuelga a quien llama). */
    private suspend fun preguntar(c: ClienteLsp, metodo: String, params: JsonObject, tiempo: Duration): JsonElement? =
        try {
            c.pedir(metodo, params, tiempo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /** Deja a los servidores con el texto actual del editor antes de preguntarles. */
    private suspend fun sincronizar(ruta: String, texto: String?) {
        if (texto != null) cambiar(ruta, texto)
        vaciar()
    }

    private fun rango(d: Diagnostico): JsonObject = buildJsonObject {
        putJsonObject("start") { put("line", d.linea); put("character", d.columna) }
        putJsonObject("end") { put("line", d.lineaFin); put("character", d.columnaFin) }
    }

    /**
     * Los arreglos que su servidor da para [d] (quitar un import que no se usa, `# noqa`…). Solo se
     * pregunta a quien publicó el problema. `null` si ese servidor no está disponible o no contesta.
     */
    suspend fun acciones(ruta: String, d: Diagnostico, texto: String? = null, tiempo: Duration = 4.seconds): List<Accion>? {
        if (!esPython(ruta)) return emptyList()
        val servidor = d.fuente?.lowercase()?.takeIf { it in TIPOS || it == ESTILO } ?: return emptyList()
        val c = vivo(servidor) ?: return null
        sincronizar(ruta, texto)
        val respuesta = preguntar(c, "textDocument/codeAction", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri(c, ruta)) }
            put("range", rango(d))
            putJsonObject("context") {
                putJsonArray("diagnostics") { d.crudo?.let { add(it) } }
                putJsonArray("only") { add("quickfix") }
            }
        }, tiempo) ?: return null
        return (respuesta as? JsonArray).orEmpty().mapNotNull { a ->
            runCatching {
                val o = a.jsonObject
                val ediciones = edicionesDelDocumento(c, ruta, o["edit"])
                if (ediciones.isEmpty()) {
                    null
                } else {
                    Accion(o["title"]!!.jsonPrimitive.content, ediciones, o["isPreferred"]?.jsonPrimitive?.booleanOrNull == true)
                }
            }.getOrNull()
        }
    }

    /** La documentación y el tipo del símbolo en ([linea], [columna]) (Pyrefly), en texto llano. */
    suspend fun informacion(ruta: String, linea: Int, columna: Int, texto: String? = null, tiempo: Duration = 4.seconds): String? {
        if (!esPython(ruta)) return null
        val tipos = tipos() ?: return null
        sincronizar(ruta, texto)
        return textoDeHover(preguntar(tipos, "textDocument/hover", posicion(tipos, ruta, linea, columna), tiempo))
    }

    /** Dónde está definido el símbolo en ([linea], [columna]) (Pyrefly); `null` si no se sabe. */
    suspend fun definicion(ruta: String, linea: Int, columna: Int, texto: String? = null, tiempo: Duration = 4.seconds): Ubicacion? {
        if (!esPython(ruta)) return null
        val tipos = tipos() ?: return null
        sincronizar(ruta, texto)
        val (uri, l, c) = primeraUbicacion(preguntar(tipos, "textDocument/definition", posicion(tipos, ruta, linea, columna), tiempo)) ?: return null
        val absoluta = rutaDeUri(uri) ?: return null
        val base = tipos.ruta
        return if (base != null && absoluta.startsWith("$base/")) {
            Ubicacion.EnProyecto("$proyecto/${absoluta.removePrefix("$base/")}", l, c)
        } else {
            Ubicacion.Fuera(absoluta, l + 1)
        }
    }

    /** La firma de la función que se llama en ([linea], [columna]) (ayuda de parámetros); `null` si no hay. */
    suspend fun firma(ruta: String, linea: Int, columna: Int, texto: String? = null, tiempo: Duration = 3.seconds): Firma? {
        if (!esPython(ruta)) return null
        val tipos = tipos() ?: return null
        sincronizar(ruta, texto)
        return firmaDeRespuesta(preguntar(tipos, "textDocument/signatureHelp", posicion(tipos, ruta, linea, columna), tiempo))
    }

    /**
     * Avisa al motor de tipos de que estos archivos (rutas del puente) cambiaron en el disco: un
     * renombrado, `git pull`, la terminal… Sin esto Pyright sigue con lo que leyó la primera vez y
     * da errores falsos, no ve usos y un segundo renombrado deja código roto.
     */
    suspend fun archivosCambiaron(rutas: List<String>) {
        val py = rutas.filter { it.endsWith(".py") && it.startsWith("$proyecto/") && !esAjena(it) }
        if (py.isEmpty()) return
        val tipos = tipos() ?: return
        val cambios = buildJsonArray {
            py.forEach { r -> addJsonObject { put("uri", uri(tipos, r)); put("type", 2) } }
        }
        runCatching { tipos.avisar("workspace/didChangeWatchedFiles", buildJsonObject { put("changes", cambios) }) }
    }

    /** Dónde se usa el símbolo en ([linea], [columna]) dentro del proyecto (sin entornos ni librerías); `null` si no hay motor. */
    suspend fun usos(ruta: String, linea: Int, columna: Int, texto: String? = null, tiempo: Duration = 8.seconds): List<Ubicacion.EnProyecto>? {
        if (!esPython(ruta)) return null
        val tipos = tipos() ?: return null
        sincronizar(ruta, texto)
        val params = buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri(tipos, ruta)) }
            putJsonObject("position") { put("line", linea); put("character", columna) }
            putJsonObject("context") { put("includeDeclaration", true) }
        }
        val r = preguntar(tipos, "textDocument/references", params, tiempo) as? JsonArray ?: return null
        return r.mapNotNull { l ->
            val o = l as? JsonObject ?: return@mapNotNull null
            val destino = rutaRelativa(tipos, o["uri"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null) ?: return@mapNotNull null
            val inicio = o["range"]?.jsonObject?.get("start")?.jsonObject ?: return@mapNotNull null
            if (esEntorno(destino)) null else Ubicacion.EnProyecto(destino, inicio["line"]!!.jsonPrimitive.int, inicio["character"]!!.jsonPrimitive.int)
        }
    }

    /**
     * Los cambios para renombrar el símbolo en ([linea], [columna]) como [nuevo] en todo el
     * proyecto: ruta → ediciones. `null` si el motor no lo permite o no contesta.
     */
    suspend fun renombrar(ruta: String, linea: Int, columna: Int, nuevo: String, texto: String? = null, tiempo: Duration = 10.seconds): Map<String, List<EdicionTexto>>? {
        if (!esPython(ruta)) return null
        val tipos = tipos() ?: return null
        sincronizar(ruta, texto)
        val params = buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri(tipos, ruta)) }
            putJsonObject("position") { put("line", linea); put("character", columna) }
            put("newName", nuevo)
        }
        val edit = preguntar(tipos, "textDocument/rename", params, tiempo) as? JsonObject ?: return null
        val resultado = linkedMapOf<String, MutableList<EdicionTexto>>()
        (edit["changes"] as? JsonObject)?.forEach { (u, lista) ->
            val destino = rutaRelativa(tipos, u) ?: return@forEach
            if (!esEntorno(destino)) resultado.getOrPut(destino) { mutableListOf() } += edicionesDe(lista)
        }
        (edit["documentChanges"] as? JsonArray)?.forEach { cambio ->
            val x = cambio as? JsonObject ?: return@forEach
            val u = x["textDocument"]?.jsonObject?.get("uri")?.jsonPrimitive?.contentOrNull ?: return@forEach
            val destino = rutaRelativa(tipos, u) ?: return@forEach
            if (!esEntorno(destino)) resultado.getOrPut(destino) { mutableListOf() } += edicionesDe(x["edits"])
        }
        return resultado.filterValues { it.isNotEmpty() }.takeIf { it.isNotEmpty() }
    }

    /** Símbolos de todo el proyecto que casan con [consulta] (`workspace/symbol`); `null` si no hay motor. */
    suspend fun simbolosProyecto(consulta: String, tiempo: Duration = 6.seconds): List<SimboloProyecto>? {
        val tipos = tipos() ?: return null
        vaciar()
        val r = preguntar(tipos, "workspace/symbol", buildJsonObject { put("query", consulta) }, tiempo) as? JsonArray ?: return null
        return r.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val loc = o["location"] as? JsonObject ?: return@mapNotNull null
            val destino = rutaRelativa(tipos, loc["uri"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null) ?: return@mapNotNull null
            if (esEntorno(destino)) return@mapNotNull null
            val inicio = loc["range"]?.jsonObject?.get("start")?.jsonObject ?: return@mapNotNull null
            SimboloProyecto(
                nombre = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                tipo = nombreDeTipo(o["kind"]?.jsonPrimitive?.intOrNull ?: 0),
                ruta = destino,
                linea = inicio["line"]!!.jsonPrimitive.int,
                columna = inicio["character"]!!.jsonPrimitive.int,
                contenedor = o["containerName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() },
            )
        }
    }

    /** Funciones y clases del archivo según Pyrefly (`textDocument/documentSymbol`); `null` si no está. */
    suspend fun simbolos(ruta: String, texto: String? = null, tiempo: Duration = 4.seconds): List<Simbolo>? {
        if (!esPython(ruta)) return null
        val tipos = tipos() ?: return null
        sincronizar(ruta, texto)
        val r = preguntar(tipos, "textDocument/documentSymbol", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri(tipos, ruta)) }
        }, tiempo) ?: return null
        val salida = mutableListOf<Simbolo>()
        fun recorrer(lista: JsonElement?, nivel: Int, padreContenedor: Boolean) {
            (lista as? JsonArray)?.forEach { e ->
                val o = e as? JsonObject ?: return@forEach
                val nombre = o["name"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                val tipo = o["kind"]?.jsonPrimitive?.intOrNull ?: 0
                // DocumentSymbol (selectionRange) o SymbolInformation (location.range).
                val rango = (o["selectionRange"] ?: o["range"] ?: (o["location"] as? JsonObject)?.get("range")) as? JsonObject
                val inicio = rango?.get("start") as? JsonObject
                val linea = inicio?.get("line")?.jsonPrimitive?.intOrNull ?: return@forEach
                val columna = inicio["character"]?.jsonPrimitive?.intOrNull ?: 0
                val nombreTipo = nombreDeTipo(tipo).let { if (it == "función" && padreContenedor) "método" else it }
                val fin = (o["range"] as? JsonObject)?.get("end")?.jsonObject?.get("line")?.jsonPrimitive?.intOrNull
                salida += Simbolo(nombre, nombreTipo, linea, columna, nivel).let { if (fin != null) it.conFin(fin) else it }
                recorrer(o["children"], nivel + 1, tipo == 5 || tipo == 11 || tipo == 23)
            }
        }
        recorrer(r, 0, false)
        return salida.sortedWith(compareBy({ it.linea }, { it.columna }))
    }

    private fun posicion(c: ClienteLsp, ruta: String, linea: Int, columna: Int): JsonObject = buildJsonObject {
        putJsonObject("textDocument") { put("uri", uri(c, ruta)) }
        putJsonObject("position") {
            put("line", linea)
            put("character", columna)
        }
    }

    /** Ediciones de un `WorkspaceEdit` que son de [ruta] (`changes` o `documentChanges`). */
    private fun edicionesDelDocumento(c: ClienteLsp, ruta: String, edit: JsonElement?): List<EdicionTexto> {
        val o = edit as? JsonObject ?: return emptyList()
        val resultado = mutableListOf<EdicionTexto>()
        (o["changes"] as? JsonObject)?.forEach { (u, lista) -> if (rutaRelativa(c, u) == ruta) resultado += edicionesDe(lista) }
        (o["documentChanges"] as? JsonArray)?.forEach { cambio ->
            val x = cambio as? JsonObject ?: return@forEach
            val u = x["textDocument"]?.jsonObject?.get("uri")?.jsonPrimitive?.contentOrNull ?: return@forEach
            if (rutaRelativa(c, u) == ruta) resultado += edicionesDe(x["edits"])
        }
        return resultado
    }

    /** Ediciones que dan formato a todo [ruta] (Ruff). `null` si Ruff no está disponible o no contesta. */
    suspend fun formatear(ruta: String, texto: String? = null, tiempo: Duration = 8.seconds): List<EdicionTexto>? {
        if (!esPython(ruta)) return null
        val ruff = vivo("ruff") ?: return null
        sincronizar(ruta, texto)
        val respuesta = preguntar(ruff, "textDocument/formatting", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri(ruff, ruta)) }
            putJsonObject("options") {
                put("tabSize", 4)
                put("insertSpaces", true)
            }
        }, tiempo) ?: return null
        return edicionesDe(respuesta)
    }

    /** Ediciones de Ruff que ordenan los imports de [ruta]. */
    suspend fun ordenarImports(ruta: String, texto: String? = null, tiempo: Duration = 8.seconds): List<EdicionTexto>? =
        accionDeCodigo(ruta, texto, "source.organizeImports", tiempo)

    /** Ediciones de Ruff que arreglan todo lo que se puede arreglar solo (imports sin usar…). */
    suspend fun arreglarTodo(ruta: String, texto: String? = null, tiempo: Duration = 8.seconds): List<EdicionTexto>? =
        accionDeCodigo(ruta, texto, "source.fixAll", tiempo)

    private suspend fun accionDeCodigo(ruta: String, texto: String?, tipo: String, tiempo: Duration): List<EdicionTexto>? {
        if (!esPython(ruta)) return null
        val ruff = vivo("ruff") ?: return null
        sincronizar(ruta, texto)
        val respuesta = preguntar(ruff, "textDocument/codeAction", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri(ruff, ruta)) }
            putJsonObject("range") {
                putJsonObject("start") { put("line", 0); put("character", 0) }
                putJsonObject("end") { put("line", 0); put("character", 0) }
            }
            putJsonObject("context") {
                putJsonArray("diagnostics") {}
                putJsonArray("only") { add(tipo) }
            }
        }, tiempo) ?: return null
        return (respuesta as? JsonArray).orEmpty().flatMap { edicionesDelDocumento(ruff, ruta, (it as? JsonObject)?.get("edit")) }
    }

    /**
     * Si cambió el `.venv` (se creó, o se instaló o quitó algún paquete), reinicia Pyrefly: uno ya en
     * marcha no ve los paquetes nuevos. Se llama al terminar cualquier proceso; si el entorno no
     * cambió no hace nada. Ruff no se toca.
     */
    fun refrescarEntorno() {
        reinicioPendiente?.cancel()
        reinicioPendiente = alcance.launch {
            delay(700.milliseconds) // varios procesos seguidos (uv sync, uv run…) cuentan como uno
            comprobarEntorno()
        }
    }

    private suspend fun comprobarEntorno() {
        val actual = huella()
        val cambio = cerrojo.withLock {
            if (tiposEnMarcha() == null || actual == huellaEntorno) return@withLock false
            huellaEntorno = actual
            true
        }
        if (cambio) cerrojo.withLock { tiposEnMarcha() }?.let { reiniciarServidor(it) }
    }

    /** Resumen barato del `.venv`: cuándo cambiaron `pyvenv.cfg` y `site-packages`, y cuántas entradas tiene. */
    private suspend fun huella(): String? {
        val venv = runCatching { archivos.listar("$proyecto/.venv") }.getOrNull() ?: return null
        val cfg = venv.firstOrNull { it.nombre == "pyvenv.cfg" }?.modificado
        val python = runCatching { archivos.listar("$proyecto/.venv/lib") }.getOrNull()
            ?.firstOrNull { it.nombre.startsWith("python") }?.nombre
        val sitio = python?.let {
            runCatching { archivos.listar("$proyecto/.venv/lib/$it") }.getOrNull()?.firstOrNull { e -> e.nombre == "site-packages" }
        }
        val contenido = sitio?.let { runCatching { archivos.listar("$proyecto/.venv/lib/$python/site-packages").size }.getOrNull() }
        return "cfg=$cfg;sitio=${sitio?.modificado};n=$contenido"
    }

    private suspend fun reiniciarServidor(nombre: String) {
        val viejo = cerrojo.withLock { clientes.remove(nombre)?.also { porServidor.remove(nombre) } }
        viejo?.let { dejar(it) }
        publicarDiagnosticos()
        if (cerrojo.withLock { docs.isNotEmpty() }) asegurarArranque()
    }

    /**
     * Vuelve a intentar arrancar lo que falte (p. ej. tras instalar «Ayuda para Python» o si se
     * cerró varias veces). No hace nada si ya está todo en marcha o no hay ningún .py abierto.
     */
    fun reintentar() {
        alcance.launch {
            val hayDocs = cerrojo.withLock {
                noInstalados.clear()
                fallidos.clear()
                reintentos.clear()
                docs.isNotEmpty()
            }
            if (!hayDocs) return@launch
            // Si se instaló Pyright con Pyrefly en marcha (el caso de quien venía de la 1.3), se cambia.
            val enMarcha = cerrojo.withLock { tiposEnMarcha() }
            val preferido = candidatosTipos().first()
            if (enMarcha != null && enMarcha != preferido && complementoInstalado(preferido)) {
                reiniciar()
                return@launch
            }
            if (_estado.value is EstadoAyuda.NoInstalada || _estado.value is EstadoAyuda.Fallo) _estado.value = EstadoAyuda.Inactiva
            asegurarArranque()
        }
    }

    /** Si el complemento [id] (pyright, pyrefly, ruff) está instalado según el puente; `false` si no se sabe. */
    private suspend fun complementoInstalado(id: String): Boolean = runCatching {
        canal.llamar("paquetes.catalogo")["lenguajes"]!!.jsonArray
            .flatMap { it.jsonObject["complementos"]?.jsonArray.orEmpty() }
            .any { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull == id && it.jsonObject["instalado"]?.jsonPrimitive?.booleanOrNull == true }
    }.getOrDefault(false)

    /** Para los servidores (al salir del proyecto). */
    suspend fun detener() {
        trabajos.forEach { it.cancel() }
        arranque?.cancel()
        val lista = cerrojo.withLock {
            docs.clear()
            synchronized(pendientes) { pendientes.clear() }
            clientes.values.toList().also { clientes.clear() }
        }
        lista.forEach { dejar(it) }
        _estado.value = EstadoAyuda.Inactiva
    }

    /** Para un cliente y deja de escucharlo. */
    private suspend fun dejar(c: ClienteLsp) {
        cerrojo.withLock { escuchas.remove(c) }?.cancel()
        runCatching { c.detener() }
    }

    // --- Arranque ---------------------------------------------------------

    /** Lo que hay que arrancar: el primer motor de tipos instalado (si no hay ninguno en marcha) y Ruff. */
    private fun faltan(): List<String> = buildList {
        if (tiposEnMarcha() == null) candidatosTipos().firstOrNull { it !in noInstalados && it !in fallidos }?.let(::add)
        if (ESTILO !in clientes && ESTILO !in noInstalados) add(ESTILO)
    }

    /** Arranca los servidores que falten (cada uno por su cuenta: si muere uno, el otro sigue). */
    private suspend fun asegurarArranque() {
        // Un arranque ya en marcha tiene su lista de pendientes de antes: si mientras tanto se quitó
        // un servidor (p. ej. Pyrefly se reinició al cambiar el .venv), hace falta otra vuelta.
        repeat(3) {
            val trabajo = cerrojo.withLock {
                if (faltan().isEmpty()) return
                arranque?.takeIf { it.isActive } ?: alcance.launch { arrancar() }.also { arranque = it }
            }
            trabajo.join()
        }
    }

    /**
     * La conexión con el puente se cayó y volvió. Si el puente conservó los servidores (Pyright, Ruff…) se
     * reanudan sin arrancar nada (arrancarlos de nuevo es justo lo que más carga al teléfono); a los que ya
     * no existen se los da de baja y se arrancan de nuevo. Se reenvían los textos para refrescar los problemas.
     */
    private suspend fun recuperarTrasCaida() {
        val vivos = runCatching {
            canal.llamar("lsp.reanudar", buildJsonObject { put("cliente_id", clienteId) })["servidores"]!!.jsonArray
                .mapNotNull { it.jsonObject["lsp_id"]?.jsonPrimitive?.contentOrNull }.toSet()
        }.getOrNull()
        if (vivos == null || vivos.isEmpty()) { // puente sin «reanudar», fallo o servidores ya apagados: como siempre
            reiniciar()
            return
        }
        val (conservados, perdidos) = cerrojo.withLock { clientes.values.toList().partition { it.lspId in vivos } }
        // Un servidor que el puente conserva pero la app no conoce (la caída pilló un `lsp.iniciar` en vuelo) se
        // pararía solo tras la gracia, pero entretanto serían dos motores de tipos a la vez: se detiene ya.
        // Si hay un arranque en marcha, el servidor que se está inicializando aún no está en `clientes`: no se toca.
        if (arranque?.isActive != true) {
            val conocidos = cerrojo.withLock { clientes.values.mapNotNull { it.lspId }.toSet() }
            (vivos - conocidos).forEach { id ->
                runCatching { canal.llamar("lsp.detener", buildJsonObject { put("lsp_id", id) }) }
            }
        }
        if (perdidos.isNotEmpty()) {
            cerrojo.withLock { perdidos.forEach { clientes.remove(it.servidor); porServidor.remove(it.servidor) } }
            perdidos.forEach { dejar(it) }
            cerrojo.withLock { _motor.value = tiposEnMarcha() }
            publicarDiagnosticos()
        }
        conservados.forEach { c -> runCatching { refrescar(c) } }
        if (cerrojo.withLock { docs.isNotEmpty() }) asegurarArranque()
    }

    /** Vuelve a mandar la configuración y el texto de cada documento a un servidor reanudado (se pudo perder algo en la caída). */
    private suspend fun refrescar(c: ClienteLsp) {
        runCatching { c.avisar("workspace/didChangeConfiguration", buildJsonObject { putJsonObject("settings") {} }) }
        val textos = cerrojo.withLock { docs.map { (ruta, d) -> d.version++; Triple(ruta, d.texto, d.version) } }
        for ((ruta, texto, version) in textos) {
            runCatching {
                c.avisar("textDocument/didChange", buildJsonObject {
                    putJsonObject("textDocument") {
                        put("uri", uri(c, ruta))
                        put("version", version)
                    }
                    putJsonArray("contentChanges") { addJsonObject { put("text", texto) } }
                })
            }
        }
    }

    private suspend fun reiniciar() {
        val viejos = cerrojo.withLock {
            noInstalados.clear()
            fallidos.clear()
            _motor.value = null
            clientes.values.toList().also { clientes.clear(); porServidor.clear() }
        }
        viejos.forEach { dejar(it) }
        publicarDiagnosticos()
        _estado.value = EstadoAyuda.Inactiva
        if (cerrojo.withLock { docs.isNotEmpty() }) asegurarArranque()
    }

    private suspend fun arrancar() {
        if (cerrojo.withLock { clientes.isEmpty() }) _estado.value = EstadoAyuda.Arrancando
        var fallo: String? = null
        val intentados = mutableSetOf<String>()
        // Si Pyright no está instalado se prueba Pyrefly en la misma vuelta.
        while (true) {
            // De uno en uno: si Pyright no está, el siguiente en salir es Pyrefly (antes que Ruff).
            val nombre = cerrojo.withLock { faltan() }.firstOrNull { it !in intentados } ?: break
            run {
                intentados += nombre
                if (nombre in TIPOS) {
                    val h = huella()
                    cerrojo.withLock { huellaEntorno = h }
                }
                val c = ClienteLsp(canal, nombre, proyecto, alcance, clienteId) { metodo, params -> responder(nombre, metodo, params) }
                try {
                    c.iniciar(inicializar = { ruta -> parametrosDeInicio(ruta, nombre) })
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ErrorPuente) {
                    if (e.codigo == "NO_INSTALADO") {
                        cerrojo.withLock {
                            noInstalados += nombre
                            mensajeNoInstalado = e.message
                        }
                    } else {
                        fallo = e.message
                        if (nombre in TIPOS) cerrojo.withLock { fallidos += nombre }
                    }
                    runCatching { c.detener() }
                    return@run
                } catch (e: Exception) {
                    fallo = "$nombre no arrancó: ${e.message}"
                    if (nombre in TIPOS) cerrojo.withLock { fallidos += nombre }
                    runCatching { c.detener() }
                    return@run
                }
                // Si mientras arrancaba se eligió otro motor (o ya hay uno), este sobra.
                val sobra = cerrojo.withLock {
                    nombre in TIPOS && (tiposEnMarcha() != null || candidatosTipos().firstOrNull { it !in noInstalados && it !in fallidos } != nombre)
                }
                if (sobra) {
                    runCatching { c.detener() }
                    return@run
                }
                escuchar(c)
                val abiertos = cerrojo.withLock {
                    clientes[nombre] = c
                    inicios[nombre] = System.currentTimeMillis()
                    docs.keys.toList()
                }
                abiertos.forEach { ruta -> runCatching { abrirEn(c, ruta) } }
            }
        }
        val (hay, todosFaltan, mensaje) = cerrojo.withLock {
            _motor.value = tiposEnMarcha()
            Triple(clientes.isNotEmpty(), noInstalados.containsAll(TIPOS + ESTILO), mensajeNoInstalado)
        }
        _estado.value = when {
            hay -> EstadoAyuda.Lista
            todosFaltan -> EstadoAyuda.NoInstalada(
                "Para tener sugerencias y errores en Python instala Pyright y Ruff en Ajustes → Lenguajes → Python.",
            )
            else -> EstadoAyuda.Fallo(fallo ?: "No se pudo iniciar la ayuda para Python.")
        }
    }

    private suspend fun escuchar(c: ClienteLsp) {
        // Sin esperar a que el despachador los ponga en marcha: el primer aviso puede llegar enseguida.
        val trabajo = alcance.launch(start = CoroutineStart.UNDISPATCHED) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                c.notificaciones.collect { n ->
                    if (n.metodo == "textDocument/publishDiagnostics") n.params?.jsonObject?.let { recibirDiagnosticos(c, it) }
                }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                c.terminado.collect { muerto -> if (muerto) alcance.launch { alMorir(c) } }
            }
        }
        cerrojo.withLock { escuchas[c] = trabajo }
    }

    private suspend fun alMorir(c: ClienteLsp) {
        val seguia = cerrojo.withLock {
            escuchas.remove(c)?.cancel()
            if (clientes[c.servidor] === c) {
                clientes.remove(c.servidor)
                porServidor.remove(c.servidor)
                _motor.value = tiposEnMarcha()
                true
            } else {
                false
            }
        }
        if (!seguia) return
        publicarDiagnosticos()
        // Se vuelve a arrancar (p. ej. si Android lo mató por memoria), pero no sin fin: si se
        // cierra una y otra vez nada más arrancar, se deja y se avisa. Tras 2 min vivo, se olvida.
        val (otraVez, hayDocs) = cerrojo.withLock {
            val vivo = System.currentTimeMillis() - (inicios[c.servidor] ?: 0L)
            val n = if (vivo > 120_000) 0 else reintentos[c.servidor] ?: 0
            reintentos[c.servidor] = n + 1
            (n < MAX_REINTENTOS) to docs.isNotEmpty()
        }
        if (otraVez && hayDocs) {
            delay(1.seconds)
            asegurarArranque()
        } else if (!otraVez) {
            // Un motor de tipos que no se sostiene se deja y se prueba el otro (Pyright → Pyrefly).
            val hayOtro = cerrojo.withLock {
                if (c.servidor in TIPOS) {
                    fallidos += c.servidor
                    reintentos.remove(c.servidor)
                    faltan().any { it in TIPOS }
                } else {
                    false
                }
            }
            if (hayOtro && hayDocs) {
                asegurarArranque()
            } else if (cerrojo.withLock { clientes.isEmpty() }) {
                _estado.value = EstadoAyuda.Fallo("La ayuda para Python se cerró varias veces seguidas.")
            }
        }
    }

    private suspend fun abrirEn(c: ClienteLsp, ruta: String) {
        val (texto, version) = cerrojo.withLock { docs[ruta]?.let { it.texto to it.version } } ?: return
        c.avisar("textDocument/didOpen", buildJsonObject {
            putJsonObject("textDocument") {
                put("uri", uri(c, ruta))
                put("languageId", "python")
                put("version", version)
                put("text", texto)
            }
        })
    }

    private fun uri(c: ClienteLsp, ruta: String): String =
        uriDeArchivo("${c.ruta}/${ruta.removePrefix("$proyecto/")}")

    private fun rutaRelativa(c: ClienteLsp, uri: String): String? {
        val abs = rutaDeUri(uri) ?: return null
        val base = c.ruta ?: return null
        if (!abs.startsWith("$base/")) return null
        return "$proyecto/${abs.removePrefix("$base/")}"
    }

    private suspend fun parametrosDeInicio(ruta: String, servidor: String): JsonObject {
        val python = if (servidor in TIPOS) {
            val hay = runCatching { archivos.listar("$proyecto/.venv/bin").any { it.nombre == "python" } }.getOrDefault(false)
            if (hay) "$ruta/.venv/bin/python" else null
        } else {
            null
        }
        return construirParametrosDeInicio(ruta, servidor, python)
    }

    private fun construirParametrosDeInicio(ruta: String, servidor: String, python: String?): JsonObject = buildJsonObject {
        val raiz = uriDeArchivo(ruta)
        put("processId", JsonNull)
        put("rootUri", raiz)
        if (servidor == "pyrefly") {
            putJsonObject("initializationOptions") {
                // Sin «force-on» Pyrefly calla los errores de tipos si el proyecto no tiene pyrefly.toml.
                putJsonObject("pyrefly") { put("displayTypeErrors", "force-on") }
                putJsonObject("analysis") {
                    put("diagnosticMode", "openFilesOnly")
                    put("autoImportCompletions", true)
                }
                if (python != null) put("pythonPath", python)
            }
        }
        putJsonArray("workspaceFolders") {
            addJsonObject {
                put("uri", raiz)
                put("name", proyecto)
            }
        }
        putJsonObject("capabilities") {
            putJsonObject("workspace") {
                put("configuration", true)
                put("workspaceFolders", true)
                putJsonObject("didChangeConfiguration") { put("dynamicRegistration", false) }
            }
            putJsonObject("textDocument") {
                putJsonObject("synchronization") { put("didSave", false) }
                putJsonObject("completion") {
                    putJsonObject("completionItem") {
                        put("snippetSupport", false)
                        putJsonArray("documentationFormat") { add("plaintext") }
                    }
                }
                putJsonObject("publishDiagnostics") { put("relatedInformation", false) }
                putJsonObject("signatureHelp") {
                    putJsonObject("signatureInformation") {
                        putJsonArray("documentationFormat") { add("plaintext") }
                        putJsonObject("parameterInformation") { put("labelOffsets", true) }
                        put("activeParameterSupport", true)
                    }
                }
                putJsonObject("rename") { put("prepareSupport", true) }
                // Sin esto Pyrefly no contesta a documentSymbol (devuelve null).
                putJsonObject("documentSymbol") { put("hierarchicalDocumentSymbolSupport", true) }
            }
        }
    }

    /** Peticiones del servidor. Pyrefly pide `python`: se le da el Python del `.venv` si existe. */
    private suspend fun responder(servidor: String, metodo: String, params: JsonElement?): JsonElement = when (metodo) {
        "workspace/configuration" -> {
            val items = (params as? JsonObject)?.get("items")?.jsonArray.orEmpty()
            val secciones = items.map { it.jsonObject["section"]?.jsonPrimitive?.contentOrNull }
            val python = if ("python" in secciones) pythonDelVenv(servidor) else null
            val o = opciones()
            buildJsonArray {
                secciones.forEach { seccion ->
                    when {
                        // Pyright pide «python» y lee de ahí `python.analysis.*` (no pide esa sección aparte).
                        seccion == "python" && servidor == "pyright" -> addJsonObject {
                            if (python != null) put("pythonPath", python)
                            putJsonObject("analysis") { analisis(o) }
                        }
                        seccion == "python" && python != null -> addJsonObject { put("pythonPath", python) }
                        seccion == "python.analysis" && servidor == "pyright" -> addJsonObject { analisis(o) }
                        // Ordenar imports lo hace Ruff: así no salen dos acciones iguales.
                        seccion == "pyright" && servidor == "pyright" -> addJsonObject { put("disableOrganizeImports", true) }
                        else -> add(JsonNull)
                    }
                }
            }
        }
        "workspace/workspaceFolders" -> {
            val c = cerrojo.withLock { clientes[servidor] }
            buildJsonArray {
                c?.ruta?.let { r ->
                    addJsonObject {
                        put("uri", uriDeArchivo(r))
                        put("name", proyecto)
                    }
                }
            }
        }
        else -> JsonNull
    }

    /** La configuración «pro» de Pyright que sale de los ajustes. */
    private fun kotlinx.serialization.json.JsonObjectBuilder.analisis(o: OpcionesPython) {
        put("typeCheckingMode", o.nivel)
        put("diagnosticMode", if (o.todoElProyecto) "workspace" else "openFilesOnly")
        put("autoImportCompletions", true)
        put("autoSearchPaths", true)
        put("useLibraryCodeForTypes", true)
    }

    private suspend fun pythonDelVenv(servidor: String): String? {
        val hay = runCatching { archivos.listar("$proyecto/.venv/bin").any { it.nombre == "python" } }.getOrDefault(false)
        if (!hay) return null
        val base = cerrojo.withLock { clientes[servidor]?.ruta } ?: return null
        return "$base/.venv/bin/python"
    }

    // --- Diagnósticos -------------------------------------------------------

    private suspend fun recibirDiagnosticos(c: ClienteLsp, params: JsonObject) {
        val ruta = params["uri"]?.jsonPrimitive?.contentOrNull?.let { rutaRelativa(c, it) } ?: return
        // Pyright manda un aviso por archivo del proyecto: se lee fuera del hilo principal.
        val lista = withContext(Dispatchers.Default) { (params["diagnostics"] as? JsonArray).orEmpty().mapNotNull { diagnostico(it) } }
        cerrojo.withLock {
            // Con «revisar todo el proyecto», Pyright avisa también de archivos cerrados.
            val deProyecto = c.servidor == "pyright" && opciones().todoElProyecto && !esAjena(ruta)
            if (ruta !in docs && !deProyecto) return
            val actual = porServidor.getOrPut(c.servidor) { mutableMapOf() }
            if (lista.isEmpty()) actual.remove(ruta) else actual[ruta] = lista
        }
        publicarDiagnosticos()
    }

    private fun publicarDiagnosticos() {
        senalDiagnosticos.trySend(Unit)
    }

    /** Junta los problemas de todos los servidores (fuera del hilo principal) y los publica. */
    private suspend fun juntarDiagnosticos() {
        val juntos = cerrojo.withLock {
            withContext(Dispatchers.Default) {
                val r = mutableMapOf<String, List<Diagnostico>>()
                porServidor.values.forEach { m -> m.forEach { (ruta, l) -> r[ruta] = r[ruta].orEmpty() + l } }
                r.mapValues { (_, l) -> l.sortedWith(compareBy({ it.linea }, { it.columna })) }
            }
        }
        _diagnosticos.update { juntos }
    }
}

private fun diagnostico(e: JsonElement): Diagnostico? = runCatching {
    val d = e.jsonObject
    val rango = d["range"]!!.jsonObject
    val ini = rango["start"]!!.jsonObject
    val fin = rango["end"]!!.jsonObject
    // Las pistas (severidad 4, p. ej. «Import may be unused») repiten lo que ya dice Ruff.
    if (d["severity"]?.jsonPrimitive?.intOrNull == 4) return@runCatching null
    Diagnostico(
        linea = ini["line"]!!.jsonPrimitive.intOrNull!!,
        columna = ini["character"]!!.jsonPrimitive.intOrNull!!,
        lineaFin = fin["line"]!!.jsonPrimitive.intOrNull!!,
        columnaFin = fin["character"]!!.jsonPrimitive.intOrNull!!,
        severidad = when (d["severity"]?.jsonPrimitive?.intOrNull) {
            2 -> Severidad.AVISO
            3 -> Severidad.INFO
            else -> Severidad.ERROR
        },
        // Los servidores añaden detalles en líneas siguientes: basta la primera.
        mensaje = d["message"]!!.jsonPrimitive.content.lineSequence().first().trim(),
        fuente = d["source"]?.jsonPrimitive?.contentOrNull,
        codigo = d["code"]?.jsonPrimitive?.contentOrNull,
        crudo = d,
    )
}.getOrNull()

/** Convierte la respuesta de `textDocument/completion` (lista o `CompletionList`). */
fun sugerencias(resultado: JsonElement?): List<Sugerencia> {
    val items = when (resultado) {
        is JsonArray -> resultado
        is JsonObject -> resultado["items"] as? JsonArray ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
    }
    return items.mapNotNull { e ->
        runCatching {
            val i = e.jsonObject
            val etiqueta = i["label"]!!.jsonPrimitive.content
            val edicion = (i["textEdit"] as? JsonObject)?.get("newText")?.jsonPrimitive?.contentOrNull
            Sugerencia(
                etiqueta = etiqueta,
                insertar = edicion ?: i["insertText"]?.jsonPrimitive?.contentOrNull ?: etiqueta,
                detalle = i["detail"]?.jsonPrimitive?.contentOrNull,
                tipo = when (i["kind"]?.jsonPrimitive?.intOrNull) {
                    2 -> TipoSugerencia.METODO
                    3 -> TipoSugerencia.FUNCION
                    4 -> TipoSugerencia.FUNCION
                    5, 10 -> TipoSugerencia.PROPIEDAD
                    6, 21 -> TipoSugerencia.VARIABLE
                    7, 8 -> TipoSugerencia.CLASE
                    9 -> TipoSugerencia.MODULO
                    14 -> TipoSugerencia.PALABRA_CLAVE
                    else -> TipoSugerencia.OTRA
                },
                orden = i["sortText"]?.jsonPrimitive?.contentOrNull ?: etiqueta,
                filtro = i["filterText"]?.jsonPrimitive?.contentOrNull ?: etiqueta,
                ediciones = edicionesDe(i["additionalTextEdits"]),
            )
        }.getOrNull()
    }
}

/** Lista de `TextEdit` de LSP → [EdicionTexto] (ignora las mal formadas). */
fun edicionesDe(e: JsonElement?): List<EdicionTexto> =
    (e as? JsonArray).orEmpty().mapNotNull { x ->
        runCatching {
            val o = x.jsonObject
            val r = o["range"]!!.jsonObject
            val a = r["start"]!!.jsonObject
            val b = r["end"]!!.jsonObject
            EdicionTexto(
                a["line"]!!.jsonPrimitive.int,
                a["character"]!!.jsonPrimitive.int,
                b["line"]!!.jsonPrimitive.int,
                b["character"]!!.jsonPrimitive.int,
                o["newText"]!!.jsonPrimitive.content,
            )
        }.getOrNull()
    }

/** Un símbolo de cualquier archivo del proyecto (para «Ir a símbolo del proyecto»). */
data class SimboloProyecto(val nombre: String, val tipo: String, val ruta: String, val linea: Int, val columna: Int, val contenedor: String?)

/** Nombre en español de un `SymbolKind` de LSP. */
private fun nombreDeTipo(tipo: Int): String = when (tipo) {
    2 -> "módulo"
    5 -> "clase"
    6 -> "método"
    7 -> "propiedad"
    8 -> "campo"
    9 -> "constructor"
    10 -> "enum"
    11 -> "interfaz"
    12 -> "función"
    13 -> "variable"
    14 -> "constante"
    23 -> "estructura"
    else -> "símbolo"
}
