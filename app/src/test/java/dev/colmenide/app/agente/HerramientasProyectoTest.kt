package dev.colmenide.app.agente

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HerramientasProyectoTest {
    private val archivos = mutableMapOf(
        "main.py" to "import os\n\ndef main():\n    print('hola')\n\nclass App:\n    def correr(self):\n        pass\n",
        "README.md" to "# Mi proyecto\nUna prueba.\n",
        "src/util.py" to "def ayuda():\n    return 1\n",
        "src/datos/x.py" to "X = 1\n",
        ".env" to "CLAVE=123\n",
        "logo.png" to "binario",
        "build/out.txt" to "generado",
        "salida.log" to "registro",
    )
    private val leidos = mutableListOf<String>()
    private val busquedas = mutableListOf<String>()
    private var truncar = false

    private fun herramientas(presupuesto: Int = 40_000, git: ReglasGitignore? = ReglasGitignore.desde("*.log")) = HerramientasProyecto(
        indice = archivos.keys.toList(),
        leer = { r -> leidos += r; archivos[r] },
        buscar = { texto, _ ->
            busquedas += texto
            BusquedaAgente(
                archivos.flatMap { (ruta, t) -> t.lines().mapIndexedNotNull { i, l -> if (texto in l) Coincidencia(ruta, i + 1, l) else null } },
                truncado = truncar,
            )
        },
        git = git,
        presupuestoTokens = presupuesto,
    )

    private fun llamar(h: HerramientasProyecto, nombre: String, args: String) = runBlocking { h.ejecutar(LlamadaHerramienta("c", nombre, args)) }

    @Test fun test_ofrece_las_cuatro_herramientas_de_solo_lectura() {
        assertEquals(listOf("listar_carpeta", "leer_archivo", "buscar_texto", "simbolos"), herramientas().definiciones.map { it.nombre })
    }

    @Test fun test_listar_la_raiz_y_una_carpeta() {
        val h = herramientas()
        val raiz = llamar(h, "listar_carpeta", """{"ruta":""}""")
        assertTrue(raiz.texto, raiz.texto.contains("src/ (2 archivos)"))
        assertTrue(raiz.texto, raiz.texto.contains("main.py"))
        assertTrue(raiz.texto, raiz.texto.contains(".env (secreto: no se puede leer)"))
        assertFalse("las carpetas generadas no se listan", raiz.texto.contains("build"))
        assertEquals("Listó la raíz del proyecto", raiz.paso)
        val src = llamar(h, "listar_carpeta", """{"ruta":"src"}""")
        assertTrue(src.texto, src.texto.contains("util.py") && src.texto.contains("datos/ (1 archivo)"))
        assertEquals("Listó src/", src.paso)
    }

    @Test fun test_leer_un_archivo_con_numeros_de_linea_y_un_rango() {
        val h = herramientas()
        val todo = llamar(h, "leer_archivo", """{"ruta":"main.py"}""")
        assertTrue(todo.texto, todo.texto.contains("3| def main():"))
        assertEquals("Leyó main.py", todo.paso)
        val parte = llamar(h, "leer_archivo", """{"ruta":"main.py","desde":6,"hasta":7}""")
        assertTrue(parte.texto, parte.texto.contains("6| class App:") && parte.texto.contains("7|     def correr(self):"))
        assertFalse(parte.texto.contains("1| import os"))
        assertEquals("Leyó main.py (líneas 6–7)", parte.paso)
        assertEquals(setOf("main.py"), h.leidos)
    }

    @Test fun test_secretos_binarios_generados_gitignore_e_inexistentes_no_se_leen() {
        val h = herramientas()
        for ((ruta, motivo) in listOf(".env" to "claves", "logo.png" to "no es texto", "build/out.txt" to "carpeta", "salida.log" to ".gitignore")) {
            val r = llamar(h, "leer_archivo", """{"ruta":"$ruta"}""")
            assertTrue("$ruta → ${r.texto}", r.texto.startsWith("No se puede leer") && r.texto.contains(motivo))
        }
        assertTrue(llamar(h, "leer_archivo", """{"ruta":"no/existe.py"}""").texto.contains("No existe"))
        assertTrue(llamar(h, "leer_archivo", """{"ruta":"../../etc/passwd"}""").texto.startsWith("Ruta no válida"))
        assertTrue("nunca se pidió al puente nada prohibido", leidos.isEmpty())
    }

    @Test fun test_buscar_texto_sin_resultados_de_archivos_prohibidos() {
        val h = herramientas()
        val r = llamar(h, "buscar_texto", """{"texto":"CLAVE"}""")
        assertFalse(r.texto, r.texto.contains("123"))
        val d = llamar(h, "buscar_texto", """{"texto":"def"}""")
        assertTrue(d.texto, d.texto.contains("main.py:3: def main():") && d.texto.contains("src/util.py:1: def ayuda():"))
        assertEquals("Buscó «def»: 3 resultados", d.paso)
    }

    @Test fun test_simbolos_de_un_archivo() {
        val r = llamar(herramientas(), "simbolos", """{"ruta":"main.py"}""")
        assertTrue(r.texto, r.texto.contains("línea 3: función main") && r.texto.contains("línea 6: clase App") && r.texto.contains("línea 7: "))
        assertEquals("Vio las funciones y clases de main.py", r.paso)
    }

    @Test fun test_el_presupuesto_de_tokens_corta_la_lectura() {
        archivos["grande.py"] = "valor_muy_largo_de_ejemplo = 12345678901\n".repeat(300) // ≈ 12 000 caracteres en 300 líneas
        val h = herramientas(presupuesto = 2_000)
        val r = llamar(h, "leer_archivo", """{"ruta":"grande.py"}""")
        assertTrue(r.texto.takeLast(300), r.texto.contains("límite"))
        assertTrue(r.texto.contains("1| valor_muy_largo")) // lo que cabe sí se entrega
        assertTrue(h.tokensUsados <= 2_000)
    }

    @Test fun test_archivo_largo_se_entrega_por_partes() {
        archivos["largo.py"] = (1..1000).joinToString("\n") { "linea_$it = $it" }
        val r = llamar(herramientas(), "leer_archivo", """{"ruta":"largo.py"}""")
        assertTrue(r.texto.contains("400| linea_400"))
        assertFalse(r.texto.contains("401| "))
        assertTrue(r.texto, r.texto.contains("desde") && r.texto.contains("401"))
    }

    @Test fun test_argumentos_rotos_o_herramienta_desconocida_no_rompen() {
        val h = herramientas()
        assertTrue(llamar(h, "leer_archivo", "no es json").texto.startsWith("Argumentos no válidos"))
        assertTrue(llamar(h, "leer_archivo", "{}").texto.startsWith("Argumentos no válidos"))
        assertTrue(llamar(h, "borrar_todo", "{}").texto.contains("no existe"))
    }

    @Test fun test_mapa_del_proyecto_con_arbol_y_readme_sin_secretos() = runBlocking<Unit> {
        val m = mapaProyecto(archivos.keys.toList()) { r -> archivos[r] }
        assertTrue(m, m.contains("8 archivos") || m.contains("archivos"))
        assertTrue(m, m.contains("src/") && m.contains("main.py"))
        assertTrue(m, m.contains("# Mi proyecto"))
        assertFalse(m, m.contains("CLAVE"))
        assertFalse(m, m.contains("build/"))
    }

    @Test fun test_si_la_busqueda_se_corto_se_le_dice_al_modelo() {
        truncar = true
        val r = llamar(herramientas(), "buscar_texto", """{"texto":"def"}""")
        assertTrue(r.texto, r.texto.contains("se cortó"))
    }

    @Test fun test_rutas_con_dos_puntos_o_barra_invertida_no_valen_ni_para_buscar() {
        val h = herramientas()
        val fuera = llamar(h, "buscar_texto", """{"texto":"x","ruta":".."}""")
        assertTrue(fuera.texto, fuera.texto.startsWith("Ruta no válida"))
        val fuera2 = llamar(h, "listar_carpeta", """{"ruta":"src/../.."}""")
        assertTrue(fuera2.texto, fuera2.texto.startsWith("Ruta no válida"))
        val barra = llamar(h, "leer_archivo", """{"ruta":"src\\util.py"}""")
        assertTrue(barra.texto, barra.texto.startsWith("Ruta no válida"))
        assertTrue(busquedas.isEmpty())
    }

    @Test fun test_una_linea_enorme_se_recorta_sin_hablar_de_limite() {
        archivos["min.js"] = "var a=1;".repeat(6_000) + "\nfin()\n"
        val r = llamar(herramientas(), "leer_archivo", """{"ruta":"min.js"}""")
        assertFalse(r.texto, r.texto.contains("límite de lectura"))
        assertTrue(r.texto.contains("línea recortada"))
        assertTrue(r.texto.contains("2| fin()"))
        assertTrue(r.texto.length < 5_000)
    }
}
