package dev.colmenide.app

import android.app.Application
import android.content.Context
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.GestorPuente
import dev.colmenide.app.puente.PuenteEmpaquetado
import dev.colmenide.app.termux.EsperaResultados
import dev.colmenide.app.termux.GuionesTermux
import dev.colmenide.app.termux.Termux
import dev.colmenide.app.termux.TermuxAndroid

/** Objetos compartidos por toda la app (se crean una vez por proceso). */
class Aplicacion : Application() {
    val esperas = EsperaResultados()
    val registro = Registro()
    val termux: Termux by lazy { TermuxAndroid(this, esperas) }
    val preferencias: Preferencias by lazy { Preferencias(AlmacenAndroid(this)) }
    val gestor: GestorPuente by lazy {
        GestorPuente(
            termux = termux,
            empaquetado = PuenteEmpaquetado { ruta -> assets.open(ruta) },
            fabrica = { token -> ClientePuenteOkHttp(GuionesTermux.PUERTO, token) },
            preferencias = preferencias,
            registro = registro::agregar,
        )
    }

    companion object {
        fun de(contexto: Context): Aplicacion = contexto.applicationContext as Aplicacion
    }
}
