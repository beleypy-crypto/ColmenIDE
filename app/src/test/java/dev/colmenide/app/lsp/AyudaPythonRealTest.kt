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
import org.junit.Assert.assertEquals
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
            val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython(motor = MotorTipos.PYREFLY) })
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
            assertTrue(auto.ediciones.any { it.texto.contains(" import ") })
            val simbolos = ayuda.simbolos("p/a.py", "class A:\n    def f(self):\n        pass\n\ndef g():\n    pass\n")!!
            println("SIMBOLOS: $simbolos")
            assertEquals(listOf("A", "f", "g"), simbolos.map { it.nombre })
            assertEquals(listOf("clase", "método", "función"), simbolos.map { it.tipo })
            ayuda.detener()
        } finally {
            alcance.cancel()
            canal.cerrarTodo()
            puente.detener()
            hilo.close()
        }
    }

    @Test fun test_arreglos_formato_y_paquetes_reales() = runBlocking<Unit> {
        val prefijo = System.getenv("COLMENIDE_PREFIJO_LSP")?.let(::File)
        assumeTrue("sin COLMENIDE_PREFIJO_LSP", prefijo != null)
        val hilo = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val alcance = CoroutineScope(SupervisorJob() + hilo)
        val puente = PuenteDePrueba.arrancar(prefijoReal = prefijo)
        val canal = CanalCambiable(puente)
        try {
            File(puente.raiz, "p").mkdirs()
            canal.reconectar()
            val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython(motor = MotorTipos.PYREFLY) })
            val texto = "import time\nimport os\nimport langchain\n\n\ndef f( a,b ):\n    x=1\n    return a+b\n"
            ayuda.abrir("p/a.py", texto)
            withTimeout(60.seconds) {
                while (ayuda.diagnosticos.value["p/a.py"].orEmpty().map { it.fuente }.toSet() != setOf("Pyrefly", "Ruff")) delay(100)
            }
            val diags = ayuda.diagnosticos.value.getValue("p/a.py")
            // El paquete que falta se reconoce (y la persona puede instalarlo con uv).
            val faltante = diags.firstNotNullOf { moduloFaltante(it) }
            assertEquals("langchain", faltante)
            // Arreglos de Ruff para un import sin usar y de Pyrefly para el mismo problema.
            val sinUsar = diags.first { it.codigo == "F401" }
            val acciones = ayuda.acciones("p/a.py", sinUsar, texto)!!
            println("ACCIONES: " + acciones.joinToString { it.titulo })
            assertTrue(acciones.any { it.titulo.contains("Remove unused import") })
            val ordenar = ayuda.ordenarImports("p/a.py", texto)!!
            val todo = ayuda.arreglarTodo("p/a.py", texto)!!
            val formato = ayuda.formatear("p/a.py", texto)!!
            println("ORDENAR=${ordenar.size} ARREGLAR=${todo.size} FORMATO=${formato.size} -> " + formato.firstOrNull()?.texto?.replace("\n", "\\n"))
            assertTrue(ordenar.isNotEmpty() && todo.isNotEmpty() && formato.isNotEmpty())
            assertTrue(formato.first().texto.contains("def f(a, b):"))
            ayuda.detener()
        } finally {
            alcance.cancel()
            canal.cerrarTodo()
            puente.detener()
            hilo.close()
        }
    }

    @Test fun test_pyright_real_con_configuracion_pro() = runBlocking<Unit> {
        val prefijo = System.getenv("COLMENIDE_PREFIJO_LSP")?.let(::File)
        assumeTrue("sin COLMENIDE_PREFIJO_LSP con uv-tools/pyright", prefijo != null && File(prefijo, "uv-tools/pyright").exists())
        val hilo = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val alcance = CoroutineScope(SupervisorJob() + hilo)
        val puente = PuenteDePrueba.arrancar(prefijoReal = prefijo)
        val canal = CanalCambiable(puente)
        try {
            File(puente.raiz, "p").mkdirs()
            // Un archivo cerrado con un error: con «revisar todo el proyecto» también sale.
            File(puente.raiz, "p/otro.py").writeText("def f() -> int:\n    return 'no'\n")
            canal.reconectar()
            val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython() })
            ayuda.abrir("p/a.py", "import langchain\nx: int = 'a'\n")
            try {
                withTimeout(90.seconds) {
                    while (ayuda.diagnosticos.value["p/a.py"].orEmpty().none { it.fuente == "Pyright" }) delay(200)
                }
            } catch (e: Exception) {
                throw AssertionError("estado=${ayuda.estado.value} motor=${ayuda.motor.value} diagnosticos=${ayuda.diagnosticos.value}")
            }
            assertEquals("pyright", ayuda.motor.value)
            val diags = ayuda.diagnosticos.value.getValue("p/a.py")
            println("PYRIGHT: " + diags.joinToString("\n") { "${it.fuente} ${it.codigo} ${it.linea}:${it.columna} ${it.mensaje}" })
            assertEquals("langchain", diags.firstNotNullOfOrNull { moduloFaltante(it) })
            assertTrue(diags.any { it.fuente == "Pyright" && it.linea == 1 })
            withTimeout(60.seconds) { while ("p/otro.py" !in ayuda.diagnosticos.value) delay(200) }
            // Auto-import, información y símbolos.
            ayuda.cambiar("p/a.py", "x = 1\nPat")
            val auto = withTimeout(30.seconds) {
                var r: Sugerencia? = null
                while (r == null) {
                    // Pyright da pocas a la vez (lista incompleta): vale cualquiera que traiga su import.
                    r = ayuda.completar("p/a.py", 1, 3, texto = "x = 1\nPat")?.firstOrNull { it.ediciones.isNotEmpty() }
                    if (r == null) delay(300)
                }
                r
            }
            println("AUTO: ${auto.ediciones}")
            assertTrue(auto.ediciones.any { it.texto.contains(" import ") })
            val info = ayuda.informacion("p/a.py", 0, 0, texto = "print(1)\n")
            println("HOVER: $info")
            assertTrue(info.orEmpty().contains("print"))
            val simbolos = ayuda.simbolos("p/a.py", "class A:\n    def f(self):\n        pass\n\ndef g():\n    pass\n")!!
            assertEquals(listOf("A", "f", "g"), simbolos.map { it.nombre })
            ayuda.detener()
        } finally {
            alcance.cancel()
            canal.cerrarTodo()
            puente.detener()
            hilo.close()
        }
    }

    @Test fun test_pyright_real_solo_archivos_abiertos() = runBlocking<Unit> {
        val prefijo = System.getenv("COLMENIDE_PREFIJO_LSP")?.let(::File)
        assumeTrue("sin COLMENIDE_PREFIJO_LSP con uv-tools/pyright", prefijo != null && File(prefijo, "uv-tools/pyright").exists())
        val hilo = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val alcance = CoroutineScope(SupervisorJob() + hilo)
        val puente = PuenteDePrueba.arrancar(prefijoReal = prefijo)
        val canal = CanalCambiable(puente)
        try {
            File(puente.raiz, "p").mkdirs()
            canal.reconectar()
            val ayuda = AyudaPython(canal, "p", alcance, opciones = { OpcionesPython(todoElProyecto = false) })
            ayuda.abrir("p/a.py", "x: int = 'a'\n")
            try {
                withTimeout(60.seconds) {
                    while (ayuda.diagnosticos.value["p/a.py"].orEmpty().none { it.fuente == "Pyright" }) delay(200)
                }
            } catch (e: Exception) {
                throw AssertionError("estado=${ayuda.estado.value} motor=${ayuda.motor.value} diagnosticos=${ayuda.diagnosticos.value}")
            }
            assertTrue(ayuda.informacion("p/a.py", 0, 0).orEmpty().contains("x"))
            ayuda.detener()
        } finally {
            alcance.cancel()
            canal.cerrarTodo()
            puente.detener()
            hilo.close()
        }
    }
}
