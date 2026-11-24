package dev.miapp.pruebaeditores.sora

import android.content.Context
import android.graphics.Typeface
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import dev.miapp.pruebaeditores.BarraTeclas
import dev.miapp.pruebaeditores.Lenguaje
import dev.miapp.pruebaeditores.MuestrasCodigo
import dev.miapp.pruebaeditores.Tecla
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.SelectionMovement
import org.eclipse.tm4e.core.registry.IThemeSource

private const val TEMA = "textmate/themes/dark-plus.json"

internal fun Lenguaje.scopeName(): String = when (this) {
    Lenguaje.PYTHON -> "source.python"
    Lenguaje.JAVASCRIPT -> "source.js"
    Lenguaje.JAVA -> "source.java"
    Lenguaje.CPP -> "source.cpp"
    Lenguaje.RUST -> "source.rust"
}

/** Registra gramáticas y tema una sola vez por proceso. */
private object RegistroTextMate {
    private var listo = false

    @Synchronized
    fun asegurar(context: Context) {
        if (listo) return
        val assets = context.applicationContext.assets
        FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(assets))
        GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")
        val fuente = IThemeSource.fromInputStream(assets.open(TEMA), TEMA, null)
        val tema = ThemeModel(fuente, "dark-plus").apply { isDark = true }
        ThemeRegistry.getInstance().apply {
            loadTheme(tema)
            setTheme("dark-plus")
        }
        listo = true
    }
}

@Composable
fun PantallaSora(lenguaje: Lenguaje, grande: Boolean) {
    val context = LocalContext.current
    val texto = remember(lenguaje, grande) {
        if (grande) MuestrasCodigo.generarArchivoGrande(lenguaje, 5000) else MuestrasCodigo.muestra(lenguaje)
    }
    val editor = remember {
        RegistroTextMate.asegurar(context)
        EditorCodigo(context).apply {
            typefaceText = Typeface.MONOSPACE
            setTextSize(15f)
            tabWidth = 4
            colorScheme = TextMateColorScheme.create(ThemeRegistry.getInstance())
            setEditorLanguage(TextMateLanguage.create(lenguaje.scopeName(), true))
            setText(texto)
        }
    }
    DisposableEffect(editor) {
        onDispose { editor.release() }
    }
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        AndroidView(
            factory = { editor },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        BarraTeclas(alPulsar = { tecla ->
            when (tecla) {
                // Escribe como el teclado: cierre y salto de paréntesis incluidos.
                is Tecla.Texto -> editor.commitText(tecla.texto)
                Tecla.Tab -> editor.indentOrCommitTab()
                Tecla.Izquierda -> editor.moveSelection(SelectionMovement.LEFT)
                Tecla.Derecha -> editor.moveSelection(SelectionMovement.RIGHT)
                Tecla.Arriba -> editor.moveSelection(SelectionMovement.UP)
                Tecla.Abajo -> editor.moveSelection(SelectionMovement.DOWN)
                Tecla.Deshacer -> editor.undo()
            }
        })
    }
}
