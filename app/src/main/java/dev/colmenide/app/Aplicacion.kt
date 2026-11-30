package dev.colmenide.app

import android.app.Application
import android.content.Context
import dev.colmenide.app.espacio.Borradores
import dev.colmenide.app.git.AlmacenCredenciales
import dev.colmenide.app.git.CifradorKeystore
import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuenteOkHttp
import dev.colmenide.app.puente.GestorPuente
import dev.colmenide.app.puente.PuenteCompartido
import dev.colmenide.app.puente.PuenteEmpaquetado
import dev.colmenide.app.termux.EsperaResultados
import dev.colmenide.app.termux.GuionesTermux
import dev.colmenide.app.termux.Termux
import dev.colmenide.app.termux.TermuxAndroid
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Objetos compartidos por toda la app (se crean una vez por proceso). */
class Aplicacion : Application() {
    val esperas = EsperaResultados()
    /** Un solo cliente HTTP para todas las conexiones con el puente. */
    private val http by lazy { OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build() }
    val registro = Registro()
    val termux: Termux by lazy { TermuxAndroid(this, esperas) }
    val preferencias: Preferencias by lazy { Preferencias(AlmacenAndroid(this)) }
    val gestor: GestorPuente by lazy {
        GestorPuente(
            termux = termux,
            empaquetado = PuenteEmpaquetado { ruta -> assets.open(ruta) },
            fabrica = { token -> ClientePuenteOkHttp(GuionesTermux.PUERTO, token, http) },
            preferencias = preferencias,
            registro = registro::agregar,
        )
    }

    /** Tamaño de letra y tema. */
    val ajustes: Ajustes by lazy { Ajustes(AlmacenAndroid(this)) }

    /** Cambios sin guardar, en la memoria privada de la app. */
    val borradores: Borradores by lazy { Borradores(File(filesDir, "borradores")) }

    /** Usuario y token de Git (HTTPS), cifrados con el Android Keystore. */
    val credenciales: AlmacenCredenciales by lazy { AlmacenCredenciales(AlmacenAndroid(this), CifradorKeystore()) }
    val clavesIA: dev.colmenide.app.agente.AlmacenClavesIA by lazy { dev.colmenide.app.agente.AlmacenClavesIA(AlmacenAndroid(this), CifradorKeystore("colmenide_ia")) }
    val ajustesIA: dev.colmenide.app.agente.AjustesIA by lazy { dev.colmenide.app.agente.AjustesIA(AlmacenAndroid(this)) }
    val sesionesIA: dev.colmenide.app.agente.SesionesChat by lazy { dev.colmenide.app.agente.SesionesChat(File(filesDir, "agente")) }

    /** Acceso al puente para proyectos, archivos, terminal y Git. */
    val canal: CanalPuente by lazy { PuenteCompartido(gestor) }

    companion object {
        fun de(contexto: Context): Aplicacion = contexto.applicationContext as Aplicacion
    }
}
