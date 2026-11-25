package dev.colmenide.app.editor

import dev.colmenide.app.espacio.Documento
import dev.colmenide.app.espacio.EditoresAbiertos
import dev.colmenide.app.espacio.EstadoTeclas
import dev.colmenide.app.lsp.Diagnostico
import dev.colmenide.app.lsp.Severidad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class DiagnosticosEnEditorTest {
    @Test fun test_el_subrayado_sigue_al_codigo_al_escribir_encima() {
        val editores = EditoresAbiertos(RuntimeEnvironment.getApplication(), CoroutineScope(Dispatchers.Unconfined), EstadoTeclas(), alEditar = { _, _ -> }, alAtajo = { _, _ -> })
        val e = editores.editor(Documento("p/a.py", "a = 1\nb = c\n", base = 1L, sucio = false))
        e.measure(800, 600)
        e.layout(0, 0, 800, 600)
        repeat(100) { // Sora maqueta en otro hilo; hasta entonces no se puede editar
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (e.isEditable) return@repeat
            Thread.sleep(20)
        }
        editores.ponerDiagnosticos(mapOf("p/a.py" to listOf(Diagnostico(1, 4, 1, 5, Severidad.ERROR, "c no existe", "Pyright"))))
        assertEquals(10, e.diagnostics!!.regions.single().startIndex)
        e.text.insert(0, 0, "# hola\n")
        val r = e.diagnostics!!.regions.single()
        assertEquals(17, r.startIndex)
        assertEquals(18, r.endIndex)
    }
}
