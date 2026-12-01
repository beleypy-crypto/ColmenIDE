package dev.colmenide.app

import android.content.Context

/** Almacén clave-valor (SharedPreferences en la app, un mapa en las pruebas). */
interface Almacen {
    fun leer(clave: String): String?
    fun escribir(clave: String, valor: String?)
}

class AlmacenAndroid(contexto: Context) : Almacen {
    private val prefs = contexto.getSharedPreferences("colmenide", Context.MODE_PRIVATE)
    override fun leer(clave: String): String? = prefs.getString(clave, null)
    override fun escribir(clave: String, valor: String?) {
        prefs.edit().apply { if (valor == null) remove(clave) else putString(clave, valor) }.apply()
    }
}

/** Datos que la app guarda entre sesiones (privados de la app). */
class Preferencias(private val almacen: Almacen) {
    /** Token del puente: 32 bytes aleatorios en hexadecimal. */
    var token: String?
        get() = almacen.leer("token")
        set(valor) = almacen.escribir("token", valor)

    /** Pasos de la configuración guiada ya completados (nombres del enum Paso). */
    var pasosHechos: Set<String>
        get() = almacen.leer("pasos")?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        set(valor) = almacen.escribir("pasos", valor.sorted().joinToString(","))

    /** Si ya se aplicó [dev.colmenide.app.configuracion.conPasoDeTema] (una sola vez, al actualizar a la 1.8.0). */
    var migracionTema: Boolean
        get() = almacen.leer("migracion_tema") == "true"
        set(valor) = almacen.escribir("migracion_tema", if (valor) "true" else null)

    /**
     * Experimental: arrancar el puente como sesión de Termux (no como tarea en segundo plano). En algunos
     * teléfonos Android trata mejor a una sesión; se activa a mano desde la pantalla del puente.
     */
    var puenteEnSesion: Boolean
        get() = almacen.leer("puente_en_sesion") == "true"
        set(valor) = almacen.escribir("puente_en_sesion", if (valor) "true" else null)
}
