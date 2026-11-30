package dev.colmenide.app.agente

/** Por qué un archivo no se envía a la IA. */
enum class MotivoExclusion(val texto: String) {
    SECRETO("puede tener claves o secretos"),
    BINARIO("no es texto (imagen, programa, comprimido…)"),
    CARPETA("está en una carpeta que no es código tuyo (build, node_modules…)"),
    GITIGNORE("está en el .gitignore del proyecto"),
    DEMASIADOS("había demasiados archivos"),
    TOPE("no cabía en el límite de tokens"),
    ILEGIBLE("no se pudo leer"),
    VACIO("está vacío"),
}

/**
 * Qué archivos nunca se mandan a la IA: secretos, binarios y generados, carpetas que no son del usuario
 * y lo que ignora Git. Lo más importante es que una clave no salga del teléfono por un descuido.
 */
object Exclusiones {
    private val carpetas = setOf(
        ".git", "node_modules", ".venv", "venv", "__pycache__", "build", "target", ".gradle", "dist",
        ".idea", ".next", ".pytest_cache", ".mypy_cache", ".ruff_cache", ".tox", ".cache",
    )

    private val extensionesBinarias = setOf(
        "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "heic", "tiff", "psd",
        "pdf", "zip", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar", "apk", "aab", "ipa", "jar", "war", "aar",
        "so", "dll", "dylib", "exe", "o", "a", "bin", "dat", "class", "pyc", "pyo", "whl", "egg",
        "ttf", "otf", "woff", "woff2", "eot", "mp3", "mp4", "mov", "avi", "mkv", "wav", "ogg", "flac",
        "sqlite", "sqlite3", "db", "lock", "map", "pack", "idx",
    )

    private val nombresGenerados = setOf("package-lock.json", "pnpm-lock.yaml", "yarn.lock", "poetry.lock", "uv.lock", "cargo.lock", "gradle.lockfile")

    private val extensionesSecretas = setOf("pem", "key", "p12", "pfx", "jks", "keystore", "secret", "gpg", "asc", "ppk", "env", "tfvars", "tfstate", "kdbx", "mobileprovision")

    private val nombresSecretos = setOf(".npmrc", ".pypirc", ".netrc", ".git-credentials", ".htpasswd", ".envrc", "google-services.json", "googleservice-info.plist", "local.properties", "keystore.properties", "signing.properties")

    /** `.env` y variantes (`.env.local`, `.env.production`), pero no las plantillas públicas. */
    private fun esEnv(nombre: String): Boolean {
        if (nombre == ".env") return true
        if (!nombre.startsWith(".env.")) return false
        return nombre.substringAfter(".env.") !in setOf("example", "sample", "template", "dist", "defaults")
    }

    fun esSecreto(ruta: String): Boolean {
        val nombre = ruta.substringAfterLast('/').lowercase()
        if (esEnv(nombre) || nombre in nombresSecretos) return true
        if (nombre.startsWith("id_rsa") || nombre.startsWith("id_ed25519") || nombre.startsWith("id_ecdsa") || nombre.startsWith("id_dsa")) return true
        if (nombre.startsWith("credentials") || nombre.startsWith("secret") || nombre.startsWith("client_secret") || nombre.startsWith("service-account")) return true
        if ('.' in nombre && nombre.substringAfterLast('.') in extensionesSecretas) return true
        // Archivos dentro de una carpeta «secrets/» o «.ssh/», «.aws/»
        return ruta.lowercase().split('/').dropLast(1).any { it == "secrets" || it == ".ssh" || it == ".aws" || it == ".gnupg" }
    }

    fun esBinario(ruta: String): Boolean {
        val nombre = ruta.substringAfterLast('/').lowercase()
        if (nombre in nombresGenerados) return true
        if ('.' !in nombre || nombre.startsWith('.') && nombre.count { it == '.' } == 1) return false
        return nombre.substringAfterLast('.') in extensionesBinarias
    }

