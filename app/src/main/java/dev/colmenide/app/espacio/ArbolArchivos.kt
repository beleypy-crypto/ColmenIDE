package dev.colmenide.app.espacio

import dev.colmenide.app.archivos.Entrada
import dev.colmenide.app.archivos.TipoEntrada
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun interface Listador {
    suspend fun listar(ruta: String): List<Entrada>
}

/** Una fila visible del explorador. */
data class Nodo(val ruta: String, val nombre: String, val tipo: TipoEntrada, val nivel: Int, val expandido: Boolean)

/** Carpeta padre de una ruta relativa (`"p/src/a.py"` → `"p/src"`). */
fun padreDe(ruta: String): String = ruta.substringBeforeLast('/', "")

/** Si [ruta] es [base] o está dentro de ella. */
fun estaDentro(ruta: String, base: String): Boolean = ruta == base || ruta.startsWith("$base/")

/** Árbol de archivos de un proyecto: solo se listan las carpetas abiertas. */
class ArbolArchivos(private val raiz: String, private val listador: Listador) {
    private val hijos = mutableMapOf<String, List<Entrada>>()
    private val expandidas = mutableSetOf<String>()
    private val candado = Mutex()

    private val _nodos = MutableStateFlow<List<Nodo>>(emptyList())
    val nodos: StateFlow<List<Nodo>> = _nodos.asStateFlow()
    private val _cargado = MutableStateFlow(false)
    /** Si ya se listó la raíz alguna vez (antes, «vacío» no quiere decir nada). */
    val cargado: StateFlow<Boolean> = _cargado.asStateFlow()

    suspend fun cargar() = candado.withLock {
        listarEn(raiz)
        publicar()
    }

    suspend fun alternar(ruta: String) = candado.withLock {
        if (ruta in expandidas) {
            olvidar(ruta)
        } else if (listarEn(ruta)) {
            expandidas += ruta
        }
        publicar()
    }

    /** Vuelve a listar las carpetas abiertas afectadas por [rutas] (o todas con [todo]). */
    suspend fun refrescar(rutas: Collection<String>, todo: Boolean = false) = candado.withLock {
        val cargadas = hijos.keys.toSet()
        // La raíz se lista siempre que no se haya podido cargar (p. ej. sin conexión al abrir).
        val aListar = (if (todo) cargadas else rutas.map(::padreDe).filter { it in cargadas }.toSet()) +
            (if (todo || raiz !in hijos) setOf(raiz) else emptySet())
        aListar.sortedBy { it.length }.forEach { carpeta ->
            if (carpeta in hijos || carpeta == raiz) listarEn(carpeta)
        }
        podar()
        publicar()
    }

    /** Abre las carpetas que contienen [ruta] para que se vea. */
    suspend fun revelar(ruta: String) = candado.withLock {
        var actual = raiz
        val partes = ruta.removePrefix("$raiz/").split('/').dropLast(1)
        for (parte in partes) {
            actual = "$actual/$parte"
            if (actual !in expandidas) {
                if (!listarEn(actual)) break
                expandidas += actual
            }
        }
        publicar()
    }

    /** Lista una carpeta y la guarda; `false` si ya no existe. */
    private suspend fun listarEn(carpeta: String): Boolean = try {
        hijos[carpeta] = listador.listar(carpeta).filterNot { it.tipo == TipoEntrada.CARPETA && it.nombre == ".git" }
        if (carpeta == raiz) _cargado.value = true
        true
    } catch (e: ErrorPuente) {
        if (e.codigo != "NO_EXISTE" && e.codigo != "NO_ES_CARPETA") throw e
        olvidar(carpeta)
        false
    }

    /** Quita una carpeta (y lo que tiene dentro) de las abiertas. */
    private fun olvidar(carpeta: String) {
        if (carpeta == raiz) {
            hijos[raiz] = emptyList()
            return
        }
        expandidas.removeAll { estaDentro(it, carpeta) }
        hijos.keys.removeAll { estaDentro(it, carpeta) }
    }

    /** Olvida las carpetas abiertas que ya no aparecen en su carpeta padre. */
    private fun podar() {
        expandidas.toList().sortedBy { it.length }.forEach { carpeta ->
            if (carpeta !in expandidas) return@forEach
            val padre = hijos[padreDe(carpeta)]
            val nombre = carpeta.substringAfterLast('/')
            if (padre == null || padre.none { it.nombre == nombre && it.tipo == TipoEntrada.CARPETA }) olvidar(carpeta)
        }
    }

    private fun publicar() {
        val salida = mutableListOf<Nodo>()
        fun recorrer(carpeta: String, nivel: Int) {
            hijos[carpeta].orEmpty().forEach { e ->
                val ruta = "$carpeta/${e.nombre}"
                val abierta = e.tipo == TipoEntrada.CARPETA && ruta in expandidas
                salida += Nodo(ruta, e.nombre, e.tipo, nivel, abierta)
                if (abierta) recorrer(ruta, nivel + 1)
            }
        }
        recorrer(raiz, 0)
        _nodos.value = salida
    }
}
