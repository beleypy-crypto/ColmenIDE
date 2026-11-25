package dev.colmenide.app.lsp

import dev.colmenide.app.CanalCambiable
import dev.colmenide.app.PuenteDePrueba
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

/**
 * Pyrefly y Ruff de verdad. Solo corre con COLMENIDE_PREFIJO_LSP apuntando a un prefijo con
 * bin/pyrefly, bin/ruff y bin/bash (como el de Termux).
 */
class AyudaPythonRealTest {
    @Test fun test_pyrefly_y_ruff_reales() = runBlocking<Unit> {
        val prefijo = System.getenv("COLMENIDE_PREFIJO_LSP")?.let(::File)
        assumeTrue("sin COLMENIDE_PREFIJO_LSP", prefijo != null)
        val hilo = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val alcance = CoroutineScope(SupervisorJob() + hilo)
        val puente = PuenteDePrueba.arrancar(prefijoReal = prefijo)
        val canal = CanalCambiable(puente)
        try {
            File(puente.raiz, "p").mkdirs()
            canal.reconectar()
            val ayuda = AyudaPython(canal, "p", alcance)
            ayuda.abrir("p/a.py", "import os\nx: int = 'a'\nos.pa\n")
            try {
                withTimeout(60.seconds) {
                    while (ayuda.diagnosticos.value["p/a.py"].orEmpty().map { it.fuente }.toSet() != setOf("Pyrefly", "Ruff")) delay(100)
                }
            } catch (e: Exception) {
                throw AssertionError("estado=${ayuda.estado.value} diagnosticos=${ayuda.diagnosticos.value}")
            }
            val diags = ayuda.diagnosticos.value.getValue("p/a.py")
            println("DIAGNOSTICOS: " + diags.joinToString("\n") { "${it.fuente} ${it.linea}:${it.columna} ${it.severidad} ${it.mensaje}" })
            assertTrue(diags.any { it.fuente == "Pyrefly" && it.linea == 1 })
            ayuda.cambiar("p/a.py", "import os\nx: int = 1\nos.pa")
            val lista = ayuda.completar("p/a.py", 2, 5)!!
            println("SUGERENCIAS: " + lista.take(8).joinToString { "${it.etiqueta}(${it.tipo})" })
            assertTrue(lista.any { it.etiqueta == "path" || it.etiqueta == "pathsep" })
            // Un nombre de otro módulo trae su import como edición extra (auto-import).
            ayuda.cambiar("p/a.py", "x = 1\nPat")
            val auto = ayuda.completar("p/a.py", 1, 3, texto = "x = 1\nPat")!!.single { it.etiqueta == "Path" }
            assertTrue(auto.ediciones.any { it.texto.contains("from pathlib import Path") })
            ayuda.detener()
        } finally {
            alcance.cancel()
            canal.cerrarTodo()
            puente.detener()
            hilo.close()
        }
    }
}
