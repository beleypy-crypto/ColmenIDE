package dev.colmenide.app.ui

import dev.colmenide.app.FuenteCodigo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FuentesTest {
    private val assets = File("build/generated/assets/copiarGramaticas")

    @Test fun test_cada_letra_incluida_esta_en_los_assets_con_su_licencia() {
        FuenteCodigo.entries.filter { it != FuenteCodigo.SISTEMA }.forEach { f ->
            val ruta = Fuentes.archivo(f)!!
            assertTrue("$f: $ruta", File(assets, ruta).isFile)
        }
        assertNull(Fuentes.archivo(FuenteCodigo.SISTEMA))
        listOf("OFL-JetBrainsMono.txt", "OFL-CascadiaCode.txt", "OFL-SourceCodePro.md", "OFL-FiraCode.txt").forEach {
            assertTrue(it, File(assets, "textmate/fonts/$it").isFile)
        }
    }

    @Test fun test_ligaduras_solo_en_las_letras_que_las_tienen() {
        assertEquals(
            setOf(FuenteCodigo.FIRA_CODE, FuenteCodigo.JETBRAINS_MONO, FuenteCodigo.CASCADIA_CODE),
            FuenteCodigo.entries.filter { Fuentes.conLigaduras(it) }.toSet(),
        )
    }

    @Test fun test_la_terminal_usa_las_versiones_sin_ligaduras() {
        // En la salida de un programa, «==» o «->» no deben fundirse en un solo signo.
        assertEquals("textmate/fonts/JetBrainsMonoNL-Regular.ttf", Fuentes.archivo(FuenteCodigo.JETBRAINS_MONO, ligaduras = false))
        assertEquals("textmate/fonts/CascadiaMono-Regular.ttf", Fuentes.archivo(FuenteCodigo.CASCADIA_CODE, ligaduras = false))
        FuenteCodigo.entries.mapNotNull { Fuentes.archivo(it, ligaduras = false) }.forEach { assertTrue(it, File(assets, it).isFile) }
        assertTrue(File(assets, "textmate/fonts/OFL-FiraCode.txt").isFile)
    }
}
