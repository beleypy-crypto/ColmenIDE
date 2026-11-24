package dev.colmenide.app.termux

import java.util.Base64

/**
 * Guiones de bash que la app ejecuta en Termux con RUN_COMMAND.
 *
 * Cada función devuelve los argumentos para `$PREFIX/bin/bash`: `-c <guion> colmenide <args...>`.
 * Los valores variables (versión, puerto, líneas) viajan como argumentos posicionales y los datos
 * (token, puente) por la entrada estándar; nunca se insertan en el texto del guion.
 */
object GuionesTermux {
    const val BASH = "\$PREFIX/bin/bash"
    const val PUERTO = 48765
    private const val NOMBRE = "colmenide"

    private fun bash(guion: String, vararg argumentos: String): List<String> =
        listOf("-c", guion.trimIndent(), NOMBRE) + argumentos

    /** Instala Python y Git sin preguntas (necesita internet; puede tardar varios minutos). */
    fun instalarPaquetesBase(): List<String> = bash(
        """
        export DEBIAN_FRONTEND=noninteractive
        pkg update -y && pkg install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold python git
        """,
    )

    /** Instala el puente: lee el token (primera línea) y el pyz en base64 (segunda) de la entrada. */
    fun instalarPuente(version: String): List<String> = bash(
        """
        set -eu
        umask 077
        d="${'$'}HOME/.puente"
        mkdir -p "${'$'}d"
        IFS= read -r token
        printf '%s\n' "${'$'}token" > "${'$'}d/token.tmp"
        mv -f "${'$'}d/token.tmp" "${'$'}d/token"
        base64 -d > "${'$'}d/puente.pyz.tmp"
        mv -f "${'$'}d/puente.pyz.tmp" "${'$'}d/puente.pyz"
        printf '%s\n' "${'$'}1" > "${'$'}d/version.tmp"
        mv -f "${'$'}d/version.tmp" "${'$'}d/version"
        echo listo
        """,
        version,
    )

    fun entradaInstalar(token: String, pyz: ByteArray): String =
        token + "\n" + Base64.getEncoder().encodeToString(pyz) + "\n"

    /** Arranca el puente en primer plano del guion (Termux lo mantiene como tarea en segundo plano). */
    fun arrancarPuente(puerto: Int = PUERTO): List<String> = bash(
        """
        d="${'$'}HOME/.puente"
        exec python3 "${'$'}d/puente.pyz" --token-archivo "${'$'}d/token" --puerto "${'$'}1" >> "${'$'}d/puente.log" 2>&1
        """,
        puerto.toString(),
    )

    /** Detiene el puente: primero por su archivo pid, y si no, por el nombre del pyz. */
    fun detenerPuente(): List<String> = bash(
        """
        d="${'$'}HOME/.puente"
        if [ -f "${'$'}d/puente.pid" ]; then kill "${'$'}(cat "${'$'}d/puente.pid")" 2>/dev/null; fi
        pkill -f "${'$'}d/puente.pyz" 2>/dev/null
        true
        """,
    )

    /** Últimas líneas del registro del puente (para enviarlas al desarrollador). */
    fun leerRegistroPuente(lineas: Int = 200): List<String> = bash(
        """
        tail -n "${'$'}1" "${'$'}HOME/.puente/puente.log" 2>/dev/null
        true
        """,
        lineas.toString(),
    )
}