    fun enCarpetaIgnorada(ruta: String): Boolean = ruta.split('/').dropLast(1).any { it in carpetas }

    /** El motivo para no enviar [ruta] (ruta relativa al proyecto), o `null` si se puede enviar. */
    fun motivo(ruta: String, git: ReglasGitignore?): MotivoExclusion? = when {
        esSecreto(ruta) -> MotivoExclusion.SECRETO
        enCarpetaIgnorada(ruta) -> MotivoExclusion.CARPETA
        esBinario(ruta) -> MotivoExclusion.BINARIO
        git?.ignora(ruta) == true -> MotivoExclusion.GITIGNORE
        else -> null
    }
}

/**
 * Las reglas de un `.gitignore` (el de la raíz del proyecto). Cubre lo habitual: comentarios, `!` para
 * excepciones, `/` al principio (raíz) y al final (solo carpetas), `*`, `?`, `[abc]` y `**`.
 */
class ReglasGitignore private constructor(private val reglas: List<Regla>) {
    private class Regla(val regex: Regex, val negada: Boolean, val soloCarpeta: Boolean)

    /** Si [ruta] (relativa a la raíz) queda ignorada: la última regla que casa manda; una carpeta ignorada ignora todo lo de dentro. */
    fun ignora(ruta: String): Boolean {
        val partes = ruta.trim('/').split('/')
        for (n in 1..partes.size) {
            val camino = partes.take(n).joinToString("/")
            val esCarpeta = n < partes.size
            var ignorada = false
            for (r in reglas) {
                if (r.soloCarpeta && !esCarpeta) continue
                if (r.regex.matches(camino)) ignorada = !r.negada
            }
            if (ignorada) return true
        }
        return false
    }

    companion object {
        private const val MAX_REGLAS = 20_000

        fun desde(texto: String): ReglasGitignore {
            val reglas = texto.lineSequence().take(MAX_REGLAS).mapNotNull { regla(it) }.toList()
            return ReglasGitignore(reglas)
        }

        private fun regla(linea: String): Regla? {
            var l = linea.trimEnd('\r').trimEnd()
            if (l.isBlank() || l.startsWith("#")) return null
            val negada = l.startsWith("!")
            if (negada) l = l.drop(1)
            val soloCarpeta = l.endsWith("/")
            l = l.trimEnd('/')
            if (l.isEmpty()) return null
            val anclada = l.startsWith("/") || l.dropLast(1).contains('/')
            l = l.trimStart('/')
            val cuerpo = runCatching { aRegex(l) }.getOrNull() ?: return null
            val completo = if (anclada) cuerpo else "(?:.*/)?$cuerpo"
            return runCatching { Regla(Regex(completo), negada, soloCarpeta) }.getOrNull()
        }

        private fun aRegex(entrada: String): String {
            var glob = entrada
            while ("**/**/" in glob) glob = glob.replace("**/**/", "**/") // varios seguidos solo hacen lento el casado
            val sb = StringBuilder()
            var i = 0
            while (i < glob.length) {
                val c = glob[i]
                when {
                    c == '*' && glob.startsWith("**/", i) -> { sb.append("(?:.*/)?"); i += 3; continue }
                    c == '*' && glob.startsWith("**", i) -> { sb.append(".*"); i += 2; continue }
                    c == '*' -> sb.append("[^/]*")
                    c == '?' -> sb.append("[^/]")
                    c == '[' -> {
                        val fin = glob.indexOf(']', i + 1)
                        if (fin < 0) sb.append("\\[") else {
                            val clase = glob.substring(i + 1, fin).replace("\\", "\\\\").replace("[", "\\[")
                            sb.append("[").append(if (clase.startsWith("!")) "^" + clase.drop(1) else clase).append("]")
                            i = fin
                        }
                    }
                    c == '\\' && i + 1 < glob.length -> { sb.append(Regex.escape(glob[i + 1].toString())); i++ }
                    else -> sb.append(Regex.escape(c.toString()))
                }
                i++
            }
            return sb.toString()
        }
    }
}
