package dev.colmenide.app.agente

import dev.colmenide.app.Almacen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Preferencias de ColmenAgent: proveedor, modelo (uno por proveedor), esfuerzo y tope de tokens por consulta. */
class AjustesIA(private val almacen: Almacen) {
    private val _proveedorId = MutableStateFlow(almacen.leer("ia_proveedor")?.takeIf { proveedorPorId(it) != null } ?: PROVEEDOR_POR_DEFECTO)
    val proveedorId: StateFlow<String> = _proveedorId.asStateFlow()

    private val _url = MutableStateFlow(almacen.leer("ia_url").orEmpty().let(::urlValida))
    /** Dirección de «Otro (URL)», sin barra final; vacía si no hay o no es http(s). */
    val urlPersonalizada: StateFlow<String> = _url.asStateFlow()

    private val _esfuerzo = MutableStateFlow(almacen.leer("ia_esfuerzo")?.let { v -> Esfuerzo.entries.firstOrNull { it.name == v } })
    /** `null` = lo que decida el modelo. */
    val esfuerzo: StateFlow<Esfuerzo?> = _esfuerzo.asStateFlow()

    private val _tope = MutableStateFlow((almacen.leer("ia_tope")?.toIntOrNull() ?: TOPE_POR_DEFECTO).coerceIn(TOPE_MINIMO, TOPE_MAXIMO))
    /** Máximo de tokens de archivos que se mandan en una consulta. */
    val topeTokens: StateFlow<Int> = _tope.asStateFlow()

    fun cambiarProveedor(id: String) {
        val nuevo = id.takeIf { proveedorPorId(it) != null } ?: PROVEEDOR_POR_DEFECTO
        _proveedorId.value = nuevo
        almacen.escribir("ia_proveedor", nuevo)
    }

    fun modeloDe(proveedorId: String): String? = almacen.leer("ia_modelo_$proveedorId")?.takeIf { it.isNotBlank() }

    fun cambiarModelo(proveedorId: String, modeloId: String?) = almacen.escribir("ia_modelo_$proveedorId", modeloId)

    fun cambiarEsfuerzo(e: Esfuerzo?) {
        _esfuerzo.value = e
        almacen.escribir("ia_esfuerzo", e?.name)
    }

    fun cambiarUrlPersonalizada(url: String) {
        val v = urlValida(url)
        _url.value = v
        almacen.escribir("ia_url", v.ifEmpty { null })
    }

    fun cambiarTope(tokens: Int) {
        val v = tokens.coerceIn(TOPE_MINIMO, TOPE_MAXIMO)
        _tope.value = v
        almacen.escribir("ia_tope", v.toString())
    }

    /** El proveedor elegido listo para usar, o `null` si es «Otro» y aún no hay dirección. */
    fun proveedorActivo(): Proveedor? {
        val base = proveedorPorId(_proveedorId.value) ?: return null
        if (base.tipo != TipoProveedor.PERSONALIZADO) return base
        return _url.value.takeIf { it.isNotEmpty() }?.let { base.copy(urlBase = it) }
    }

    private fun urlValida(texto: String): String {
        val t = texto.trim().trimEnd('/')
        // El tráfico sin cifrar solo se permite dentro del teléfono (lo bloquea Android hacia la red).
        val local = t.startsWith("http://localhost") || t.startsWith("http://127.0.0.1")
        return if (t.startsWith("https://") || local) t else ""
    }

    companion object {
        const val PROVEEDOR_POR_DEFECTO = "openrouter"
        const val TOPE_POR_DEFECTO = 40_000
        const val TOPE_MINIMO = 2_000
        const val TOPE_MAXIMO = 400_000
    }
}
