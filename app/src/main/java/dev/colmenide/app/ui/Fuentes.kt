package dev.colmenide.app.ui

import android.content.Context
import android.graphics.Typeface
import dev.colmenide.app.FuenteCodigo

/** Las letras de código: la del sistema o una de las que lleva la app (SIL OFL 1.1, en `assets/textmate/fonts`). */
object Fuentes {
    private val cargadas = mutableMapOf<FuenteCodigo, Typeface>()

    /** El archivo de la letra dentro de los assets, o `null` para la del sistema. */
    fun archivo(f: FuenteCodigo): String? = when (f) {
        FuenteCodigo.SISTEMA -> null
        FuenteCodigo.FIRA_CODE -> "textmate/fonts/FiraCode-Regular.ttf"
        FuenteCodigo.JETBRAINS_MONO -> "textmate/fonts/JetBrainsMono-Regular.ttf"
        FuenteCodigo.CASCADIA_CODE -> "textmate/fonts/CascadiaCode-Regular.ttf"
        FuenteCodigo.SOURCE_CODE_PRO -> "textmate/fonts/SourceCodePro-Regular.ttf"
    }

    @Synchronized
    fun tipografia(contexto: Context, f: FuenteCodigo): Typeface {
        val ruta = archivo(f) ?: return Typeface.MONOSPACE
        cargadas[f]?.let { return it }
        return runCatching {
            Typeface.create(Typeface.createFromAsset(contexto.applicationContext.assets, ruta), Typeface.NORMAL)
        }.getOrNull()?.also { cargadas[f] = it } ?: Typeface.MONOSPACE
    }

    /** Fira Code, JetBrains Mono y Cascadia Code llevan ligaduras (`->`, `!=`, `>=`); las demás no. */
    fun conLigaduras(f: FuenteCodigo): Boolean =
        f == FuenteCodigo.FIRA_CODE || f == FuenteCodigo.JETBRAINS_MONO || f == FuenteCodigo.CASCADIA_CODE
}
