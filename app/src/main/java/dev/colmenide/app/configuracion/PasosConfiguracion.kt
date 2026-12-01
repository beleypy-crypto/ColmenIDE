package dev.colmenide.app.configuracion

import dev.colmenide.app.termux.ResultadoTermux
import dev.colmenide.app.termux.pista

/** Pasos de la configuración guiada, en el orden en que se muestran. */
enum class Paso {
    INSTALAR_TERMUX, ABRIR_TERMUX, PERMITIR_APPS_EXTERNAS, PERMISO_COMANDOS,
    PROCESOS_SECUNDARIOS, BATERIA, PAQUETES_BASE, PUENTE, LENGUAJES, TEMA, LISTO;

    /** Número para la cabecera "Paso N de 10". */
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

/**
 * La 1.8.0 añadió el paso [Paso.TEMA] al final. Quien ya había terminado la configuración (tenía hecho el de
 * lenguajes) no la repite por eso: el tema lo cambia en Ajustes. Se aplica una sola vez.
 */
fun conPasoDeTema(hechos: Set<String>): Set<String> = if (Paso.LENGUAJES.name in hechos) hechos + Paso.TEMA.name else hechos

/** Termux no aceptó o no respondió a una orden: se vuelve al paso del comando allow-external-apps. */
fun trasFalloDeTermux(hechos: Set<Paso>): Set<Paso> = hechos - Paso.PERMITIR_APPS_EXTERNAS

/** Pasos que la app comprueba sola (no se pueden "deshacer" a mano). */
private val AUTOMATICOS = setOf(Paso.INSTALAR_TERMUX, Paso.PERMISO_COMANDOS, Paso.LISTO)

/** "Volver al paso anterior": quita el último paso confirmado a mano antes de [actual]. */
fun quitarAnterior(hechos: Set<Paso>, actual: Paso): Set<Paso> {
    val anterior = Paso.entries
        .filter { it.ordinal < actual.ordinal && it !in AUTOMATICOS }
        .lastOrNull { it in hechos } ?: return hechos
    return hechos - anterior
}

/** Explicación del resultado de instalar Python y Git. */
fun pistaPaquetes(resultado: ResultadoTermux): String = when (resultado) {
    ResultadoTermux.TiempoAgotado ->
        "La instalación tardó más de 20 minutos. Abre Termux para ver si sigue instalando; cuando termine, " +
            "pulsa «Instalar» otra vez."
    is ResultadoTermux.FalloTermux -> pista(resultado)
    is ResultadoTermux.Terminado ->
        if (resultado.codigo == 0) ""
        else "La instalación falló (código ${resultado.codigo}). Comprueba la conexión a internet y pulsa «Instalar» otra vez." +
            resultado.stderr.trim().lines().takeLast(5).joinToString("\n").let { if (it.isBlank()) "" else "\n$it" }
}
