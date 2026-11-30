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

    private var listo = false
    private var assets: android.content.res.AssetManager? = null
    private val cargados = mutableSetOf<String>()

    /** Tema que deben tener los editores (se aplica al registrar o al cambiarlo en Ajustes). */
    @Volatile private var actual = "dark-plus"
    @Volatile private var actualOscuro = true

    /** Id del tema de color del código que están usando los editores (`textmate/themes/<id>.json`). */
    val temaActual: String get() = actual

    @Synchronized
    fun asegurar(contexto: Context) {
        if (listo) return
        assets = contexto.applicationContext.assets
        FileProviderRegistry.getInstance().addFileProvider(AssetsFileResolver(assets!!))
        GrammarRegistry.getInstance().loadGrammars("textmate/languages.json")
        listo = true
        aplicar()
    }

    /** Carga (la primera vez) y activa el tema [id] de `textmate/themes/`. */
    private fun aplicar() {
        val a = assets ?: return
        val temas = ThemeRegistry.getInstance()
        if (actual !in cargados) {
            val ruta = "textmate/themes/$actual.json"
            val fuente = IThemeSource.fromInputStream(a.open(ruta), ruta, null)
            temas.loadTheme(ThemeModel(fuente, actual).apply { isDark = actualOscuro })
            cargados += actual
        }
        temas.setTheme(actual)
    }

    /** Cambia el tema de color del código de todos los editores. */
    @Synchronized
    fun usarTema(id: String, oscuro: Boolean) {
        actual = id
        actualOscuro = oscuro
        if (listo) aplicar()
    }

    fun esquema(): EditorColorScheme = TextMateColorScheme.create(ThemeRegistry.getInstance())

    /** Lenguaje de Sora para el alcance (con autocompletado de palabras), o uno vacío. */
    fun lenguaje(alcance: String?): Language {
        if (alcance == null) return EmptyLanguage()
        return runCatching { TextMateLanguage.create(alcance, true) }.getOrElse { EmptyLanguage() }
    }
}
