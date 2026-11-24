package dev.miapp.pruebaeditores.sora

import dev.miapp.pruebaeditores.Lenguaje
import dev.miapp.pruebaeditores.MuestrasCodigo
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.provider.FileResolver
import org.eclipse.tm4e.core.grammar.IStateStack
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.time.Duration

/** Comprueba en la JVM que las gramáticas empaquetadas cargan y colorean cada lenguaje. */
class GramaticasSoraTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun registrar() {
            val assets = File("src/main/assets")
            FileProviderRegistry.getInstance().addFileProvider(
                FileResolver { ruta -> File(assets, ruta).takeIf { it.isFile }?.inputStream() },
            )
            GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")
        }
    }

    @Test
    fun cadaLenguajeTieneGramaticaYConfiguracion() {
        Lenguaje.entries.forEach { l ->
            assertNotNull(l.name, GrammarRegistry.getInstance().findGrammar(l.scopeName()))
            assertNotNull(l.name, GrammarRegistry.getInstance().findLanguageConfiguration(l.scopeName()))
        }
    }

    @Test
    fun cadaMuestraSeTokenizaConAmbitosDelLenguaje() {
        Lenguaje.entries.forEach { l ->
            val gramatica = GrammarRegistry.getInstance().findGrammar(l.scopeName())!!
            var estado: IStateStack? = null
            val ambitos = mutableSetOf<String>()
            MuestrasCodigo.muestra(l).lines().forEach { linea ->
                val r = gramatica.tokenizeLine(linea, estado, Duration.ofSeconds(5))
                r.tokens.forEach { ambitos += it.scopes }
                estado = r.ruleStack
            }
            assertTrue("${l.name}: $ambitos", ambitos.any { it.startsWith("keyword") || it.startsWith("storage") })
        }
    }
}
