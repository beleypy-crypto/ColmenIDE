package dev.colmenide.app.comunidad

import java.net.URLEncoder

/** Lo que lleva un informe de fallo: el teléfono, las versiones y el final del registro. */
data class DatosInforme(
    val fabricante: String,
    val modelo: String,
    val android: String,
    val sdk: Int,
    val versionApp: String,
    val versionPuente: String?,
    val registro: String,
)

private const val URL_NUEVO_FALLO = "https://github.com/beleypy-crypto/ColmenIDE/issues/new"
private const val MAX_URL = 7_000

// Por si algo se coló en el registro: tokens de GitHub, claves de IA, cabeceras y «token=…».
private val SECRETOS = listOf(
    // Contraseñas dentro de direcciones: https://usuario:contraseña@servidor
    Regex("""(?i)([a-z][a-z0-9+.\-]*://)[^/\s:@]+:[^@\s]+@"""),
    Regex("""gh[pousr]_[A-Za-z0-9]{20,}"""),
    Regex("""github_pat_[A-Za-z0-9_]{20,}"""),
    Regex("""sk-[A-Za-z0-9_\-]{16,}"""),
    Regex("""nvapi-[A-Za-z0-9_\-]{16,}"""),
    Regex("""(gsk_|hf_|glpat-|xox[abp]-)[A-Za-z0-9_\-]{16,}"""),
    Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
    // Cabeceras «Authorization: Bearer|Basic|Token xxx» enteras, y «Bearer xxx» suelto.
    Regex("""(?i)authorization\s*[:=]\s*(?:(?:bearer|basic|token)\s+)?\S+"""),
    Regex("""(?i)\b(?:bearer|basic)\s+[A-Za-z0-9._~+/=\-]{8,}"""),
    Regex("""(?i)(token|api[-_]?key|x-api-key|secret|password|passwd|contraseña|clave)(\s*[:=]\s*|\s+)\S{4,}"""),
    // Correos electrónicos.
    Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}"""),
    // Cadenas hexadecimales largas (tokens y huellas).
    Regex("""\b[0-9a-fA-F]{32,}\b"""),
)

/** Quita del texto todo lo que parezca un token o una clave. */
fun sinSecretos(texto: String): String = SECRETOS.fold(texto) { t, r -> r.replace(t, "[oculto]") }

/** El cuerpo del informe, ya sin secretos, con el formato de la plantilla de fallos. */
fun textoInforme(d: DatosInforme): String = sinSecretos(
    buildString {
        appendLine("**Qué pasó**")
        appendLine("(Cuéntalo en pocas líneas.)")
        appendLine()
        appendLine("**Pasos para que ocurra**")
        appendLine("1. …")
        appendLine()
        appendLine("**Tu teléfono**")
        appendLine("- Modelo: ${d.fabricante} ${d.modelo}")
        appendLine("- Android ${d.android} (API ${d.sdk})")
        appendLine("- ColmenIDE ${d.versionApp}" + (d.versionPuente?.let { " · puente $it" } ?: ""))
        appendLine()
        appendLine("**Registro (lo último)**")
        appendLine("```")
        appendLine(d.registro.trimEnd())
        append("```")
    },
)

/**
 * La dirección para abrir el informe en GitHub con todo rellenado. Si es demasiado larga para el navegador,
 * se recorta el principio del registro (lo último es lo que más ayuda).
 */
fun urlInforme(texto: String): String {
    fun url(t: String) = "$URL_NUEVO_FALLO?template=fallo.md&labels=fallo&body=" + URLEncoder.encode(t, "UTF-8")
    var t = texto
    while (url(t).length > MAX_URL) {
        val inicio = t.indexOf("```\n") + 4
        val corte = t.indexOf('\n', inicio)
        if (inicio < 4 || corte < 0 || corte >= t.lastIndexOf("```")) break
        t = t.substring(0, inicio) + t.substring(corte + 1)
    }
    return url(t)
}
