package dev.colmenide.app.configuracion

import org.junit.Assert.assertEquals
import org.junit.Test

class PasosConfiguracionTest {
    private val todos = Paso.entries.filter { it != Paso.LISTO }.toSet()

    @Test fun test_empieza_por_instalar_termux_si_no_esta() =
        assertEquals(Paso.INSTALAR_TERMUX, siguiente(EstadoPasos(emptySet()), termuxInstalado = false, tienePermiso = false))

    @Test fun test_retoma_en_el_primer_paso_pendiente() {
        val hechos = setOf(Paso.INSTALAR_TERMUX, Paso.ABRIR_TERMUX, Paso.PERMITIR_APPS_EXTERNAS, Paso.PERMISO_COMANDOS, Paso.PROCESOS_SECUNDARIOS, Paso.BATERIA)
        assertEquals(Paso.PAQUETES_BASE, siguiente(EstadoPasos(hechos), termuxInstalado = true, tienePermiso = true))
    }

    @Test fun test_termux_desinstalado_vuelve_al_primer_paso() =
        assertEquals(Paso.INSTALAR_TERMUX, siguiente(EstadoPasos(todos), termuxInstalado = false, tienePermiso = true))

    @Test fun test_permiso_retirado_vuelve_a_pedirlo() =
        assertEquals(Paso.PERMISO_COMANDOS, siguiente(EstadoPasos(todos), termuxInstalado = true, tienePermiso = false))

    @Test fun test_todo_hecho_es_listo() =
        assertEquals(Paso.LISTO, siguiente(EstadoPasos(todos), termuxInstalado = true, tienePermiso = true))

    @Test fun test_numero_de_paso_para_la_cabecera() {
        assertEquals(1, Paso.INSTALAR_TERMUX.numero)
        assertEquals(8, Paso.PUENTE.numero)
        assertEquals(8, Paso.TOTAL)
    }
}
