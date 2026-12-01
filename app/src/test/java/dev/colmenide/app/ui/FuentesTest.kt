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
        listOf("OFL-JetBrainsMono.txt", "OFL-CascadiaCode.txt", "OFL-SourceCodePro.md").forEach {
            assertTrue(it, File(assets, "textmate/fonts/$it").isFile)
        }
    }

    @Test fun test_ligaduras_solo_en_las_letras_que_las_tienen() {
        assertEquals(
            setOf(FuenteCodigo.FIRA_CODE, FuenteCodigo.JETBRAINS_MONO, FuenteCodigo.CASCADIA_CODE),
            FuenteCodigo.entries.filter { Fuentes.conLigaduras(it) }.toSet(),
        )
    }
}
