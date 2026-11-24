package dev.colmenide.app.configuracion

/** Pasos de la configuración guiada, en el orden en que se muestran. */
enum class Paso {
    INSTALAR_TERMUX, ABRIR_TERMUX, PERMITIR_APPS_EXTERNAS, PERMISO_COMANDOS,
    PROCESOS_SECUNDARIOS, BATERIA, PAQUETES_BASE, PUENTE, LISTO;

    /** Número para la cabecera "Paso N de 8". */
    val numero: Int get() = ordinal + 1

    companion object {
        val TOTAL = entries.size - 1
    }
}

data class EstadoPasos(val hechos: Set<Paso>)

/**
 * Primer paso pendiente. Que Termux esté instalado y que haya permiso se comprueba siempre de
 * nuevo (el usuario puede desinstalar Termux o quitar el permiso); el resto queda hecho cuando el
 * usuario lo confirma o la app lo comprueba.
 */
fun siguiente(estado: EstadoPasos, termuxInstalado: Boolean, tienePermiso: Boolean): Paso {
    for (paso in Paso.entries) {
        val hecho = when (paso) {
            Paso.LISTO -> return Paso.LISTO
            Paso.INSTALAR_TERMUX -> termuxInstalado
            Paso.PERMISO_COMANDOS -> tienePermiso
            else -> paso in estado.hechos
        }
        if (!hecho) return paso
    }
    return Paso.LISTO
}
