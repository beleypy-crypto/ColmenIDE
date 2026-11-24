package dev.colmenide.app.git

enum class TipoLinea { CABECERA, AGREGADA, QUITADA, CONTEXTO }

data class LineaDiff(val tipo: TipoLinea, val texto: String)

private val CABECERAS = listOf(
    "diff --git", "index ", "--- ", "+++ ", "@@", "new file mode", "deleted file mode",
    "old mode", "new mode", "similarity index", "rename from", "rename to", "Binary files", "\\ No newline",
)

/** Parte un diff de git en líneas con su tipo, para pintarlas (verde añadido, rojo quitado). */
fun lineasDiff(texto: String): List<LineaDiff> {
    if (texto.isEmpty()) return emptyList()
    return texto.removeSuffix("\n").split('\n').map { linea ->
        val tipo = when {
            CABECERAS.any { linea.startsWith(it) } -> TipoLinea.CABECERA
            linea.startsWith("+") -> TipoLinea.AGREGADA
            linea.startsWith("-") -> TipoLinea.QUITADA
            else -> TipoLinea.CONTEXTO
        }
        LineaDiff(tipo, linea)
    }
}

/** Motivo por el que [nombre] no vale como rama de git, o `null`. */
fun validarRama(nombre: String): String? = when {
    nombre.isEmpty() -> "Escribe un nombre para la rama."
    nombre.any { it.isWhitespace() } -> "El nombre de una rama no puede llevar espacios (usa «-»)."
    nombre.any { it.isISOControl() } -> "El nombre tiene caracteres no válidos."
    nombre == "@" || nombre.contains("@{") -> "Ese nombre no está permitido."
    nombre.contains("..") || nombre.contains("//") -> "El nombre no puede llevar «..» ni «//»."
    nombre.any { it in "~^:?*[\\" } -> "El nombre no puede llevar ~ ^ : ? * [ ni \\."
    nombre.startsWith("-") || nombre.startsWith("/") -> "El nombre no puede empezar por «-» ni por «/»."
    nombre.endsWith("/") || nombre.endsWith(".") || nombre.endsWith(".lock") -> "El nombre no puede terminar en «/», «.» ni «.lock»."
    else -> null
}

/** Motivo por el que no se puede clonar [url] en esta versión, o `null`. */
fun validarUrlGit(url: String): String? {
    val u = url.trim()
    return when {
        u.isEmpty() -> "Escribe la dirección del repositorio."
        u.startsWith("git@") || u.startsWith("ssh://") ->
            "Esta versión solo clona por HTTPS (con token). Usa la dirección https:// del repositorio."
        (u.startsWith("https://") || u.startsWith("http://")) && u.substringAfter("://").substringBefore('/').isNotEmpty() -> null
        else -> "La dirección debe empezar por https:// (por ejemplo, https://github.com/usuario/proyecto.git)."
    }
}

/** Nombre de carpeta para un clon: `https://github.com/a/mi-repo.git` → `mi-repo`. */
fun nombreDesdeUrl(url: String): String =
    url.trim().trimEnd('/').substringAfterLast('/').substringAfterLast(':').removeSuffix(".git").ifEmpty { "proyecto" }
