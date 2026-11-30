package dev.colmenide.app.agente

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lo que ColmenAgent sabe del editor abierto; la pantalla lo actualiza (el ViewModel vive más que la pantalla). */
class EnlaceEditor {
    @Volatile var seleccion: () -> Seleccionado? = { null }
    @Volatile var abiertos: () -> List<String> = { emptyList() }
}

/** Todo lo que ColmenAgent necesita de fuera, para poder probarlo con piezas falsas. Las rutas son relativas al proyecto. */
class EntornoAgente(
    val proyecto: String,
    val ajustes: AjustesIA,
    val claves: AlmacenClavesIA,
    val sesiones: SesionesChat,
    val fabrica: (Proveedor, String?) -> ClienteIA,
    val indice: suspend () -> List<String>,
    val leerArchivo: suspend (String) -> String?,
    val gitignore: suspend () -> ReglasGitignore?,
    val enlace: EnlaceEditor = EnlaceEditor(),
    /** Lo máximo que se espera al puente en una consulta de archivos (ms); el teléfono puede dormirlo y no contestar. */
    val esperaPuente: Long = 8_000,
)

enum class EstadoIndice { SIN_CARGAR, CARGANDO, LISTO, ERROR }

data class UiAgente(
    val proveedor: Proveedor? = null,
    val proveedorId: String = AjustesIA.PROVEEDOR_POR_DEFECTO,
    val hayClave: Boolean = false,
    val modelos: List<ModeloIA> = emptyList(),
    val cargandoModelos: Boolean = false,
    val errorModelos: String? = null,
    val modeloId: String? = null,
    val esfuerzo: Esfuerzo? = null,
    val topeTokens: Int = AjustesIA.TOPE_POR_DEFECTO,
    val sesiones: List<SesionChat> = emptyList(),
    val sesion: SesionChat,
    /** Lo que lleva escrito la respuesta que está llegando. */
    val respuesta: String? = null,
    val enCurso: Boolean = false,
    val aviso: String? = null,
    /** Lo que se enviaría; se muestra para confirmar cuando son muchos archivos, muchos tokens o hubo exclusiones. */
    val confirmar: PlanContexto? = null,
    val tokensUsados: Int = 0,
    /** Se están leyendo los archivos mencionados antes de preguntar. */
    val preparando: Boolean = false,
    val indiceEstado: EstadoIndice = EstadoIndice.SIN_CARGAR,
    val indiceError: String? = null,
) {
    /** El modelo elegido (si el proveedor no lo lista, uno básico con ese id). */
    val modelo: ModeloIA? get() = modeloId?.let { id -> modelos.firstOrNull { it.id == id } ?: ModeloIA(id, id, null, razonamiento = false, herramientas = null) }
    val admiteEsfuerzo: Boolean get() = modelo?.razonamiento == true
}

/** El chat de ColmenAgent de un proyecto: modelos, conversaciones, archivos que se adjuntan y la respuesta en streaming. */
class AgenteViewModel(private val entorno: EntornoAgente) : ViewModel() {
    private class Pendiente(val texto: String, val menciones: List<Mencion>, val plan: PlanContexto, val recortarDesde: Int?)

    private val _ui = MutableStateFlow(inicial())
    val ui: StateFlow<UiAgente> = _ui.asStateFlow()

    private val _indice = MutableStateFlow<List<String>>(emptyList())
    /** Archivos del proyecto (para sugerir tras la `@`). */
    val indice: StateFlow<List<String>> = _indice.asStateFlow()

    /** La pantalla del espacio conecta aquí el editor (selección y archivos abiertos). */
    val enlace: EnlaceEditor get() = entorno.enlace

    private var trabajo: Job? = null
    private var modelosJob: Job? = null
    private var pendiente: Pendiente? = null

    init {
        refrescarIndice()
        cargarModelos()
    }

