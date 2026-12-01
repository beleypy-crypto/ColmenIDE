package dev.colmenide.app.espacio

import kotlinx.coroutines.flow.drop
import dev.colmenide.app.lsp.OpcionesPython
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.colmenide.app.Aplicacion
import dev.colmenide.app.archivos.ArchivosRemotos
import dev.colmenide.app.archivos.Busqueda
import dev.colmenide.app.archivos.Indice
import dev.colmenide.app.archivos.TipoEntrada
import dev.colmenide.app.archivos.OpcionesBusqueda
import dev.colmenide.app.lsp.AyudaPython
import dev.colmenide.app.lsp.planInstalarPaquete
import dev.colmenide.app.lsp.EstadoAyuda
import dev.colmenide.app.ejecucion.planEntornoPython
import dev.colmenide.app.terminal.SesionesRemotas
import dev.colmenide.app.terminal.TipoSesion
import dev.colmenide.app.ejecucion.PlanEjecucion
import dev.colmenide.app.ejecucion.detectarEjecucion
import dev.colmenide.app.proyectos.InicioViewModel
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Estado del proyecto abierto: árbol, pestañas, documentos y vigilancia de cambios. Uno por Activity. */
class EspacioViewModel(
    private val canal: CanalPuente,
    private val borradores: Borradores,
    retardoGuardado: Duration = 1500.milliseconds,
    io: CoroutineContext = Dispatchers.IO,
    /** Ajustes de Python (Ajustes → Python); al cambiar se aplican sin reabrir el proyecto. */
    private val opcionesPython: StateFlow<OpcionesPython> = MutableStateFlow(OpcionesPython()),
) : ViewModel() {
    private val archivos = ArchivosRemotos(canal)
    private val sesiones = SesionesRemotas(canal)
    private val guardado = GuardadoDocumentos(archivos, borradores, viewModelScope, retardoGuardado = retardoGuardado, io = io)

    private val _proyecto = MutableStateFlow<String?>(null)
    val proyecto: StateFlow<String?> = _proyecto.asStateFlow()
    private val _arbol = MutableStateFlow<List<Nodo>>(emptyList())
    val arbol: StateFlow<List<Nodo>> = _arbol.asStateFlow()
    private val _pestanas = MutableStateFlow(Pestanas())
    val pestanas: StateFlow<Pestanas> = _pestanas.asStateFlow()
    val documentos: StateFlow<Map<String, Documento>> = guardado.documentos
    private val _noEditables = MutableStateFlow<Map<String, String>>(emptyMap())
    /** Pestañas de archivos que no se pueden editar (ruta → motivo). */
    val noEditables: StateFlow<Map<String, String>> = _noEditables.asStateFlow()
    private val _aviso = MutableStateFlow<String?>(null)
    val aviso: StateFlow<String?> = _aviso.asStateFlow()
    /** Cuánto ocupa el panel de terminales (se conserva al ir a la vista previa, Git o Puente). */
    val panel = MutableStateFlow(Panel.OCULTO)
    /** Pestaña del panel de abajo; vive aquí (como [panel]) para no perderse al ir a Git o a la vista previa y volver. */
    val pestanaInferior = MutableStateFlow(PestanaInferior.TERMINAL)
    private val _arbolCargado = MutableStateFlow(false)
    val arbolCargado: StateFlow<Boolean> = _arbolCargado.asStateFlow()
    private val io = Dispatchers.IO.limitedParallelism(1)
    /**
     * Para terminar de cerrar (guardar, parar Pyrefly y Ruff) aunque el ViewModel ya no exista:
     * en onCleared viewModelScope ya está cancelado y no ejecutaría nada.
     */
    private val alcanceCierre = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _ayuda = MutableStateFlow<AyudaPython?>(null)
    /** Sugerencias y errores de Python del proyecto abierto (Pyrefly y Ruff en Termux). */
    val ayuda: StateFlow<AyudaPython?> = _ayuda.asStateFlow()

    private var arbolActual: ArbolArchivos? = null
    private var trabajos: List<Job> = emptyList()
    @Volatile private var vigilancia: String? = null

    fun abrirProyecto(nombre: String) {
        if (_proyecto.value == nombre) return
        cerrarProyecto()
        _proyecto.value = nombre
        val arbol = ArbolArchivos(nombre, archivos::listar)
        arbolActual = arbol
        val ayuda = AyudaPython(canal, nombre, viewModelScope, opciones = { opcionesPython.value })
        _ayuda.value = ayuda
        trabajos = listOf(
            viewModelScope.launch { seguirDocumentos(nombre, ayuda) },
            viewModelScope.launch {
                var avisado = false
                ayuda.estado.collect {
                    val texto = when (it) {
                        is EstadoAyuda.NoInstalada -> "Para tener sugerencias y errores al escribir Python, instala " +
                            "Pyright y Ruff en Ajustes → Lenguajes → Python."
                        is EstadoAyuda.Lista -> if (ayuda.motor.value == null) {
                            "Solo está Ruff: faltan las sugerencias y los tipos. Instala Pyright o Pyrefly en Ajustes → Lenguajes → Python."
                        } else {
                            null
                        }
                        is EstadoAyuda.Fallo -> "La ayuda para Python no funciona ahora: ${it.mensaje} " +
                            "Se volverá a intentar al volver a este proyecto."
                        else -> null
                    }
                    if (texto != null && !avisado) {
                        avisado = true
                        _aviso.value = texto
                    }
                }
            },
            viewModelScope.launch { opcionesPython.drop(1).collect { ayuda.reconfigurar() } },
            viewModelScope.launch { arbol.nodos.collect { _arbol.value = it } },
            viewModelScope.launch { arbol.cargado.collect { _arbolCargado.value = it } },
            // Con cada conexión nueva: vigilar de nuevo, recargar el árbol, comprobar los archivos
            // abiertos (pudieron cambiar mientras no había conexión) y reintentar lo no guardado.
            viewModelScope.launch {
                canal.clientes.collect {
                    intentar {
                        vigilancia = archivos.vigilar(nombre, 1.0)
                        arbol.refrescar(emptyList(), todo = true)
                    }
                    guardado.documentos.value.keys.filter { estaDentro(it, nombre) }.forEach { intentar { guardado.cambioExterno(it) } }
                    intentar { guardado.guardarTodo() }
                }
            },
            viewModelScope.launch {
                canal.eventos.collect { evento ->
                    if (evento.nombre != "archivos.cambio") return@collect
                    if (evento.params["vigilancia_id"]?.jsonPrimitive?.content != vigilancia) return@collect
                    val rutas = evento.params["rutas"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
                    val truncado = evento.params["truncado"]?.jsonPrimitive?.booleanOrNull == true
                    intentar { arbol.refrescar(rutas, todo = truncado) }
                    val abiertas = guardado.documentos.value.keys
                    _ayuda.value?.archivosCambiaron(rutas)
                    val afectadas = if (truncado) abiertas else abiertas.filter { it in rutas }
                    afectadas.forEach { intentar { guardado.cambioExterno(it) } }
                }
            },
            viewModelScope.launch {
                intentar { arbol.cargar() }
                // Cambios sin guardar de este proyecto que quedaron en el teléfono (p. ej. Android
                // cerró la app): se reabren sus pestañas, avisando de que se recuperaron.
                val pendientes = runCatching { withContext(io) { borradores.listarBajo(nombre) } }.getOrDefault(emptyList())
                pendientes.forEach { abrirAhora(it.ruta) }
            },
        )
    }

    /** Pasa a la ayuda los .py del proyecto: abiertos, cambiados (por el editor o el disco) y cerrados. */
    private suspend fun seguirDocumentos(nombre: String, ayuda: AyudaPython) {
        var vistos = emptyMap<String, String>()
        var entornoRevisado = false
        guardado.documentos.collect { docs ->
            val actuales = docs.filterKeys { estaDentro(it, nombre) && it.endsWith(".py") }.mapValues { it.value.texto }
            if (actuales.isNotEmpty() && !entornoRevisado) {
                entornoRevisado = true
                viewModelScope.launch { asegurarEntorno(nombre) }
            }
            actuales.forEach { (ruta, texto) ->
                val antes = vistos[ruta]
                if (antes == null) ayuda.abrir(ruta, texto) else if (antes !== texto) ayuda.cambiar(ruta, texto)
            }
            (vistos.keys - actuales.keys).forEach { ayuda.cerrar(it) }
            vistos = actuales
        }
    }

    /**
     * Un proyecto con .py y sin `.venv` lo recibe, en silencio (Pyrefly y ▶ lo usan): se crea con uv
     * y, si el proyecto declara dependencias (`pyproject.toml` o `requirements.txt`), se instalan.
     */
    private suspend fun asegurarEntorno(nombre: String) {
        runCatching {
            val raiz = archivos.listar(nombre).map { it.nombre }.toSet()
            if (".venv" in raiz) return@runCatching
            val pyproject = if ("pyproject.toml" in raiz) runCatching { archivos.leer(archivos.unir(nombre, "pyproject.toml")).texto }.getOrNull() else null
            val plan = planEntornoPython(raiz) { if (it == "pyproject.toml") pyproject else null } ?: return@runCatching
            sesiones.abrir(TipoSesion.PROCESO, cwd = nombre, comando = plan.comando)
        }
    }

    private class Cierre(val abiertas: List<String>, val vigilancia: String?)

    /** Suelta el proyecto abierto (la pantalla queda vacía al momento) y devuelve lo que falta cerrar. */
    private fun soltarProyecto(): Cierre? {
        if (_proyecto.value == null) return null
        trabajos.forEach { it.cancel() }
        trabajos = emptyList()
        val cierre = Cierre(_pestanas.value.abiertas, vigilancia)
        vigilancia = null
        _ayuda.value?.let { a -> alcanceCierre.launch { a.detener() } }
        _ayuda.value = null
        _proyecto.value = null
        arbolActual = null
        _arbol.value = emptyList()
        _arbolCargado.value = false
        _pestanas.value = Pestanas()
        _noEditables.value = emptyMap()
        _aviso.value = null
        return cierre
    }

    /** Guarda y cierra los documentos (si no se pudo guardar, el borrador se queda) y deja de vigilar. */
    private suspend fun terminarCierre(c: Cierre) {
        c.abiertas.forEach { runCatching { guardado.cerrar(it) } }
        if (c.vigilancia != null) runCatching { archivos.dejarDeVigilar(c.vigilancia) }
    }

    fun cerrarProyecto() {
        val c = soltarProyecto() ?: return
        alcanceCierre.launch { terminarCierre(c) }
    }

    /** El proyecto se va a renombrar o borrar desde Inicio: si es el abierto, se cierra y se espera a guardarlo. */
    suspend fun olvidarProyecto(nombre: String) {
        if (_proyecto.value != nombre) return
        soltarProyecto()?.let { terminarCierre(it) }
    }

    fun abrirArchivo(ruta: String) {
        val anterior = _pestanas.value.activa
        viewModelScope.launch {
            if (anterior != null && anterior != ruta) intentar { guardado.guardar(anterior) }
            abrirAhora(ruta)
        }
    }

    private suspend fun abrirAhora(ruta: String) = intentar {
        when (val apertura = guardado.abrir(ruta)) {
            is Apertura.Abierto -> _noEditables.update { it - ruta }
            is Apertura.NoEditable -> _noEditables.update { it + (ruta to apertura.motivo) }
        }
        _pestanas.update { it.abrir(ruta) }
    }

    fun activar(ruta: String) {
        val anterior = _pestanas.value.activa
        _pestanas.update { it.activar(ruta) }
        if (anterior != null && anterior != ruta) viewModelScope.launch { intentar { guardado.guardar(anterior) } }
    }

    fun cerrarPestana(ruta: String) {
        _pestanas.update { it.cerrar(ruta) }
        _noEditables.update { it - ruta }
        viewModelScope.launch { intentar { guardado.cerrar(ruta) } }
    }

    fun editar(ruta: String, texto: String) = guardado.editar(ruta, texto)

    fun guardar(ruta: String? = _pestanas.value.activa) {
        if (ruta != null) viewModelScope.launch { intentar { guardado.guardar(ruta) } }
    }

    fun guardarTodo() {
        viewModelScope.launch { intentar { guardado.guardarTodo() } }
    }

    fun resolver(ruta: String, conservarMio: Boolean) {
        viewModelScope.launch { intentar { guardado.resolver(ruta, conservarMio) } }
    }

    fun descartarRecuperado(ruta: String) = guardado.descartarRecuperado(ruta)

    /** Guarda todo y decide qué ejecuta ▶ (§6.4). `null` y un aviso si no hay nada que ejecutar. */
    suspend fun prepararEjecucion(): PlanEjecucion? {
        val nombre = _proyecto.value ?: return null
        var plan: PlanEjecucion? = null
        intentar {
            guardado.guardarTodo()
            val raiz = archivos.listar(nombre).map { it.nombre }.toSet()
            val contenidos = mutableMapOf<String, String?>()
            for (n in ARCHIVOS_DE_CONFIGURACION) {
                if (n in raiz) contenidos[n] = runCatching { archivos.leer(archivos.unir(nombre, n)).texto }.getOrNull()
            }
            val activo = _pestanas.value.activa?.takeIf { estaDentro(it, nombre) }?.removePrefix("$nombre/")
            plan = detectarEjecucion(raiz, activo) { contenidos[it] }
            if (plan == null) {
                _aviso.value = "No sé cómo ejecutar este proyecto. Abre el archivo que quieres ejecutar o crea " +
                    "colmenide.json con {\"ejecutar\": \"tu comando\"}."
            }
        }
        return plan
    }

    /** Cómo instalar [paquete] en el proyecto abierto con uv (`uv add` o `uv pip install`). */
    suspend fun planInstalar(paquete: String): PlanEjecucion? {
        val nombre = _proyecto.value ?: return null
        var plan: PlanEjecucion? = null
        intentar {
            val raiz = archivos.listar(nombre).map { it.nombre }.toSet()
            val pyproject = if ("pyproject.toml" in raiz) {
                runCatching { archivos.leer(archivos.unir(nombre, "pyproject.toml")).texto }.getOrNull()
            } else {
                null
            }
            plan = planInstalarPaquete(raiz, pyproject, paquete)
        }
        return plan
    }

    /** Cómo preparar el `.venv` del proyecto con uv. `null` y un aviso si no es de Python. */
    suspend fun planEntornoPython(): PlanEjecucion? {
        val nombre = _proyecto.value ?: return null
        var plan: PlanEjecucion? = null
        intentar {
            val raiz = archivos.listar(nombre).map { it.nombre }.toSet()
            val pyproject = if ("pyproject.toml" in raiz) {
                runCatching { archivos.leer(archivos.unir(nombre, "pyproject.toml")).texto }.getOrNull()
            } else {
                null
            }
            plan = dev.colmenide.app.ejecucion.planEntornoPython(raiz) { if (it == "pyproject.toml") pyproject else null }
            if (plan == null) _aviso.value = "Este proyecto no tiene archivos de Python en su carpeta principal."
        }
        return plan
    }

    /** Busca en todos los archivos del proyecto. Si falla, el error (ya explicado) va en el resultado. */
    suspend fun buscarEnProyecto(texto: String, opciones: OpcionesBusqueda): Result<Busqueda> {
        val nombre = _proyecto.value ?: return Result.failure(IllegalStateException("No hay ningún proyecto abierto."))
        return paraDialogo {
            // Lo que se acaba de escribir y aún no se guardó cuenta: si no, las posiciones serían viejas.
            guardado.guardarTodo()
            archivos.buscar(nombre, texto, opciones)
        }
    }

    /**
     * Reemplaza en todos los archivos del proyecto. Antes guarda lo que esté sin guardar (para no
     * perderlo ni crear conflictos) y después vuelve a leer del disco los archivos abiertos.
     * Devuelve cuántos cambios hizo; si falla, el error (ya explicado) va en el resultado.
     */
    suspend fun reemplazarEnProyecto(texto: String, reemplazo: String, opciones: OpcionesBusqueda): Result<Int> {
        val nombre = _proyecto.value ?: return Result.failure(IllegalStateException("No hay ningún proyecto abierto."))
        return paraDialogo {
            guardado.guardarTodo()
            val total = archivos.reemplazar(nombre, texto, reemplazo, opciones)
            guardado.documentos.value.keys.filter { estaDentro(it, nombre) }.forEach { intentar { guardado.cambioExterno(it) } }
            total
        }
    }

    /** Como [intentar], pero el error se devuelve explicado para que lo muestre el diálogo que preguntó. */
    private suspend fun <T> paraDialogo(bloque: suspend () -> T): Result<T> =
        try {
            Result.success(bloque())
        } catch (e: ErrorPuente) {
            Result.failure(IllegalStateException(InicioViewModel.explicar(e)))
        } catch (e: IOException) {
            Result.failure(IllegalStateException("No se pudo escribir en la memoria del teléfono (¿está llena?)."))
        }

    /**
     * Aplica los [cambios] de un renombrado a los archivos que no están abiertos en el editor (los
     * abiertos los cambia el editor, para poder deshacer). Devuelve cuántos archivos escribió; si
     * alguno falla, nada queda a medias en el que falló (cada escritura es atómica).
     */
    suspend fun aplicarCambiosProyecto(cambios: Map<String, List<dev.colmenide.app.lsp.EdicionTexto>>, abierto: (String) -> Boolean): Result<Int> =
        paraDialogo {
            var escritos = 0
            val enDisco = mutableListOf<String>()
            for ((ruta, ediciones) in cambios) {
                if (abierto(ruta)) continue
                // Una pestaña abierta que aún no se ha visto (sin editor): el motor calculó las posiciones
                // sobre el texto del documento (puede tener cambios sin guardar), no sobre el del disco.
                val doc = guardado.documentos.value[ruta]
                if (doc != null) {
                    guardado.editar(ruta, dev.colmenide.app.editor.aplicarEnTexto(doc.texto, ediciones))
                    escritos++
                    continue
                }
                val leido = archivos.leer(ruta)
                val texto = leido.texto ?: continue
                archivos.escribir(ruta, dev.colmenide.app.editor.aplicarEnTexto(texto, ediciones), leido.modificado)
                enDisco += ruta
                escritos++
            }
            _ayuda.value?.archivosCambiaron(enDisco)
            escritos
        }

    /** Si [ruta] es un archivo que existe (sin recorrer todo el proyecto). */
    suspend fun existeArchivo(ruta: String): Boolean {
        val padre = ruta.substringBeforeLast('/', "")
        val nombre = ruta.substringAfterLast('/')
        return try {
            archivos.listar(padre).any { it.nombre == nombre && it.tipo == TipoEntrada.ARCHIVO }
        } catch (e: ErrorPuente) {
            false
        }
    }

    /** Todos los archivos del proyecto abierto (para abrir por nombre y desde la terminal). */
    suspend fun indiceProyecto(): Indice {
        val nombre = _proyecto.value ?: return Indice(emptyList(), false)
        var indice = Indice(emptyList(), false)
        intentar { indice = archivos.indice(nombre) }
        return indice
    }

    /**
     * Rutas de los archivos del proyecto abierto, relativas al proyecto (para ColmenAgent). A diferencia de
     * [indiceProyecto], si el puente falla lanza el error: así el chat distingue «sin archivos» de «sin conexión».
     */
    suspend fun indiceRelativo(): List<String> {
        val nombre = _proyecto.value ?: return emptyList()
        return archivos.indice(nombre).archivos.map { it.removePrefix("$nombre/") }
    }

    /** Texto de un archivo del proyecto (ruta relativa) para ColmenAgent: lo que haya sin guardar en el editor manda. */
    suspend fun leerParaAgente(relativa: String): String? {
        val nombre = _proyecto.value ?: return null
        val completa = archivos.unir(nombre, relativa)
        documentos.value[completa]?.let { return it.texto }
        return try {
            archivos.leer(completa).texto
        } catch (e: ErrorPuente) {
            null
        }
    }

    /** Busca [texto] en el proyecto abierto (o en su [carpeta]) para ColmenAgent: rutas relativas y líneas desde 1. */
    suspend fun buscarParaAgente(texto: String, carpeta: String): dev.colmenide.app.agente.BusquedaAgente? {
        val nombre = _proyecto.value ?: return null
        if (carpeta.split('/').any { it == ".." } || '\\' in carpeta) return null
        val ruta = if (carpeta.isEmpty()) nombre else archivos.unir(nombre, carpeta)
        return try {
            val b = archivos.buscar(ruta, texto, limite = 1000)
            dev.colmenide.app.agente.BusquedaAgente(
                b.resultados.filter { it.ruta.startsWith("$nombre/") }
                    .map { dev.colmenide.app.agente.Coincidencia(it.ruta.removePrefix("$nombre/"), it.linea + 1, it.texto) },
                b.truncado,
            )
        } catch (e: ErrorPuente) {
            null
        }
    }

    /** Las reglas del `.gitignore` de la raíz del proyecto, o `null` si no hay. */
    suspend fun gitignoreDelProyecto(): dev.colmenide.app.agente.ReglasGitignore? {
        val texto = leerParaAgente(".gitignore") ?: return null
        return dev.colmenide.app.agente.ReglasGitignore.desde(texto)
    }

    fun avisar(texto: String) {
        _aviso.value = texto
    }

    fun descartarAviso() {
        _aviso.value = null
    }

    fun alternarCarpeta(ruta: String) {
        val arbol = arbolActual ?: return
        viewModelScope.launch { intentar { arbol.alternar(ruta) } }
    }

    fun crear(padre: String, nombre: String, carpeta: Boolean) {
        val arbol = arbolActual ?: return
        val ruta = archivos.unir(padre, nombre)
        viewModelScope.launch {
            intentar {
                try {
                    // crear (no escribir): si ya existe, el puente da YA_EXISTE y no se toca nada.
                    archivos.crear(ruta, carpeta)
                } catch (e: ErrorPuente) {
                    if (e.codigo != "YA_EXISTE") throw e
                    throw ErrorPuente("YA_EXISTE", if (carpeta) "Ya existe una carpeta o archivo con ese nombre." else "Ya existe un archivo con ese nombre: $nombre.")
                }
                arbol.refrescar(listOf(ruta))
                arbol.revelar(ruta)
                if (!carpeta) abrirArchivo(ruta)
            }
        }
    }

    fun renombrar(ruta: String, nombreNuevo: String) {
        val arbol = arbolActual ?: return
        val nueva = archivos.unir(padreDe(ruta), nombreNuevo)
        viewModelScope.launch {
            intentar {
                // Lo que esté pendiente se guarda antes con la ruta vieja.
                guardado.documentos.value.keys.filter { estaDentro(it, ruta) }.forEach { guardado.guardar(it) }
                archivos.renombrar(ruta, nueva)
                guardado.renombrado(ruta, nueva)
                _pestanas.update { it.renombrar(ruta, nueva) }
                _noEditables.update { m -> m.mapKeys { (k, _) -> if (estaDentro(k, ruta)) nueva + k.removePrefix(ruta) else k } }
                arbol.refrescar(listOf(ruta, nueva))
            }
        }
    }

    fun borrar(ruta: String) {
        val arbol = arbolActual ?: return
        viewModelScope.launch {
            intentar {
                archivos.borrar(ruta)
                guardado.olvidarBajo(ruta)
                _pestanas.update { it.quitarBajo(ruta) }
                _noEditables.update { m -> m.filterKeys { !estaDentro(it, ruta) } }
                arbol.refrescar(listOf(ruta))
            }
        }
    }

    private suspend fun intentar(bloque: suspend () -> Unit) {
        try {
            bloque()
        } catch (e: ErrorPuente) {
            _aviso.value = InicioViewModel.explicar(e)
        } catch (e: IOException) {
            _aviso.value = "No se pudo escribir en la memoria del teléfono (¿está llena?)."
        }
    }

    override fun onCleared() {
        cerrarProyecto()
    }

    companion object {
        fun fabrica(app: Aplicacion) = viewModelFactory {
            initializer { EspacioViewModel(app.canal, app.borradores, opcionesPython = app.ajustes.python) }
        }
    }
}

/** Archivos de la raíz que ▶ Ejecutar necesita leer para decidir. */
private val ARCHIVOS_DE_CONFIGURACION =
    listOf("colmenide.json", "package.json", "pyproject.toml", "CMakeLists.txt", "Makefile", "makefile", "GNUmakefile")
