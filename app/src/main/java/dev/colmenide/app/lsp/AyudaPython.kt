package dev.colmenide.app.lsp

import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuente
import dev.colmenide.app.puente.ErrorPuente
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
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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
)

enum class TipoSugerencia { FUNCION, METODO, CLASE, VARIABLE, MODULO, PALABRA_CLAVE, PROPIEDAD, OTRA }

/** Una sugerencia de código de Pyright. */
data class Sugerencia(
    val etiqueta: String,
    val insertar: String,
    val detalle: String?,
    val tipo: TipoSugerencia,
    val orden: String,
    val filtro: String,
)

sealed interface EstadoAyuda {
    data object Inactiva : EstadoAyuda
    data object Arrancando : EstadoAyuda
    data object Lista : EstadoAyuda
    data class NoInstalada(val mensaje: String) : EstadoAyuda
    data class Fallo(val mensaje: String) : EstadoAyuda
}

private val SERVIDORES = listOf("pyright", "ruff")
private const val MAX_REINTENTOS = 3

/**
 * Ayuda para Python de un proyecto: Pyright (sugerencias y errores) y Ruff (errores), en Termux.
 * Los `.py` abiertos se mantienen sincronizados con los servidores; los diagnósticos de ambos se
 * juntan por archivo. Las rutas son relativas a la raíz del puente («proyecto/carpeta/a.py»).
 */
