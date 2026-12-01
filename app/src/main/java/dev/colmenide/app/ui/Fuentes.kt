package dev.colmenide.app.ui

import android.content.Context
import android.graphics.Typeface
import dev.colmenide.app.FuenteCodigo

/** Las letras de código: la del sistema o una de las que lleva la app (SIL OFL 1.1, en `assets/textmate/fonts`). */
object Fuentes {
    private val cargadas = mutableMapOf<String, Typeface>()

    /**
     * El archivo de la letra dentro de los assets, o `null` para la del sistema. Sin [ligaduras] (la terminal)
     * se usa la versión de la misma letra que no las tiene, para que «==» o «->» no se fundan en la salida.
     */
    fun archivo(f: FuenteCodigo, ligaduras: Boolean = true): String? = when (f) {
        FuenteCodigo.SISTEMA -> null
        FuenteCodigo.FIRA_CODE -> "textmate/fonts/FiraCode-Regular.ttf"
        FuenteCodigo.JETBRAINS_MONO -> if (ligaduras) "textmate/fonts/JetBrainsMono-Regular.ttf" else "textmate/fonts/JetBrainsMonoNL-Regular.ttf"
        FuenteCodigo.CASCADIA_CODE -> if (ligaduras) "textmate/fonts/CascadiaCode-Regular.ttf" else "textmate/fonts/CascadiaMono-Regular.ttf"
        FuenteCodigo.SOURCE_CODE_PRO -> "textmate/fonts/SourceCodePro-Regular.ttf"
    }

    @Synchronized
    fun tipografia(contexto: Context, f: FuenteCodigo, ligaduras: Boolean = true): Typeface {
        val ruta = archivo(f, ligaduras) ?: return Typeface.MONOSPACE
        cargadas[ruta]?.let { return it }
        return runCatching {
            Typeface.create(Typeface.createFromAsset(contexto.applicationContext.assets, ruta), Typeface.NORMAL)
        }.getOrNull()?.also { cargadas[ruta] = it } ?: Typeface.MONOSPACE
    }

    /** Fira Code, JetBrains Mono y Cascadia Code llevan ligaduras (`->`, `!=`, `>=`); las demás no. */
    fun conLigaduras(f: FuenteCodigo): Boolean =
        f == FuenteCodigo.FIRA_CODE || f == FuenteCodigo.JETBRAINS_MONO || f == FuenteCodigo.CASCADIA_CODE
}
