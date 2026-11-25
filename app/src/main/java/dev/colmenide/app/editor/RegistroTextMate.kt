package dev.colmenide.app.editor

import android.content.Context
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import org.eclipse.tm4e.core.registry.IThemeSource

/** Gramáticas y temas TextMate de los assets; se registran una vez por proceso. */
object RegistroTextMate {
    const val TEMA_OSCURO = "textmate/themes/dark-plus.json"
    const val TEMA_CLARO = "textmate/themes/light-plus.json"
    private const val OSCURO = "dark-plus"
    private const val CLARO = "light-plus"

    private var listo = false

    /** Tema que deben tener los editores (se aplica al registrar o al cambiarlo en Ajustes). */
    @Volatile private var oscuro = true

    @Synchronized
    fun asegurar(contexto: Context) {
        if (listo) return
        val assets = contexto.applicationContext.assets
        FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(assets))
        GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")
        val temas = ThemeRegistry.getInstance()
        listOf(Triple(TEMA_OSCURO, OSCURO, true), Triple(TEMA_CLARO, CLARO, false)).forEach { (ruta, nombre, oscuro) ->
            val fuente = IThemeSource.fromInputStream(assets.open(ruta), ruta, null)
            temas.loadTheme(ThemeModel(fuente, nombre).apply { isDark = oscuro })
        }
        temas.setTheme(if (oscuro) OSCURO else CLARO)
        listo = true
    }

    /** Cambia el tema de todos los editores (claro u oscuro). */
    @Synchronized
    fun usarTema(oscuro: Boolean) {
        this.oscuro = oscuro
        if (listo) ThemeRegistry.getInstance().setTheme(if (oscuro) OSCURO else CLARO)
    }

    fun esquema(): EditorColorScheme = TextMateColorScheme.create(ThemeRegistry.getInstance())

    /** Lenguaje de Sora para el alcance (con autocompletado de palabras), o uno vacío. */
    fun lenguaje(alcance: String?): Language {
        if (alcance == null) return EmptyLanguage()
        return runCatching { TextMateLanguage.create(alcance, true) }.getOrElse { EmptyLanguage() }
    }
}