class AyudaPython(
    private val canal: CanalPuente,
    private val proyecto: String,
    private val alcance: CoroutineScope,
    private val retardoCambios: Duration = 150.milliseconds,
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
    private val porServidor = mutableMapOf<String, Map<String, List<Diagnostico>>>()
    private val senal = Channel<Unit>(Channel.CONFLATED)
    private var arranque: Job? = null
    private var clienteDelPuente: ClientePuente? = null
    /** Servidores que el puente dijo que no están instalados (hasta [reintentar]). */
    private val noInstalados = mutableSetOf<String>()
    private var mensajeNoInstalado: String? = null
    private val reintentos = mutableMapOf<String, Int>()
    private val inicios = mutableMapOf<String, Long>()

    private val _estado = MutableStateFlow<EstadoAyuda>(EstadoAyuda.Inactiva)
    val estado: StateFlow<EstadoAyuda> = _estado.asStateFlow()
    private val _diagnosticos = MutableStateFlow<Map<String, List<Diagnostico>>>(emptyMap())
    val diagnosticos: StateFlow<Map<String, List<Diagnostico>>> = _diagnosticos.asStateFlow()

    private val trabajos = mutableListOf<Job>()

    init {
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
                if (anterior != null && anterior !== c && _estado.value != EstadoAyuda.Inactiva) reiniciar()
            }
        }
        // Al terminar un proceso (▶, uv) puede haber paquetes nuevos en .venv: Pyright los vuelve a buscar.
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
            cerrojo.withLock { porServidor.replaceAll { _, m -> m - ruta } }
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
     * Sugerencias de Pyright en ([linea], [columna]) de [ruta], tal como las da el servidor (sin
     * filtrar). `null` si Pyright no está disponible o no contesta a tiempo.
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
        val pyright = cerrojo.withLock { clientes["pyright"] }?.takeIf { !it.terminado.value } ?: return null
        vaciar()
        val resultado = try {
            pyright.pedir("textDocument/completion", buildJsonObject {
                putJsonObject("textDocument") { put("uri", uri(pyright, ruta)) }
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

    /** Pide a Pyright que vuelva a leer la configuración (p. ej. tras crear `.venv` o instalar paquetes). */
    fun refrescarEntorno() {
        alcance.launch {
            val pyright = cerrojo.withLock { clientes["pyright"] } ?: return@launch
            runCatching { pyright.avisar("workspace/didChangeConfiguration", buildJsonObject { putJsonObject("settings") {} }) }
        }
    }

    /**
     * Vuelve a intentar arrancar lo que falte (p. ej. tras instalar «Ayuda para Python» o si se
     * cerró varias veces). No hace nada si ya está todo en marcha o no hay ningún .py abierto.
     */
    fun reintentar() {
        alcance.launch {
            val hayDocs = cerrojo.withLock {
                noInstalados.clear()
                reintentos.clear()
                docs.isNotEmpty()
            }
            if (!hayDocs) return@launch
            if (_estado.value is EstadoAyuda.NoInstalada || _estado.value is EstadoAyuda.Fallo) _estado.value = EstadoAyuda.Inactiva
            asegurarArranque()
        }
    }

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

    private fun faltan(): List<String> = SERVIDORES.filter { it !in clientes && it !in noInstalados }

    /** Arranca los servidores que falten (cada uno por su cuenta: si muere uno, el otro sigue). */
    private suspend fun asegurarArranque() {
        val trabajo = cerrojo.withLock {
            if (faltan().isEmpty()) return
            arranque?.takeIf { it.isActive } ?: alcance.launch { arrancar() }.also { arranque = it }
        }
        trabajo.join()
    }

    private suspend fun reiniciar() {
        val viejos = cerrojo.withLock {
            noInstalados.clear()
            clientes.values.toList().also { clientes.clear(); porServidor.clear() }
        }
        viejos.forEach { dejar(it) }
        publicarDiagnosticos()
        _estado.value = EstadoAyuda.Inactiva
        if (cerrojo.withLock { docs.isNotEmpty() }) asegurarArranque()
    }

    private suspend fun arrancar() {
        val (lista, ninguno) = cerrojo.withLock { faltan() to clientes.isEmpty() }
        if (ninguno) _estado.value = EstadoAyuda.Arrancando
        var fallo: String? = null
        for (nombre in lista) {
            val c = ClienteLsp(canal, nombre, proyecto, alcance) { metodo, params -> responder(nombre, metodo, params) }
            try {
                c.iniciar(::parametrosDeInicio)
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
                }
                runCatching { c.detener() }
                continue
            } catch (e: Exception) {
                fallo = "$nombre no arrancó: ${e.message}"
                runCatching { c.detener() }
                continue
            }
            escuchar(c)
            val abiertos = cerrojo.withLock {
                clientes[nombre] = c
                inicios[nombre] = System.currentTimeMillis()
                docs.keys.toList()
            }
            abiertos.forEach { ruta -> runCatching { abrirEn(c, ruta) } }
        }
        val (hay, todosFaltan, mensaje) = cerrojo.withLock { Triple(clientes.isNotEmpty(), noInstalados.size == SERVIDORES.size, mensajeNoInstalado) }
        _estado.value = when {
            hay -> EstadoAyuda.Lista
            todosFaltan -> EstadoAyuda.NoInstalada(mensaje ?: "No está instalada la ayuda para Python.")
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
        } else if (!otraVez && cerrojo.withLock { clientes.isEmpty() }) {
            _estado.value = EstadoAyuda.Fallo("La ayuda para Python se cerró varias veces seguidas.")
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

    private fun parametrosDeInicio(ruta: String): JsonObject = buildJsonObject {
        val raiz = uriDeArchivo(ruta)
        put("processId", JsonNull)
        put("rootUri", raiz)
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
            }
        }
    }

    /** Peticiones del servidor. Pyright pide `python.pythonPath`: el Python del `.venv` si existe. */
    private suspend fun responder(servidor: String, metodo: String, params: JsonElement?): JsonElement = when (metodo) {
        "workspace/configuration" -> {
            val items = (params as? JsonObject)?.get("items")?.jsonArray.orEmpty()
            val python = if (items.any { it.jsonObject["section"]?.jsonPrimitive?.contentOrNull == "python" }) pythonDelVenv(servidor) else null
            buildJsonArray {
                items.forEach { item ->
                    if (item.jsonObject["section"]?.jsonPrimitive?.contentOrNull == "python" && python != null) {
                        addJsonObject { put("pythonPath", python) }
                    } else {
                        add(JsonNull)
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

    private suspend fun pythonDelVenv(servidor: String): String? {
        val hay = runCatching { archivos.listar("$proyecto/.venv/bin").any { it.nombre == "python" } }.getOrDefault(false)
        if (!hay) return null
        val base = cerrojo.withLock { clientes[servidor]?.ruta } ?: return null
        return "$base/.venv/bin/python"
    }

    // --- Diagnósticos -------------------------------------------------------

    private suspend fun recibirDiagnosticos(c: ClienteLsp, params: JsonObject) {
        val ruta = params["uri"]?.jsonPrimitive?.contentOrNull?.let { rutaRelativa(c, it) } ?: return
        val lista = (params["diagnostics"] as? JsonArray).orEmpty().mapNotNull { diagnostico(it) }
        cerrojo.withLock {
            if (ruta !in docs) return
            val actual = porServidor[c.servidor].orEmpty()
            porServidor[c.servidor] = if (lista.isEmpty()) actual - ruta else actual + (ruta to lista)
        }
        publicarDiagnosticos()
    }

    private suspend fun publicarDiagnosticos() {
        val juntos = cerrojo.withLock {
            val r = mutableMapOf<String, List<Diagnostico>>()
            porServidor.values.forEach { m -> m.forEach { (ruta, l) -> r[ruta] = r[ruta].orEmpty() + l } }
            r.mapValues { (_, l) -> l.sortedWith(compareBy({ it.linea }, { it.columna })) }
        }
        _diagnosticos.update { juntos }
    }
}

private fun diagnostico(e: JsonElement): Diagnostico? = runCatching {
    val d = e.jsonObject
    val rango = d["range"]!!.jsonObject
    val ini = rango["start"]!!.jsonObject
    val fin = rango["end"]!!.jsonObject
    Diagnostico(
        linea = ini["line"]!!.jsonPrimitive.intOrNull!!,
        columna = ini["character"]!!.jsonPrimitive.intOrNull!!,
        lineaFin = fin["line"]!!.jsonPrimitive.intOrNull!!,
        columnaFin = fin["character"]!!.jsonPrimitive.intOrNull!!,
        severidad = when (d["severity"]?.jsonPrimitive?.intOrNull) {
            2 -> Severidad.AVISO
            3, 4 -> Severidad.INFO
            else -> Severidad.ERROR
        },
        // Pyright añade detalles en líneas siguientes (con espacios duros): basta la primera.
        mensaje = d["message"]!!.jsonPrimitive.content.lineSequence().first().trim(),
        fuente = d["source"]?.jsonPrimitive?.contentOrNull,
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
            )
        }.getOrNull()
    }
}
