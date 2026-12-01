package dev.colmenide.app.espacio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuEspacioTest {
    @Test fun test_con_un_archivo_python_hay_cuatro_grupos_en_orden() {
        val g = gruposMenu(hayArchivo = true, esPython = true, puedeGuardar = true, hayVistaPrevia = true)
        assertEquals(listOf("Ir a", "Editar", "Código Python", "Herramientas"), g.map { it.titulo })
    }

    @Test fun test_deshacer_rehacer_y_guardar_van_juntos_en_una_fila_al_principio_de_editar() {
        val editar = gruposMenu(hayArchivo = true, esPython = false, puedeGuardar = true, hayVistaPrevia = false).first { it.titulo == "Editar" }
        assertEquals(listOf(AccionMenu.DESHACER, AccionMenu.REHACER, AccionMenu.GUARDAR), editar.items.filter { it.enFila }.map { it.accion })
        assertEquals(AccionMenu.DESHACER, editar.items.first().accion)
    }

    @Test fun test_cada_accion_tiene_su_propio_icono() {
        val items = gruposMenu(hayArchivo = true, esPython = true, puedeGuardar = true, hayVistaPrevia = true).flatMap { it.items }
        assertEquals(items.size, items.map { it.icono }.toSet().size)
        assertEquals(items.size, items.map { it.accion }.toSet().size)
    }

    @Test fun test_sin_archivo_no_hay_editar_y_sin_python_no_hay_sus_herramientas() {
        val sinArchivo = gruposMenu(hayArchivo = false, esPython = false, puedeGuardar = false, hayVistaPrevia = false)
        assertFalse(sinArchivo.any { it.titulo == "Editar" })
        val acciones = sinArchivo.flatMap { it.items }.map { it.accion }
        assertFalse(AccionMenu.FORMATEAR in acciones)
        assertFalse(AccionMenu.DEFINICION in acciones)
        // El entorno de Python y abrir por nombre siguen a mano.
        assertTrue(AccionMenu.ENTORNO_PYTHON in acciones && AccionMenu.ABRIR_RAPIDO in acciones)
        assertTrue(sinArchivo.none { it.items.isEmpty() })
    }

    @Test fun test_guardar_y_vista_previa_se_desactivan_cuando_no_toca() {
        val items = gruposMenu(hayArchivo = true, esPython = false, puedeGuardar = false, hayVistaPrevia = false).flatMap { it.items }
        assertFalse(items.first { it.accion == AccionMenu.GUARDAR }.habilitado)
        assertFalse(items.first { it.accion == AccionMenu.VISTA_PREVIA }.habilitado)
    }

    @Test fun test_pulsar_la_pestana_abierta_cierra_el_panel_y_otra_lo_cambia() {
        assertEquals(Panel.OCULTO to PestanaInferior.TERMINAL, alPulsarPestana(Panel.MITAD, PestanaInferior.TERMINAL, PestanaInferior.TERMINAL))
        assertEquals(Panel.MITAD to PestanaInferior.PROBLEMAS, alPulsarPestana(Panel.MITAD, PestanaInferior.TERMINAL, PestanaInferior.PROBLEMAS))
        assertEquals(Panel.MITAD to PestanaInferior.AGENTE, alPulsarPestana(Panel.OCULTO, PestanaInferior.TERMINAL, PestanaInferior.AGENTE))
        assertEquals(Panel.COMPLETO to PestanaInferior.TERMINAL, alPulsarPestana(Panel.COMPLETO, PestanaInferior.PROBLEMAS, PestanaInferior.TERMINAL))
    }

    @Test fun test_ejecutar_siempre_ensena_la_terminal() {
        assertEquals(Panel.MITAD to PestanaInferior.TERMINAL, alLanzar(Panel.OCULTO))
        assertEquals(Panel.COMPLETO to PestanaInferior.TERMINAL, alLanzar(Panel.COMPLETO))
        assertEquals(Panel.MITAD to PestanaInferior.TERMINAL, alLanzar(Panel.MITAD))
    }

    @Test fun test_en_el_telefono_colmenagent_se_abre_a_pantalla_completa() {
        // Con el teclado abierto, a media pantalla no le cabe ni la caja de texto.
        assertEquals(Panel.COMPLETO to PestanaInferior.AGENTE, alPulsarPestana(Panel.OCULTO, PestanaInferior.TERMINAL, PestanaInferior.AGENTE, agenteCompleto = true))
        assertEquals(Panel.COMPLETO to PestanaInferior.AGENTE, alPulsarPestana(Panel.MITAD, PestanaInferior.TERMINAL, PestanaInferior.AGENTE, agenteCompleto = true))
        assertEquals(Panel.OCULTO to PestanaInferior.AGENTE, alPulsarPestana(Panel.COMPLETO, PestanaInferior.AGENTE, PestanaInferior.AGENTE, agenteCompleto = true))
    }
}
