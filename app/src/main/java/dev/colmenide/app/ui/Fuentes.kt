package dev.colmenide.app.ui

import android.content.Context
import android.graphics.Typeface
import dev.colmenide.app.FuenteCodigo

/** Las letras de código: la del sistema o Fira Code (de `assets/fonts`, con sus ligaduras). */
object Fuentes {
    private var fira: Typeface? = null

    @Synchronized
    fun tipografia(contexto: Context, f: FuenteCodigo): Typeface = when (f) {
        FuenteCodigo.SISTEMA -> Typeface.MONOSPACE
        FuenteCodigo.FIRA_CODE -> fira ?: runCatching {
            val a = contexto.applicationContext.assets
            Typeface.create(Typeface.createFromAsset(a, "textmate/fonts/FiraCode-Regular.ttf"), Typeface.NORMAL)
        }.getOrNull()?.also { fira = it } ?: Typeface.MONOSPACE
    }

    /** Fira Code lleva ligaduras (`->`, `!=`, `>=`); la del sistema no. */
    fun conLigaduras(f: FuenteCodigo): Boolean = f == FuenteCodigo.FIRA_CODE
}
