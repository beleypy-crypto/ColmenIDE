package dev.colmenide.app

import android.app.Application
import android.content.Context
import dev.colmenide.app.termux.EsperaResultados
import dev.colmenide.app.termux.Termux
import dev.colmenide.app.termux.TermuxAndroid

/** Objetos compartidos por toda la app (se crean una vez por proceso). */
class Aplicacion : Application() {
    val esperas = EsperaResultados()
    val termux: Termux by lazy { TermuxAndroid(this, esperas) }

    companion object {
        fun de(contexto: Context): Aplicacion = contexto.applicationContext as Aplicacion
    }
}
