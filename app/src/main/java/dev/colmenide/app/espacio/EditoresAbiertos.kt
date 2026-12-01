package dev.colmenide.app.espacio

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.colmenide.app.editor.EditorCodigo
import dev.colmenide.app.editor.LenguajeArchivo
import dev.colmenide.app.editor.RegistroTextMate
import dev.colmenide.app.teclas.Atajo
import dev.colmenide.app.teclas.Modificadores
import dev.colmenide.app.teclas.atajoEditor
import io.github.rosemoe.sora.event.ContentChangeEvent
import dev.colmenide.app.editor.LenguajeConAyuda
import dev.colmenide.app.editor.regiones
import dev.colmenide.app.lsp.AyudaPython
import dev.colmenide.app.lsp.Diagnostico
import io.github.rosemoe.sora.lang.diagnostic.DiagnosticsContainer
import kotlinx.coroutines.CoroutineScope

/** Ctrl y Alt de la barra, compartidos por el editor y (en el plan 5) la terminal. */
class EstadoTeclas {
    var modificadores by mutableStateOf(Modificadores())
}

/**
 * Un editor Sora por pestaña abierta (conserva deshacer/rehacer y la posición). El editor es la
 * fuente del texto mientras está abierto; cada cambio se pasa a [alEditar].
 */
class EditoresAbiertos(
    private val contexto: Context,
    private val alcance: CoroutineScope,
    private val teclas: EstadoTeclas,
    private val alEditar: (ruta: String, texto: String) -> Unit,
    private val alAtajo: (EditorCodigo, Atajo) -> Unit,
) {
    private val editores = mutableMapOf<String, EditorCodigo>()
    private val revisiones = mutableMapOf<String, Int>()
    private val rutas = mutableMapOf<EditorCodigo, String>()
    private var cargando = false
    private var diagnosticos: Map<String, List<Diagnostico>> = emptyMap()
    /**
     * Regiones de cada editor en un contenedor que se desplaza con lo que se escribe (el que Sora
     * crea al invalidar no se desplaza): así el subrayado sigue a su código hasta el próximo aviso.
     */
    private val propios = mutableMapOf<EditorCodigo, DiagnosticsContainer>()

    /** Ayuda para Python del proyecto (sugerencias de Pyrefly); `null` si no hay. */
    @Volatile var ayuda: AyudaPython? = null
    var tamanoLetra: Float = 15f
        set(valor) {
            field = valor
            editores.values.forEach { it.setTextSize(valor) }
        }

    /** La letra del código (la del sistema o una de las que lleva la app, con sus ligaduras si las tiene). */
    var tipografia: android.graphics.Typeface = android.graphics.Typeface.MONOSPACE
    var ligaduras: Boolean = false
    fun ponerTipografia(t: android.graphics.Typeface, conLigaduras: Boolean) {
        tipografia = t
        ligaduras = conLigaduras
        editores.values.forEach { it.typefaceText = t; it.isLigatureEnabled = conLigaduras }
    }

    /** El editor ya creado de [ruta] (el de una pestaña que se ha visto), o `null`. */
    fun editorDe(ruta: String): EditorCodigo? = editores[ruta]

    /** El editor de [doc], creado la primera vez; si el disco cambió (revisionDisco), se recarga. */
    fun editor(doc: Documento): EditorCodigo {
        val e = editores.getOrPut(doc.ruta) { crear(doc) }
        if (revisiones[doc.ruta] != doc.revisionDisco) {
            recargar(e, doc.texto)
            revisiones[doc.ruta] = doc.revisionDisco
        }
        return e
    }

    /** Libera los editores de pestañas que ya no están abiertas. */
    fun retener(abiertas: Collection<String>) {
        (editores.keys - abiertas.toSet()).forEach { ruta ->
            editores.remove(ruta)?.let { rutas.remove(it); propios.remove(it); it.release() }
            revisiones.remove(ruta)
        }
    }

    fun cerrarTodos() = retener(emptyList())

    private fun crear(doc: Documento): EditorCodigo {
        RegistroTextMate.asegurar(contexto)
        val e = EditorCodigo(contexto)
        e.colorScheme = RegistroTextMate.esquema()
        val base = RegistroTextMate.lenguaje(LenguajeArchivo.alcance(doc.ruta))
        e.setEditorLanguage(
            if (doc.ruta.endsWith(".py")) {
                LenguajeConAyuda(base, alcance) { linea, columna, texto ->
                    val ruta = rutas[e]
                    if (ruta == null) null else ayuda?.completar(ruta, linea, columna, texto)
                }
            } else {
                base
            },
        )
        e.setTextSize(tamanoLetra)
        e.typefaceText = tipografia
        e.isLigatureEnabled = ligaduras
        cargando = true
        e.setText(doc.texto)
        cargando = false
        revisiones[doc.ruta] = doc.revisionDisco
        rutas[e] = doc.ruta
        // Sora pide los problemas al proveedor cada vez que se invalidan (ponerDiagnosticos).
        e.registerDiagnosticProvider { contenedor -> propios[e]?.let { contenedor.addDiagnostics(it.regions) } }
        aplicarDiagnosticos(e, doc.ruta)
        e.subscribeAlways(ContentChangeEvent::class.java) { ev ->
            propios[e]?.let { propio ->
                when (ev.action) {
                    ContentChangeEvent.ACTION_INSERT -> propio.shiftOnInsert(ev.changeStart.index, ev.changeEnd.index)
                    ContentChangeEvent.ACTION_DELETE -> propio.shiftOnDelete(ev.changeStart.index, ev.changeEnd.index)
                }
                if (propio.regions.isNotEmpty()) e.invalidateDiagnostics()
            }
            if (!cargando) rutas[e]?.let { ruta -> alEditar(ruta, e.text.toString()) }
        }
        e.interceptor = interceptor@{ texto ->
            val m = teclas.modificadores
            if (!m.activo) return@interceptor false
            teclas.modificadores = Modificadores()
            if (m.ctrl && texto.length == 1) {
                val atajo = atajoEditor(texto[0]) ?: return@interceptor false
                alAtajo(e, atajo)
                true
            } else {
                false
            }
        }
        return e
    }

    /** Subraya los problemas de cada archivo abierto (llamar en el hilo principal). */
    fun ponerDiagnosticos(mapa: Map<String, List<Diagnostico>>) {
        val antes = diagnosticos
        diagnosticos = mapa
        // Solo los editores cuyos problemas cambiaron (con muchos archivos, no se rehacen todos cada vez).
        editores.forEach { (ruta, e) -> if (antes[ruta] != mapa[ruta]) aplicarDiagnosticos(e, ruta) }
    }

    private fun aplicarDiagnosticos(e: EditorCodigo, ruta: String) {
        val lista = diagnosticos[ruta].orEmpty()
        if (lista.isEmpty() && propios[e]?.regions.isNullOrEmpty()) return
        propios[e] = DiagnosticsContainer().also { it.addDiagnostics(regiones(e.text, lista)) }
        e.invalidateDiagnostics()
    }

    /** Sustituye el texto por el del disco, intentando dejar el cursor en la misma línea. */
    private fun recargar(e: EditorCodigo, texto: String) {
        val linea = e.cursor.leftLine
        cargando = true
        e.setText(texto)
        cargando = false
        val lineas = e.text.lineCount
        if (lineas > 0) e.setSelection(linea.coerceAtMost(lineas - 1), 0)
    }
}
