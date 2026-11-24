package dev.colmenide.app.espacio

import dev.colmenide.app.archivos.Entrada
import dev.colmenide.app.archivos.TipoEntrada
import dev.colmenide.app.puente.ErrorPuente
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArbolArchivosTest {
    /** Sistema de archivos en memoria: ruta de carpeta → entradas. */
    private class ListadorFalso(val carpetas: MutableMap<String, List<Entrada>>) : Listador {
        val llamadas = mutableListOf<String>()
        override suspend fun listar(ruta: String): List<Entrada> {
            llamadas += ruta
            return carpetas[ruta] ?: throw ErrorPuente("NO_EXISTE", "No existe: $ruta.")
        }
    }

    private fun carpeta(nombre: String) = Entrada(nombre, TipoEntrada.CARPETA, 0, 0)
    private fun archivo(nombre: String) = Entrada(nombre, TipoEntrada.ARCHIVO, 1, 1)

    private fun listador() = ListadorFalso(
        mutableMapOf(
            "p" to listOf(carpeta(".git"), carpeta("src"), archivo(".gitignore"), archivo("main.py")),
            "p/src" to listOf(carpeta("util"), archivo("a.py")),
            "p/src/util" to listOf(archivo("b.py")),
        ),
    )

    private fun ArbolArchivos.rutas() = nodos.value.map { it.ruta }

    @Test fun test_carga_la_raiz_con_carpetas_primero() = runTest {
        val arbol = ArbolArchivos("p", listador())
        arbol.cargar()
        assertEquals(listOf("p/src", "p/.gitignore", "p/main.py"), arbol.rutas())
        assertEquals(0, arbol.nodos.value[0].nivel)
    }

    @Test fun test_oculta_la_carpeta_git() = runTest {
        val arbol = ArbolArchivos("p", listador())
        arbol.cargar()
        assertFalse(arbol.rutas().contains("p/.git"))
    }

    @Test fun test_alternar_expande_y_contrae() = runTest {
        val arbol = ArbolArchivos("p", listador())
        arbol.cargar()
        arbol.alternar("p/src")
        assertEquals(listOf("p/src", "p/src/util", "p/src/a.py", "p/.gitignore", "p/main.py"), arbol.rutas())
        assertTrue(arbol.nodos.value[0].expandido)
        assertEquals(1, arbol.nodos.value[1].nivel)
        arbol.alternar("p/src")
        assertEquals(listOf("p/src", "p/.gitignore", "p/main.py"), arbol.rutas())
    }

    @Test fun test_refrescar_vuelve_a_listar_solo_carpetas_cargadas() = runTest {
        val l = listador()
        val arbol = ArbolArchivos("p", l)
        arbol.cargar()
        arbol.alternar("p/src")
        l.carpetas["p/src"] = listOf(carpeta("util"), archivo("a.py"), archivo("c.py"))
        l.llamadas.clear()
        arbol.refrescar(listOf("p/src/c.py", "p/src/util/b.py"))
        assertEquals(listOf("p/src"), l.llamadas)
        assertTrue(arbol.rutas().contains("p/src/c.py"))
    }

    @Test fun test_refrescar_todo_si_truncado() = runTest {
        val l = listador()
        val arbol = ArbolArchivos("p", l)
        arbol.cargar()
        arbol.alternar("p/src")
        l.llamadas.clear()
        arbol.refrescar(emptyList(), todo = true)
        assertEquals(setOf("p", "p/src"), l.llamadas.toSet())
    }

    @Test fun test_carpeta_borrada_deja_de_estar_expandida() = runTest {
        val l = listador()
        val arbol = ArbolArchivos("p", l)
        arbol.cargar()
        arbol.alternar("p/src")
        arbol.alternar("p/src/util")
        l.carpetas.remove("p/src")
        l.carpetas.remove("p/src/util")
        l.carpetas["p"] = listOf(archivo("main.py"))
        arbol.refrescar(listOf("p/src"))
        assertEquals(listOf("p/main.py"), arbol.rutas())
        // Si se vuelve a crear, aparece contraída.
        l.carpetas["p"] = listOf(carpeta("src"), archivo("main.py"))
        l.carpetas["p/src"] = listOf(archivo("nuevo.py"))
        arbol.refrescar(listOf("p/src"))
        assertEquals(listOf("p/src", "p/main.py"), arbol.rutas())
        assertFalse(arbol.nodos.value[0].expandido)
    }

    @Test fun test_alternar_una_carpeta_que_ya_no_existe() = runTest {
        val l = listador()
        val arbol = ArbolArchivos("p", l)
        arbol.cargar()
        l.carpetas.remove("p/src")
        arbol.alternar("p/src")
        assertFalse(arbol.nodos.value.single { it.ruta == "p/src" }.expandido)
    }

    @Test fun test_revelar_expande_los_padres() = runTest {
        val arbol = ArbolArchivos("p", listador())
        arbol.cargar()
        arbol.revelar("p/src/util/b.py")
        assertTrue(arbol.rutas().contains("p/src/util/b.py"))
        assertEquals(2, arbol.nodos.value.single { it.ruta == "p/src/util/b.py" }.nivel)
    }

    @Test fun test_primera_carga_fallida_se_reintenta() = runTest {
        val l = listador()
        val sinConexion = Listador { ruta -> if (falla) throw ErrorPuente("DESCONECTADO", "sin conexión") else l.listar(ruta) }
        val arbol = ArbolArchivos("p", sinConexion)
        falla = true
        try { arbol.cargar() } catch (e: ErrorPuente) { }
        assertFalse(arbol.cargado.value)
        falla = false
        arbol.refrescar(emptyList(), todo = true)
        assertTrue(arbol.cargado.value)
        assertEquals(listOf("p/src", "p/.gitignore", "p/main.py"), arbol.rutas())
    }

    private var falla = false
}
