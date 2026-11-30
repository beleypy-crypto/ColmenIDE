package dev.colmenide.app.termux

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder

/**
 * Mantiene a ColmenIDE «enlazada» a un servicio de Termux mientras la app está a la vista.
 *
 * Android duerme (congela) las apps que no están en uso. Se vio en el teléfono: Termux, con el puente
 * dentro, se quedaba parado ~45 s a los pocos segundos de arrancar. Una app enlazada a un servicio de otra
 * proceso cuenta como «en uso» por la app que está delante, y así Termux no se considera aparcada.
 * El enlace no manda nada a Termux (no hace falta que el servicio conteste): solo lo mantiene despierto.
 */
class EnlaceTermux(
    private val contexto: Context,
    private val permitido: () -> Boolean = { true },
    /** Para dejar en el registro de la app si el enlace funcionó (ayuda a entender por qué Termux se duerme). */
    private val alRegistrar: (String) -> Unit = {},
) {
    private val conexion = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) = Unit
        override fun onServiceDisconnected(name: ComponentName?) = Unit
        override fun onNullBinding(name: ComponentName?) = Unit // el servicio no ofrece interfaz: el enlace sigue valiendo
    }

    @Volatile var enlazado = false
        private set

    @Synchronized
    fun enlazar() {
        if (enlazado) return
        if (!permitido()) {
            alRegistrar("Enlace con Termux: no (Termux no está instalado)")
            return
        }
        val intent = Intent().setClassName(TermuxAndroid.PAQUETE, SERVICIO)
        enlazado = try {
            contexto.bindService(intent, conexion, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
        } catch (e: SecurityException) {
            false // sin el permiso de Termux
        } catch (e: RuntimeException) {
            false
        }
        alRegistrar(if (enlazado) "Enlace con Termux: sí" else "Enlace con Termux: no (Android lo rechazó)")
        if (!enlazado) runCatching { contexto.unbindService(conexion) } // Android pide soltar aunque el enlace falle
    }

    @Synchronized
    fun desenlazar() {
        if (!enlazado) return
        enlazado = false
        runCatching { contexto.unbindService(conexion) }
    }

    private companion object {
        const val SERVICIO = "com.termux.app.RunCommandService"
    }
}
