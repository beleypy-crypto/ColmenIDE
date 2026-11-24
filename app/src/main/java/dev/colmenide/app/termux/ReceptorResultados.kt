package dev.colmenide.app.termux

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.colmenide.app.Aplicacion

/** Recibe el resultado que Termux envía por el PendingIntent de cada RUN_COMMAND. */
class ReceptorResultados : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_ID, -1)
        if (id < 0) return
        val bundle: Bundle = intent.getBundleExtra("result") ?: Bundle()
        @Suppress("DEPRECATION")
        val valores = bundle.keySet().associateWith { bundle.get(it) }
        Aplicacion.de(context).esperas.entregar(id, valores)
    }

    companion object {
        const val EXTRA_ID = "dev.colmenide.app.ID_EJECUCION"
    }
}
