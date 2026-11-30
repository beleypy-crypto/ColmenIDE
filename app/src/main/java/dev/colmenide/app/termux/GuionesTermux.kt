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

    /** Segundos sin clientes ni procesos tras los que el puente se apaga solo (10 min: da margen para cambiar de app). */
    const val REPOSO_PUENTE = 600
    private const val NOMBRE = "colmenide"

    private fun bash(guion: String, vararg argumentos: String): List<String> =
        listOf("-c", guion.trimIndent(), NOMBRE) + argumentos

    /**
     * Instala Python, uv y Git sin preguntas (necesita internet; puede tardar varios minutos).
     * La entrada estándar se cierra para que ninguna pregunta de dpkg pueda dejarlo esperando para
     * siempre, y todas las llamadas a pkg conservan los archivos de configuración sin preguntar.
     */
    fun instalarPaquetesBase(): List<String> = bash(
        """
        exec </dev/null
        if command -v python3 >/dev/null 2>&1 && command -v git >/dev/null 2>&1 && command -v uv >/dev/null 2>&1; then
          echo "Python, uv y Git ya están instalados."
          exit 0
        fi
        export DEBIAN_FRONTEND=noninteractive
        set -- -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold
        dpkg --configure -a --force-confdef --force-confold || true
        pkg upgrade -y "${'$'}@" && pkg install -y "${'$'}@" python uv git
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

    /**
     * Arranca el puente en primer plano del guion (Termux lo mantiene como tarea en segundo plano).
     * Con [reposo] (segundos) el puente se apaga solo si nadie lo usa: puente «por demanda».
     */
    fun arrancarPuente(puerto: Int = PUERTO, reposo: Int = REPOSO_PUENTE): List<String> = bash(
        """
        d="${'$'}HOME/.puente"
        exec python3 "${'$'}d/puente.pyz" --token-archivo "${'$'}d/token" --puerto "${'$'}1" --reposo "${'$'}2" >> "${'$'}d/puente.log" 2>&1
        """,
        puerto.toString(),
        reposo.toString(),
    )

    /**
     * Detiene el puente y espera (hasta 5 s) a que termine. El pid guardado solo se usa si ese
     * proceso es de verdad el puente: tras un reinicio el número puede ser de otro programa.
     */
    fun detenerPuente(): List<String> = bash(
        """
        d="${'$'}HOME/.puente"
        pids=""
        if [ -f "${'$'}d/puente.pid" ]; then
          p=${'$'}(cat "${'$'}d/puente.pid")
          case "${'$'}p" in
            ''|*[!0-9]*) ;;
            *) if tr '\0' ' ' < "/proc/${'$'}p/cmdline" 2>/dev/null | grep -q "puente.pyz"; then pids="${'$'}p"; fi ;;
          esac
        fi
        for p in ${'$'}(pgrep -f "${'$'}d/puente.pyz" 2>/dev/null); do pids="${'$'}pids ${'$'}p"; done
        if [ -n "${'$'}pids" ]; then
          kill ${'$'}pids 2>/dev/null
          for i in ${'$'}(seq 1 50); do
            vivos=""
            for p in ${'$'}pids; do kill -0 "${'$'}p" 2>/dev/null && vivos="${'$'}vivos ${'$'}p"; done
            [ -z "${'$'}vivos" ] && break
            sleep 0.1
          done
          for p in ${'$'}pids; do kill -0 "${'$'}p" 2>/dev/null && kill -9 "${'$'}p" 2>/dev/null; done
        fi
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
