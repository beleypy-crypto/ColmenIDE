package dev.colmenide.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AjustesTest {
    @Test fun test_valores_por_defecto() {
        val a = Ajustes(AlmacenMemoria())
        assertEquals(15f, a.tamanoLetra.value)
        assertEquals(ModoTema.OSCURO, a.tema.value)
    }

    @Test fun test_se_guardan_y_se_leen() {
        val almacen = AlmacenMemoria()
        val a = Ajustes(almacen)
        a.cambiarTamano(18.3f)
        a.cambiarTema(ModoTema.CLARO)
        assertEquals(18.5f, a.tamanoLetra.value)
        val b = Ajustes(almacen)
        assertEquals(18.5f, b.tamanoLetra.value)
        assertEquals(ModoTema.CLARO, b.tema.value)
    }

    @Test fun test_valores_fuera_de_rango() {
        val almacen = AlmacenMemoria()
        val a = Ajustes(almacen)
        a.cambiarTamano(40f)
        assertEquals(24f, a.tamanoLetra.value)
        a.cambiarTamano(2f)
        assertEquals(11f, a.tamanoLetra.value)
        almacen.escribir("tamano_letra", "abc")
        almacen.escribir("tema", "MORADO")
        val b = Ajustes(almacen)
        assertEquals(15f, b.tamanoLetra.value)
        assertEquals(ModoTema.OSCURO, b.tema.value)
    }

    @Test fun test_ajustes_de_python() {
        val almacen = AlmacenMemoria()
        val a = Ajustes(almacen)
        assertEquals(dev.colmenide.app.lsp.OpcionesPython(), a.python.value) // Pyright, «standard», todo el proyecto
        a.cambiarPython(dev.colmenide.app.lsp.OpcionesPython(dev.colmenide.app.lsp.MotorTipos.PYREFLY, "strict", false))
        assertEquals(dev.colmenide.app.lsp.OpcionesPython(dev.colmenide.app.lsp.MotorTipos.PYREFLY, "strict", false), Ajustes(almacen).python.value)
        almacen.escribir("python_motor", "OTRO")
        almacen.escribir("python_nivel", "extremo")
        assertEquals(dev.colmenide.app.lsp.OpcionesPython(todoElProyecto = false), Ajustes(almacen).python.value)
    }
}