    private fun inicial(): UiAgente {
        val a = entorno.ajustes
        val guardadas = entorno.sesiones.listar(entorno.proyecto)
        val proveedor = a.proveedorActivo()
        val id = a.proveedorId.value
        val sesion = guardadas.firstOrNull() ?: entorno.sesiones.nueva(entorno.proyecto)
        return UiAgente(
            proveedor = proveedor,
            proveedorId = id,
            hayClave = entorno.claves.hay(id),
            modeloId = a.modeloDe(id),
            esfuerzo = a.esfuerzo.value,
            topeTokens = a.topeTokens.value,
            sesiones = guardadas,
            sesion = sesion,
            tokensUsados = tokensDe(sesion),
        )
    }

    private fun tokensDe(s: SesionChat, parcial: String? = null) = estimarTokens(s.mensajes.sumOf { it.texto.length } + (parcial?.length ?: 0))

    private fun puedeUsarse(u: UiAgente) = u.proveedor != null && (u.hayClave || u.proveedor.tipo == TipoProveedor.PERSONALIZADO)

    // ---------- Proveedor, clave y modelos ----------

    fun cargarModelos() {
        modelosJob?.cancel()
        val u = _ui.value
        val proveedor = u.proveedor
        if (!puedeUsarse(u) || proveedor == null) {
            _ui.update { it.copy(modelos = emptyList(), cargandoModelos = false, errorModelos = null) }
            return
        }
        _ui.update { it.copy(cargandoModelos = true, errorModelos = null) }
        modelosJob = viewModelScope.launch {
            try {
                val lista = entorno.fabrica(proveedor, entorno.claves.leer(u.proveedorId)).modelos()
                _ui.update { it.copy(modelos = lista, cargandoModelos = false, errorModelos = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ErrorIA) {
                _ui.update { it.copy(modelos = emptyList(), cargandoModelos = false, errorModelos = e.message) }
            } catch (e: Exception) {
                _ui.update { it.copy(modelos = emptyList(), cargandoModelos = false, errorModelos = "No se pudo leer la lista de modelos.") }
            }
        }
    }

    fun elegirModelo(id: String) {
        entorno.ajustes.cambiarModelo(_ui.value.proveedorId, id)
        _ui.update { it.copy(modeloId = id) }
    }

    fun cambiarEsfuerzo(e: Esfuerzo?) {
        entorno.ajustes.cambiarEsfuerzo(e)
        _ui.update { it.copy(esfuerzo = e) }
    }

    fun cambiarTope(tokens: Int) {
        entorno.ajustes.cambiarTope(tokens)
        _ui.update { it.copy(topeTokens = entorno.ajustes.topeTokens.value) }
    }

    fun cambiarProveedor(id: String) {
        entorno.ajustes.cambiarProveedor(id)
        recargarProveedor()
    }

    /** La dirección guardada de «Otro (URL)». */
    fun urlPersonalizada(): String = entorno.ajustes.urlPersonalizada.value

    fun cambiarUrl(url: String) {
        entorno.ajustes.cambiarUrlPersonalizada(url)
        recargarProveedor()
    }

    /** `false` si no se pudo guardar (clave en blanco o Keystore roto). */
    fun guardarClave(clave: String): Boolean {
        val ok = entorno.claves.guardar(_ui.value.proveedorId, clave)
        if (ok) recargarProveedor()
        else _ui.update { it.copy(aviso = "No se pudo guardar la clave. Revisa que no esté vacía.") }
        return ok
    }

    fun borrarClave() {
        entorno.claves.borrar(_ui.value.proveedorId)
        recargarProveedor()
    }

    private fun recargarProveedor() {
        val a = entorno.ajustes
        val id = a.proveedorId.value
        _ui.update {
            it.copy(
                proveedor = a.proveedorActivo(),
                proveedorId = id,
                hayClave = entorno.claves.hay(id),
                modeloId = a.modeloDe(id),
                modelos = emptyList(),
                errorModelos = null,
            )
        }
        cargarModelos()
    }

    fun descartarAviso() = _ui.update { it.copy(aviso = null) }

    private fun avisar(texto: String) = _ui.update { it.copy(aviso = texto) }

    // ---------- Archivos del proyecto ----------

    private var indiceJob: Job? = null

    fun refrescarIndice() {
        indiceJob?.cancel()
        indiceJob = viewModelScope.launch { cargarIndice() }
    }

    /** Lee la lista de archivos del proyecto (sin esperar al puente más de lo debido). `true` si se pudo. */
    private suspend fun cargarIndice(): Boolean {
        _ui.update { it.copy(indiceEstado = EstadoIndice.CARGANDO, indiceError = null) }
        try {
            val lista = withTimeout(entorno.esperaPuente) { entorno.indice() }
            _indice.value = lista
            _ui.update { it.copy(indiceEstado = EstadoIndice.LISTO, indiceError = null) }
            return true
        } catch (e: TimeoutCancellationException) {
            _ui.update { it.copy(indiceEstado = EstadoIndice.ERROR, indiceError = "El puente no responde (¿el teléfono lo durmió?).") }
        } catch (e: CancellationException) {
            throw e // Detener o cerrar la pantalla: no se traga
        } catch (e: Exception) {
            _ui.update { it.copy(indiceEstado = EstadoIndice.ERROR, indiceError = e.message ?: "No se pudo leer la lista de archivos.") }
        }
        return false
    }

    /** Sugerencias para lo que se escribe tras la `@`. */
    fun sugerir(consulta: String): List<Sugerencia> =
        sugerencias(consulta, _indice.value, entorno.enlace.abiertos(), haySeleccionable = entorno.enlace.abiertos().isNotEmpty())

    // ---------- Conversaciones ----------

    private fun guardarSesion(s: SesionChat) {
        entorno.sesiones.guardar(entorno.proyecto, s)
        _ui.update { it.copy(sesion = s, sesiones = entorno.sesiones.listar(entorno.proyecto), tokensUsados = tokensDe(s)) }
    }

    fun nuevaSesion() {
        if (_ui.value.enCurso) return
        pendiente = null
        val s = entorno.sesiones.nueva(entorno.proyecto)
        _ui.update { it.copy(sesion = s, confirmar = null, respuesta = null, tokensUsados = 0) }
    }

    fun abrirSesion(id: String) {
        if (_ui.value.enCurso) return
        val s = entorno.sesiones.leer(entorno.proyecto, id) ?: return
        pendiente = null
        _ui.update { it.copy(sesion = s, confirmar = null, respuesta = null, tokensUsados = tokensDe(s)) }
    }

    fun borrarSesion(id: String) {
        if (_ui.value.enCurso && _ui.value.sesion.id == id) return
        entorno.sesiones.borrar(entorno.proyecto, id)
        val quedan = entorno.sesiones.listar(entorno.proyecto)
        _ui.update { u ->
            val actual = if (u.sesion.id == id) quedan.firstOrNull() ?: entorno.sesiones.nueva(entorno.proyecto) else u.sesion
            u.copy(sesiones = quedan, sesion = actual, tokensUsados = tokensDe(actual), confirmar = if (u.sesion.id == id) null else u.confirmar)
        }
    }

    fun renombrarSesion(id: String, titulo: String) {
        entorno.sesiones.renombrar(entorno.proyecto, id, titulo)
        val lista = entorno.sesiones.listar(entorno.proyecto)
        _ui.update { u -> u.copy(sesiones = lista, sesion = lista.firstOrNull { it.id == u.sesion.id } ?: u.sesion) }
    }

    // ---------- Enviar ----------

    /** Lo que impide enviar ahora, o `null` si se puede. */
    private fun problemaParaEnviar(u: UiAgente): String? {
        val proveedor = u.proveedor ?: return "Escribe la dirección del proveedor en la configuración de ColmenAgent."
        if (!puedeUsarse(u)) return "Falta la clave de ${proveedor.nombre}. Añádela en la configuración de ColmenAgent."
        if (u.modeloId == null) return "Elige un modelo antes de preguntar."
        return null
    }

    /** `true` si se aceptó la pregunta (la pantalla puede vaciar la caja); `false` si no se pudo y el texto debe quedarse. */
    fun enviar(texto: String): Boolean {
        val t = texto.trim()
        val u = _ui.value
        if (t.isEmpty() || u.enCurso || u.confirmar != null) return false
        problemaParaEnviar(u)?.let { avisar(it); return false }
        _ui.update { it.copy(enCurso = true, aviso = null) } // se marca ya: leer archivos tarda y no debe poder enviarse otra a la vez
        trabajo = viewModelScope.launch { preparar(t, recortarDesde = null) }
        return true
    }

    private val hayArroba = Regex("""(^|[\s(\["'¿¡])@\S""")

    private suspend fun <T> conEspera(ms: Long, bloque: suspend () -> T): T? =
        try {
            withTimeout(ms) { bloque() }
        } catch (e: TimeoutCancellationException) {
            null
        }

    private suspend fun preparar(texto: String, recortarDesde: Int?) {
        val u = _ui.value
        try {
            // Una pregunta sin @ no necesita al puente: se manda ya (si el puente va mal, el chat no se entera).
            val conArrobas = hayArroba.containsMatchIn(texto)
            var avisoIndice: String? = null
            var menciones = emptyList<Mencion>()
            var plan = PlanContexto(emptyList(), emptyList(), 0, false)
            if (conArrobas) {
                _ui.update { it.copy(preparando = true) }
                if (_ui.value.indiceEstado != EstadoIndice.LISTO || _indice.value.isEmpty()) cargarIndice()
                if (_ui.value.indiceEstado != EstadoIndice.LISTO) {
                    avisoIndice = "No pude leer los archivos del proyecto (${_ui.value.indiceError ?: "el puente no responde"}): las menciones con @ no se adjuntaron."
                }
                val indice = _indice.value
                menciones = extraerMenciones(texto, indice)
                if (menciones.isNotEmpty()) {
                    val espera = entorno.esperaPuente * 2
                    val leer: suspend (String) -> String? = { r -> conEspera(espera) { entorno.leerArchivo(r) } }
                    val git = try { conEspera(espera) { entorno.gitignore() } } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                    plan = withContext(Dispatchers.Default) {
                        planificarContexto(menciones, indice, u.topeTokens, git, entorno.enlace.seleccion(), leer)
                    }
                }
            }
            _ui.update { it.copy(preparando = false, aviso = avisoIndice ?: it.aviso) }
            if (plan.requiereConfirmacion) {
                pendiente = Pendiente(texto, menciones, plan, recortarDesde)
                _ui.update { it.copy(enCurso = false, confirmar = plan) }
                return
            }
            lanzar(texto, menciones, plan, recortarDesde)
        } catch (e: CancellationException) {
            _ui.update { it.copy(enCurso = false, preparando = false) }
            throw e
        } catch (e: Exception) {
            _ui.update { it.copy(enCurso = false, preparando = false, aviso = "No se pudieron leer los archivos del proyecto.") }
        }
    }

    fun confirmarEnvio() {
        val p = pendiente ?: return
        pendiente = null
        _ui.update { it.copy(confirmar = null, enCurso = true) }
        lanzar(p.texto, p.menciones, p.plan, p.recortarDesde)
    }

    /** Descarta el envío pendiente y devuelve la pregunta para que no se pierda. */
    fun cancelarEnvio(): String? {
        val p = pendiente
        pendiente = null
        _ui.update { it.copy(confirmar = null) }
        return p?.texto
    }

    private fun nombresDe(menciones: List<Mencion>) = menciones.map {
        when (it) {
            is Mencion.Archivo -> it.ruta
            is Mencion.Carpeta -> it.ruta
            Mencion.Seleccionado -> "Seleccionado"
        }
    }

    private fun lanzar(texto: String, menciones: List<Mencion>, plan: PlanContexto, recortarDesde: Int? = null) {
        val u = _ui.value
        val proveedor = u.proveedor
        val modelo = u.modelo
        if (proveedor == null || modelo == null || !puedeUsarse(u)) { // pudo cambiar la configuración mientras se confirmaba
            _ui.update { it.copy(enCurso = false, aviso = problemaParaEnviar(u) ?: "Revisa la configuración de ColmenAgent.") }
            return
        }
        val antes = if (recortarDesde != null) u.sesion.copy(mensajes = u.sesion.mensajes.take(recortarDesde)) else u.sesion
        val titulo = if (antes.mensajes.isEmpty()) tituloDe(texto) else antes.titulo
        val conPregunta = antes.copy(
            titulo = titulo,
            actualizada = System.currentTimeMillis(),
            mensajes = antes.mensajes + MensajeChat("user", texto, menciones = nombresDe(menciones)),
        )
        guardarSesion(conPregunta)
        _ui.update { it.copy(enCurso = true, respuesta = "") }
        val mensajes = mensajesParaModelo(antes.mensajes, texto, plan.archivos)
        val esfuerzo = u.esfuerzo?.takeIf { modelo.razonamiento }
        val cliente = entorno.fabrica(proveedor, entorno.claves.leer(u.proveedorId))
        trabajo = viewModelScope.launch {
            val acumulado = StringBuilder()
            var error: String? = null
            try {
                cliente.conversar(modelo, mensajes, esfuerzo).collect { ev ->
                    if (ev is EventoIA.Texto) {
                        acumulado.append(ev.trozo)
                        _ui.update { it.copy(respuesta = acumulado.toString()) }
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { terminar(conPregunta, acumulado.toString(), plan, null) }
                throw e
            } catch (e: ErrorIA) {
                error = e.message ?: "El proveedor devolvió un error."
            } catch (e: Exception) {
                error = "Algo falló al hablar con el proveedor."
            }
            terminar(conPregunta, acumulado.toString(), plan, error)
        }
    }

    private fun terminar(base: SesionChat, texto: String, plan: PlanContexto, error: String?) {
        val nuevos = buildList {
            if (texto.isNotBlank()) add(MensajeChat("assistant", texto, archivosLeidos = plan.archivos.size.takeIf { it > 0 }))
            if (error != null) add(MensajeChat("assistant", error, error = true))
        }
        val titulo = entorno.sesiones.leer(entorno.proyecto, base.id)?.titulo ?: base.titulo // por si se renombró mientras respondía
        val s = base.copy(titulo = titulo, mensajes = base.mensajes + nuevos, actualizada = System.currentTimeMillis())
        guardarSesion(s)
        _ui.update { it.copy(respuesta = null, enCurso = false) }
    }

    /** Cancela todo lo que esté en marcha (las pruebas lo usan para no dejar corrutinas sueltas). */
    internal fun detenerTodo() {
        trabajo?.cancel()
        modelosJob?.cancel()
        indiceJob?.cancel()
    }

    /** Cancela todo y espera a que cada corrutina termine del todo (también las que vuelven del hilo de fondo). */
    internal suspend fun detenerTodoYEsperar() {
        val trabajos = viewModelScope.coroutineContext[Job]?.children?.toList().orEmpty()
        trabajos.forEach { it.cancel() }
        trabajos.forEach { it.join() }
    }

    /** Corta la respuesta en curso: se cierra la conexión y se guarda lo que había llegado. */
    fun detener() {
        trabajo?.cancel()
    }

    /** Repite la última pregunta (tras un error o una respuesta que no gustó); el historial solo cambia al enviarla. */
    fun reintentar() {
        val u = _ui.value
        if (u.enCurso || u.confirmar != null) return
        val mensajes = u.sesion.mensajes
        val idx = mensajes.indexOfLast { it.rol == "user" }
        if (idx < 0) return
        val texto = mensajes[idx].texto
        problemaParaEnviar(u)?.let { avisar(it); return }
        _ui.update { it.copy(enCurso = true, aviso = null) }
        trabajo = viewModelScope.launch { preparar(texto, recortarDesde = idx) }
    }
}
