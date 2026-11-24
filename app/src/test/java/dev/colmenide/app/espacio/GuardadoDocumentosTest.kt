package dev.colmenide.app.espacio

import dev.colmenide.app.archivos.ArchivoLeido
import dev.colmenide.app.archivos.ArchivosDeTexto
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class GuardadoDocumentosTest {
    @get:Rule val temporal = TemporaryFolder()

    /** Disco del puente en memoria: ruta → (texto o null si es binario, modificado). */
    private class ArchivosEnMemoria : ArchivosDeTexto {
        val disco = mutableMapOf<String, Pair<String?, Long>>()
        private var reloj = 100L
        var fallo: ErrorPuente? = null
        var escrituras = 0

        fun cambiarFuera(ruta: String, texto: String?) { disco[ruta] = texto to ++reloj }
        fun texto(ruta: String) = disco[ruta]?.first

        override suspend fun leer(ruta: String): ArchivoLeido {
            fallo?.let { throw it }
            val (texto, modificado) = disco[ruta] ?: throw ErrorPuente("NO_EXISTE", "No existe: $ruta.")
            return ArchivoLeido(texto, modificado)
        }

        override suspend fun escribir(ruta: String, texto: String, modificadoEsperado: Long?): Long {
            fallo?.let { throw it }
            val actual = disco[ruta]
            if (modificadoEsperado != null && (actual == null || actual.second != modificadoEsperado)) {
                throw ErrorPuente("CONFLICTO", "El archivo cambió en el disco desde que se leyó.")
            }
            escrituras++
            disco[ruta] = texto to ++reloj
            return reloj
        }
    }

    private val archivos = ArchivosEnMemoria().apply { cambiarFuera("p/a.py", "uno") }
    private lateinit var borradores: Borradores

    private fun TestScope.guardado(): GuardadoDocumentos {
        borradores = Borradores(temporal.root.resolve("borradores"))
        return GuardadoDocumentos(archivos, borradores, backgroundScope, io = StandardTestDispatcher(testScheduler))
    }

    private fun GuardadoDocumentos.doc(ruta: String = "p/a.py") = documentos.value.getValue(ruta)

    @Test fun test_editar_guarda_tras_el_retardo() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        g.editar("p/a.py", "dos")
        assertTrue(g.doc().sucio)
        advanceTimeBy(1400); runCurrent()
        assertEquals("uno", archivos.texto("p/a.py"))
        advanceTimeBy(200); runCurrent()
        assertEquals("dos", archivos.texto("p/a.py"))
        assertFalse(g.doc().sucio)
        assertNull(borradores.leer("p/a.py"))
    }

    @Test fun test_cada_cambio_reinicia_la_espera() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        repeat(5) {
            g.editar("p/a.py", "v$it")
            advanceTimeBy(1000); runCurrent()
        }
        assertEquals(0, archivos.escrituras)
        advanceTimeBy(600); runCurrent()
        assertEquals(1, archivos.escrituras)
        assertEquals("v4", archivos.texto("p/a.py"))
    }

    @Test fun test_borrador_antes_del_guardado() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        g.editar("p/a.py", "dos")
        advanceTimeBy(350); runCurrent()
        assertEquals("dos", borradores.leer("p/a.py")?.texto)
        assertEquals(0, archivos.escrituras)
    }

    @Test fun test_borrador_se_recupera_al_reabrir() = runTest {
        val g = guardado()
        val base = archivos.disco.getValue("p/a.py").second
        borradores.guardar(Borrador("p/a.py", base, "lo que escribí"))
        val apertura = g.abrir("p/a.py") as Apertura.Abierto
        assertEquals("lo que escribí", apertura.documento.texto)
        assertTrue(apertura.documento.sucio)
        assertTrue(apertura.documento.recuperado)
        assertFalse(apertura.documento.conflicto)
        advanceTimeBy(1600); runCurrent()
        assertEquals("lo que escribí", archivos.texto("p/a.py"))
    }

    @Test fun test_borrador_con_disco_cambiado_da_conflicto() = runTest {
        val g = guardado()
        val base = archivos.disco.getValue("p/a.py").second
        borradores.guardar(Borrador("p/a.py", base, "lo mío"))
        archivos.cambiarFuera("p/a.py", "lo de git pull")
        val doc = (g.abrir("p/a.py") as Apertura.Abierto).documento
        assertTrue(doc.conflicto)
        assertEquals("lo mío", doc.texto)
        advanceTimeBy(5000); runCurrent()
        assertEquals("lo de git pull", archivos.texto("p/a.py"))
    }

    @Test fun test_sin_conexion_conserva_borrador_y_reintenta() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        archivos.fallo = ErrorPuente("DESCONECTADO", "No hay conexión con el puente.")
        g.editar("p/a.py", "dos")
        advanceTimeBy(1600); runCurrent()
        assertNotNull(g.doc().error)
        assertTrue(g.doc().sucio)
        assertEquals("dos", borradores.leer("p/a.py")?.texto)
        archivos.fallo = null
        g.guardarTodo()
        runCurrent()
        assertEquals("dos", archivos.texto("p/a.py"))
        assertNull(g.doc().error)
        assertFalse(g.doc().sucio)
        assertNull(borradores.leer("p/a.py"))
    }

    @Test fun test_conflicto_no_sobrescribe_sin_preguntar() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        archivos.cambiarFuera("p/a.py", "ajeno")
        g.editar("p/a.py", "mío")
        advanceTimeBy(1600); runCurrent()
        assertTrue(g.doc().conflicto)
        assertEquals("ajeno", archivos.texto("p/a.py"))
        g.editar("p/a.py", "mío 2")
        advanceTimeBy(5000); runCurrent()
        g.guardarTodo()
        assertEquals("ajeno", archivos.texto("p/a.py"))
        assertEquals("mío 2", borradores.leer("p/a.py")?.texto)
    }

    @Test fun test_resolver_conservando_el_mio() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        archivos.cambiarFuera("p/a.py", "ajeno")
        g.editar("p/a.py", "mío")
        advanceTimeBy(1600); runCurrent()
        g.resolver("p/a.py", conservarMio = true)
        assertEquals("mío", archivos.texto("p/a.py"))
        assertFalse(g.doc().conflicto)
        assertFalse(g.doc().sucio)
        assertNull(borradores.leer("p/a.py"))
    }

    @Test fun test_resolver_usando_el_disco() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        archivos.cambiarFuera("p/a.py", "ajeno")
        g.editar("p/a.py", "mío")
        advanceTimeBy(1600); runCurrent()
        val revision = g.doc().revisionDisco
        g.resolver("p/a.py", conservarMio = false)
        assertEquals("ajeno", g.doc().texto)
        assertEquals(revision + 1, g.doc().revisionDisco)
        assertFalse(g.doc().conflicto)
        assertFalse(g.doc().sucio)
        assertNull(borradores.leer("p/a.py"))
    }

    @Test fun test_cambio_externo_sin_cambios_propios_recarga() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        archivos.cambiarFuera("p/a.py", "nuevo de fuera")
        g.cambioExterno("p/a.py")
        assertEquals("nuevo de fuera", g.doc().texto)
        assertEquals(1, g.doc().revisionDisco)
        assertFalse(g.doc().sucio)
    }

    @Test fun test_cambio_externo_con_cambios_propios_avisa() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        g.editar("p/a.py", "mío")
        archivos.cambiarFuera("p/a.py", "ajeno")
        g.cambioExterno("p/a.py")
        assertTrue(g.doc().conflicto)
        assertEquals("mío", g.doc().texto)
    }

    @Test fun test_cambio_externo_propio_se_ignora() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        g.editar("p/a.py", "dos")
        g.guardar("p/a.py")
        val antes = g.doc()
        g.cambioExterno("p/a.py")
        assertEquals(antes, g.doc())
    }

    @Test fun test_binario_no_se_abre_en_el_editor() = runTest {
        val g = guardado()
        archivos.cambiarFuera("p/foto.png", null)
        assertTrue(g.abrir("p/foto.png") is Apertura.NoEditable)
        archivos.fallo = ErrorPuente("ARCHIVO_DEMASIADO_GRANDE", "El archivo supera el límite de 8 MiB.")
        val grande = g.abrir("p/grande.log")
        assertTrue(grande is Apertura.NoEditable && grande.motivo.contains("8 MiB"))
        assertFalse(g.documentos.value.containsKey("p/foto.png"))
    }

    @Test fun test_renombrado_mueve_documento_y_borrador() = runTest {
        val g = guardado()
        archivos.cambiarFuera("p/src/b.py", "b")
        g.abrir("p/src/b.py")
        archivos.fallo = ErrorPuente("DESCONECTADO", "sin conexión")
        g.editar("p/src/b.py", "b2")
        advanceTimeBy(1600); runCurrent()
        archivos.fallo = null
        archivos.disco["p/lib/b.py"] = archivos.disco.remove("p/src/b.py")!!
        g.renombrado("p/src", "p/lib")
        assertFalse(g.documentos.value.containsKey("p/src/b.py"))
        assertEquals("b2", g.doc("p/lib/b.py").texto)
        assertNull(borradores.leer("p/src/b.py"))
        assertEquals("b2", borradores.leer("p/lib/b.py")?.texto)
        g.guardarTodo()
        assertEquals("b2", archivos.texto("p/lib/b.py"))
    }

    @Test fun test_olvidar_bajo_quita_documentos_y_borradores() = runTest {
        val g = guardado()
        archivos.cambiarFuera("p/src/b.py", "b")
        g.abrir("p/src/b.py")
        archivos.fallo = ErrorPuente("DESCONECTADO", "sin conexión")
        g.editar("p/src/b.py", "b2")
        advanceTimeBy(1600); runCurrent()
        g.olvidarBajo("p/src")
        assertFalse(g.documentos.value.containsKey("p/src/b.py"))
        assertNull(borradores.leer("p/src/b.py"))
    }

    @Test fun test_cerrar_guarda_antes() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        g.editar("p/a.py", "dos")
        g.cerrar("p/a.py")
        assertEquals("dos", archivos.texto("p/a.py"))
        assertFalse(g.documentos.value.containsKey("p/a.py"))
    }

    @Test fun test_renombrado_mueve_borradores_de_archivos_cerrados() = runTest {
        val g = guardado()
        borradores.guardar(Borrador("p/src/cerrado.py", 1L, "sin guardar"))
        g.renombrado("p/src", "p/lib")
        assertNull(borradores.leer("p/src/cerrado.py"))
        assertEquals("sin guardar", borradores.leer("p/lib/cerrado.py")?.texto)
        g.olvidarBajo("p/lib")
        assertNull(borradores.leer("p/lib/cerrado.py"))
    }

    @Test fun test_borrador_y_guardado_con_escritura_continua() = runTest {
        val g = guardado()
        g.abrir("p/a.py")
        // Se teclea sin parar (cada 100 ms) durante 8 s.
        var hayBorrador = false
        var escrituraA = -1L
        for (i in 1..80) {
            g.editar("p/a.py", "v$i")
            advanceTimeBy(100); runCurrent()
            if (!hayBorrador && borradores.leer("p/a.py") != null) hayBorrador = i <= 4
            if (escrituraA < 0 && archivos.escrituras > 0) escrituraA = i * 100L
        }
        assertTrue("el borrador debe escribirse antes de 0,5 s aunque no se pare de teclear", hayBorrador)
        assertTrue("debe guardarse en Termux aunque no se pare de teclear (fue a los $escrituraA ms)", escrituraA in 1..6100)
    }

    @Test fun test_recarga_no_pisa_lo_recien_tecleado() = runTest {
        val lento = object : ArchivosDeTexto by archivos {
            var espera: kotlinx.coroutines.CompletableDeferred<Unit>? = null
            override suspend fun leer(ruta: String): ArchivoLeido {
                espera?.await()
                return archivos.leer(ruta)
            }
        }
        borradores = Borradores(temporal.root.resolve("borradores"))
        val g = GuardadoDocumentos(lento, borradores, backgroundScope, io = StandardTestDispatcher(testScheduler))
        g.abrir("p/a.py")
        archivos.cambiarFuera("p/a.py", "de fuera")
        lento.espera = kotlinx.coroutines.CompletableDeferred()
        val recarga = launch { g.cambioExterno("p/a.py") }
        runCurrent()
        g.editar("p/a.py", "lo que tecleé")
        lento.espera!!.complete(Unit)
        recarga.join()
        assertEquals("lo que tecleé", g.doc().texto)
        assertTrue(g.doc().conflicto)
    }
}
