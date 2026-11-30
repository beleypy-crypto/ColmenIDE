package dev.colmenide.app.agente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MencionesTest {
    private val indice = listOf(
        "main.py", "README.md", "src/app.py", "src/util/ayuda.py", "src/util/fechas.py",
        "tests/test_app.py", "docs/guia.md", "build.gradle.kts", ".env",
    )

    // --- el término que se está escribiendo ---

    @Test fun test_termino_activo_al_escribir_una_arroba() {
        val t = terminoActivo("mira @src/ap", 12)!!
        assertEquals(5, t.inicio)
        assertEquals(12, t.fin)
        assertEquals("src/ap", t.consulta)
    }

    @Test fun test_termino_activo_en_medio_del_texto() {
        val t = terminoActivo("mira @src/ap y más", 12)!!
        assertEquals("src/ap", t.consulta)
        assertEquals(12, t.fin)
    }

    @Test fun test_arroba_sola_abre_la_lista_y_el_cursor_antes_de_la_arroba_no() {
        assertEquals("", terminoActivo("@", 1)!!.consulta)
        assertNull(terminoActivo("@ab", 0))
        assertNull(terminoActivo("hola", 4))
        assertNull(terminoActivo("hola @a b", 9))              // el cursor ya salió del término
        assertNull(terminoActivo("a@b.com", 7))                // un correo no es una mención
        assertNull(terminoActivo("", 0))
        assertNull(terminoActivo("@x", 99))                    // cursor fuera de rango
    }

    // --- sugerencias ---

    @Test fun test_sugiere_archivos_y_carpetas_por_coincidencia() {
        val s = sugerencias("util", indice, abiertos = emptyList(), haySeleccionable = false)
        assertTrue(s.any { it is Sugerencia.Ruta && it.ruta == "src/util/" && it.esCarpeta })
        assertTrue(s.any { it is Sugerencia.Ruta && it.ruta == "src/util/ayuda.py" && !it.esCarpeta })
    }

    @Test fun test_sin_consulta_salen_los_abiertos_y_seleccionado_primero() {
        val s = sugerencias("", indice, abiertos = listOf("src/app.py"), haySeleccionable = true)
        assertEquals(Sugerencia.Seleccionado, s[0])
        assertEquals("src/app.py", (s[1] as Sugerencia.Ruta).ruta)
    }

    @Test fun test_seleccionado_solo_si_hay_algo_que_seleccionar_y_la_consulta_casa() {
        assertTrue(sugerencias("selec", indice, emptyList(), haySeleccionable = true).contains(Sugerencia.Seleccionado))
        assertFalse(sugerencias("selec", indice, emptyList(), haySeleccionable = false).contains(Sugerencia.Seleccionado))
        assertFalse(sugerencias("app", indice, emptyList(), haySeleccionable = true).contains(Sugerencia.Seleccionado))
    }

    @Test fun test_los_secretos_y_binarios_no_se_sugieren_y_el_maximo_se_respeta() {
        val s = sugerencias("env", indice + "logo.png", emptyList(), haySeleccionable = false)
        assertTrue(s.none { it is Sugerencia.Ruta && it.ruta == ".env" })
        val muchos = (1..500).map { "src/archivo$it.py" }
        assertEquals(8, sugerencias("archivo", muchos, emptyList(), haySeleccionable = false).size)
        assertEquals(3, sugerencias("archivo", muchos, emptyList(), haySeleccionable = false, maximo = 3).size)
    }

    @Test fun test_la_consulta_con_barra_final_lista_lo_que_hay_dentro_de_la_carpeta() {
        val s = sugerencias("src/", indice, emptyList(), haySeleccionable = false)
        assertTrue(s.any { it is Sugerencia.Ruta && it.ruta == "src/app.py" })
        assertTrue(s.any { it is Sugerencia.Ruta && it.ruta == "src/util/" })
        assertTrue(s.none { it is Sugerencia.Ruta && it.ruta == "docs/guia.md" })
    }

    // --- aplicar una sugerencia ---

    @Test fun test_elegir_una_sugerencia_reemplaza_el_termino_y_deja_el_cursor_despues() {
        val t = terminoActivo("mira @ap y más", 8)!!
        val (texto, cursor) = aplicarSugerencia("mira @ap y más", t, Sugerencia.Ruta("src/app.py", false))
        assertEquals("mira @src/app.py  y más", texto)
        assertEquals("mira @src/app.py ".length, cursor)
    }

    @Test fun test_elegir_una_carpeta_no_pone_espacio_para_seguir_escribiendo() {
        val t = terminoActivo("@ut", 3)!!
        val (texto, cursor) = aplicarSugerencia("@ut", t, Sugerencia.Ruta("src/util/", true))
        assertEquals("@src/util/", texto)
        assertEquals(texto.length, cursor)
    }

    @Test fun test_elegir_seleccionado() {
        val t = terminoActivo("@sel", 4)!!
        assertEquals("@Seleccionado " to 14, aplicarSugerencia("@sel", t, Sugerencia.Seleccionado))
    }

    // --- menciones dentro de un mensaje ---

    @Test fun test_extrae_archivos_carpetas_y_seleccionado() {
        val m = extraerMenciones("revisa @src/app.py y @src/util/ y @Seleccionado, gracias", indice)
        assertEquals(
            listOf(Mencion.Archivo("src/app.py"), Mencion.Carpeta("src/util/"), Mencion.Seleccionado),
            m,
        )
    }

    @Test fun test_la_puntuacion_final_no_forma_parte_de_la_ruta() {
        assertEquals(listOf(Mencion.Archivo("main.py")), extraerMenciones("¿Qué hace @main.py?", indice))
        assertEquals(listOf(Mencion.Archivo("README.md")), extraerMenciones("(ver @README.md).", indice))
    }

    @Test fun test_una_carpeta_sin_barra_final_se_reconoce_si_existe() {
        assertEquals(listOf(Mencion.Carpeta("src/util/")), extraerMenciones("mira @src/util", indice))
    }

    @Test fun test_lo_que_no_existe_o_es_un_correo_no_es_mencion_y_no_se_repite() {
        assertTrue(extraerMenciones("hola @juan, escribe a a@b.com y @no/existe.py", indice).isEmpty())
        assertEquals(1, extraerMenciones("@main.py @main.py @main.py", indice).size)
        assertTrue(extraerMenciones("", indice).isEmpty())
        assertTrue(extraerMenciones("@", indice).isEmpty())
    }

    @Test fun test_los_trozos_del_mensaje_marcan_las_menciones_para_pintarlas_azules() {
        val t = trozosDeMensaje("mira @src/app.py y @Seleccionado ok", indice)
        assertEquals(listOf("mira ", "@src/app.py", " y ", "@Seleccionado", " ok"), t.map { it.texto })
        assertEquals(listOf(false, true, false, true, false), t.map { it.esMencion })
        assertEquals("mira @src/app.py y @Seleccionado ok", t.joinToString("") { it.texto })
        assertEquals(listOf(TrozoMensaje("sin menciones", false)), trozosDeMensaje("sin menciones", indice))
    }
}
