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

    /** Versión instalada (la del APK). */
    val versionApp: String by lazy { runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "0" }

    /** Avisa de versiones nuevas publicadas en GitHub (consulta pública, sin datos del usuario). */
    val versiones: dev.colmenide.app.comunidad.ComprobadorVersiones by lazy {
        dev.colmenide.app.comunidad.ComprobadorVersiones(AlmacenAndroid(this), versionApp) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val cliente = okhttp3.OkHttpClient.Builder()
                    .callTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                val peticion = okhttp3.Request.Builder()
                    .url(dev.colmenide.app.comunidad.URL_ULTIMA_VERSION)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "ColmenIDE")
                    .build()
                // Sin red: null. GitHub contestó con error (p. ej. su límite de consultas): "" para esperar un rato.
                try {
                    cliente.newCall(peticion).execute().use { r -> if (r.isSuccessful) r.body?.string() ?: "" else "" }
                } catch (e: java.io.IOException) {
                    null
                }
            }
        }
    }

    /** Datos para «Reportar un fallo»: el teléfono, las versiones y lo último del registro. */
    fun datosInforme(versionPuente: String?): dev.colmenide.app.comunidad.DatosInforme = dev.colmenide.app.comunidad.DatosInforme(
        fabricante = android.os.Build.MANUFACTURER.orEmpty(),
        modelo = android.os.Build.MODEL.orEmpty(),
        android = android.os.Build.VERSION.RELEASE.orEmpty(),
        sdk = android.os.Build.VERSION.SDK_INT,
        versionApp = versionApp,
        versionPuente = versionPuente,
        registro = registro.lineas.value.takeLast(80).joinToString("\n"),
    )
    val sesionesIA: dev.colmenide.app.agente.SesionesChat by lazy { dev.colmenide.app.agente.SesionesChat(File(filesDir, "agente")) }

    /** Acceso al puente para proyectos, archivos, terminal y Git. */
    val canal: CanalPuente by lazy { PuenteCompartido(gestor) }

    companion object {
        fun de(contexto: Context): Aplicacion = contexto.applicationContext as Aplicacion
    }
}
