package dev.colmenide.app.configuracion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        assertEquals(10, Paso.TOTAL)
    }

    @Test fun test_fallo_de_termux_vuelve_al_comando_de_apps_externas() {
        assertEquals(todos - Paso.PERMITIR_APPS_EXTERNAS, trasFalloDeTermux(todos))
        assertEquals(Paso.PERMITIR_APPS_EXTERNAS, siguiente(EstadoPasos(trasFalloDeTermux(todos)), termuxInstalado = true, tienePermiso = true))
    }

    @Test fun test_volver_quita_el_paso_anterior_marcado_a_mano() {
        assertEquals(todos - Paso.BATERIA, quitarAnterior(todos, Paso.PAQUETES_BASE))
        // El permiso se comprueba solo: volver desde PROCESOS_SECUNDARIOS va al comando de Termux.
        assertEquals(todos - Paso.PERMITIR_APPS_EXTERNAS, quitarAnterior(todos, Paso.PROCESOS_SECUNDARIOS))
        assertEquals(todos, quitarAnterior(todos, Paso.INSTALAR_TERMUX))
    }

    @Test fun test_pista_de_paquetes_no_culpa_a_allow_external_apps_por_tardar() {
        val texto = pistaPaquetes(dev.colmenide.app.termux.ResultadoTermux.TiempoAgotado)
        assertTrue(texto, texto.contains("20 minutos") && !texto.contains("allow-external-apps"))
        val fallo = pistaPaquetes(dev.colmenide.app.termux.ResultadoTermux.Terminado(100, "", "E: Could not get lock"))
        assertTrue(fallo, fallo.contains("100") && fallo.contains("Could not get lock"))
    }

    @Test fun test_paso_de_lenguajes_se_puede_saltar() {
        val ochoAnteriores = todos - Paso.LENGUAJES - Paso.TEMA
        assertEquals(Paso.LENGUAJES, siguiente(EstadoPasos(ochoAnteriores), termuxInstalado = true, tienePermiso = true))
        assertEquals(Paso.TEMA, siguiente(EstadoPasos(ochoAnteriores + Paso.LENGUAJES), termuxInstalado = true, tienePermiso = true))
    }

    @Test fun test_el_ultimo_paso_es_elegir_el_tema() {
        assertEquals(Paso.TEMA, siguiente(EstadoPasos(todos - Paso.TEMA), termuxInstalado = true, tienePermiso = true))
        assertEquals(Paso.LISTO, siguiente(EstadoPasos(todos), termuxInstalado = true, tienePermiso = true))
        assertEquals(10, Paso.TEMA.numero)
        assertEquals(10, Paso.TOTAL)
    }

    @Test fun test_quien_ya_termino_no_repite_la_configuracion_por_el_paso_nuevo() {
        val antes = (todos - Paso.TEMA).map { it.name }.toSet()
        assertEquals(antes + "TEMA", conPasoDeTema(antes))
        // A quien está a medias no se le salta nada.
        val aMedias = setOf("INSTALAR_TERMUX", "ABRIR_TERMUX")
        assertEquals(aMedias, conPasoDeTema(aMedias))
    }
}
