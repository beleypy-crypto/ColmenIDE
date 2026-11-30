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

    @Test fun test_temas_de_la_app() {
        val almacen = AlmacenMemoria()
        val a = Ajustes(almacen)
        assertEquals(dev.colmenide.app.ui.TEMA_OSCURO_POR_DEFECTO, a.temaOscuro.value)
        assertEquals(dev.colmenide.app.ui.TEMA_CLARO_POR_DEFECTO, a.temaClaro.value)
        a.cambiarTemaOscuro("monokai")
        a.cambiarTemaClaro("github-light")
        val b = Ajustes(almacen)
        assertEquals("monokai", b.temaOscuro.value)
        assertEquals("github-light", b.temaClaro.value)
        // Un tema que no existe (o uno claro en la lista de oscuros) vuelve al de siempre.
        almacen.escribir("tema_oscuro", "no-existe")
        almacen.escribir("tema_claro", "monokai")
        val c = Ajustes(almacen)
        assertEquals(dev.colmenide.app.ui.TEMA_OSCURO_POR_DEFECTO, c.temaOscuro.value)
        assertEquals(dev.colmenide.app.ui.TEMA_CLARO_POR_DEFECTO, c.temaClaro.value)
    }

    @Test fun test_fuente_del_editor() {
        val almacen = AlmacenMemoria()
        val a = Ajustes(almacen)
        assertEquals(FuenteCodigo.SISTEMA, a.fuente.value)
        a.cambiarFuente(FuenteCodigo.FIRA_CODE)
        assertEquals(FuenteCodigo.FIRA_CODE, Ajustes(almacen).fuente.value)
        almacen.escribir("fuente", "COMIC")
        assertEquals(FuenteCodigo.SISTEMA, Ajustes(almacen).fuente.value)
    }

    @Test fun test_puente_en_sesion_de_termux_apagado_por_defecto_y_se_recuerda() {
        val almacen = AlmacenMemoria()
        assertEquals(false, Preferencias(almacen).puenteEnSesion)
        Preferencias(almacen).puenteEnSesion = true
        assertEquals(true, Preferencias(almacen).puenteEnSesion)
    }
}
