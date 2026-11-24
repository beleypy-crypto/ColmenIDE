package dev.colmenide.app.termux

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlin.time.Duration

/** Envía comandos a Termux con el intent RUN_COMMAND y espera su resultado. */
class TermuxAndroid(private val contexto: Context, private val esperas: EsperaResultados) : Termux {

    override fun instalado(): Boolean =
        runCatching { contexto.packageManager.getPackageInfo(PAQUETE, 0) }.isSuccess

    override fun tienePermiso(): Boolean =
        contexto.checkSelfPermission(PERMISO) == PackageManager.PERMISSION_GRANTED

    override suspend fun ejecutar(peticion: PeticionTermux, espera: Duration): ResultadoTermux {
        val id = esperas.nuevaEjecucion()
        val respuesta = Intent(contexto, ReceptorResultados::class.java).putExtra(ReceptorResultados.EXTRA_ID, id)
        val banderas = PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_CANCEL_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        val alTerminar = PendingIntent.getBroadcast(contexto, id, respuesta, banderas)
        val intent = Intent().apply {
            setClassName(PAQUETE, SERVICIO)
            action = ACCION
            putExtra("$EXTRA.PATH", GuionesTermux.BASH)
            putExtra("$EXTRA.ARGUMENTS", peticion.argumentos.toTypedArray())
            putExtra("$EXTRA.BACKGROUND", peticion.segundoPlano)
            putExtra("$EXTRA.COMMAND_LABEL", peticion.etiqueta)
            putExtra("$EXTRA.PENDING_INTENT", alTerminar)
            peticion.entrada?.let { putExtra("$EXTRA.STDIN", it) }
        }
        try {
            contexto.startForegroundService(intent)
        } catch (e: Exception) {
            esperas.entregar(id, mapOf("err" to 1, "errmsg" to (e.message ?: "no se pudo contactar con Termux")))
        }
        return esperas.esperar(id, espera)
    }

    companion object {
        const val PAQUETE = "com.termux"
        const val PERMISO = "com.termux.permission.RUN_COMMAND"
        private const val SERVICIO = "com.termux.app.RunCommandService"
        private const val ACCION = "com.termux.RUN_COMMAND"
        private const val EXTRA = "com.termux.RUN_COMMAND"
    }
}
