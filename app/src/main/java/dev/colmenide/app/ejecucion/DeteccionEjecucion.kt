package dev.colmenide.app.ejecucion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Qué hace ▶ Ejecutar. [preparacion] (instalar dependencias) se ofrece antes, si existe. */
data class PlanEjecucion(
    val titulo: String,
    val comando: String,
    val preparacion: String? = null,
    /** Lo que se le enseña a la persona en vez de [preparacion] (sin la comprobación de uv). */
    val explicacion: String? = null,
)

private val SEGURO = Regex("^[A-Za-z0-9_./+=:,@%-]+$")

/** Comillas simples de shell: el texto nunca se interpreta (espacios, `'`, `$`…). */
fun comillas(texto: String): String {
    // Una ruta que empieza por «-» se confundiría con una opción del programa.
    val ruta = if (texto.startsWith("-")) "./$texto" else texto
    return if (ruta.isNotEmpty() && SEGURO.matches(ruta)) ruta else "'" + ruta.replace("'", "'\\''") + "'"
}

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

/** Python del entorno del proyecto (lo crea uv). */
const val PYTHON_DEL_VENV = ".venv/bin/python"
const val AVISO_SIN_UV = "Falta uv para los entornos de Python. Instálalo en Ajustes → Lenguajes → Python."

/** Crea `.venv` con uv solo si no existe (uv pide confirmación para sustituir uno). */
const val CREAR_VENV = "{ [ -d .venv ] || uv venv; }"
private val COMPROBAR_UV = "{ command -v uv >/dev/null 2>&1 || { echo ${comillas(AVISO_SIN_UV)} >&2; exit 127; }; }"

/**
 * [comando] precedido de la comprobación de uv. Los «||» quedan dentro de llaves: así dos
 * órdenes se pueden encadenar con «&&» (preparación && ejecución) sin cambiar su sentido.
 */
fun conUv(comando: String): String = "$COMPROBAR_UV && $comando"

/** Si `pyproject.toml` es un proyecto de uv (tiene `[project]`). */
private fun proyectoUv(archivos: Set<String>, leer: (String) -> String?): Boolean =
    "pyproject.toml" in archivos &&
        Regex("^\\s*\\[project]\\s*$", RegexOption.MULTILINE).containsMatchIn(leer("pyproject.toml").orEmpty())

/** Ejecuta un `.py` con el Python del `.venv` (creándolo con uv si falta). */
private fun pythonDelVenv(archivos: Set<String>, ruta: String): String =
    if (".venv" in archivos) "$PYTHON_DEL_VENV ${comillas(ruta)}" else conUv("$CREAR_VENV && $PYTHON_DEL_VENV ${comillas(ruta)}")

/**
 * Prepara el entorno de Python del proyecto con uv: `uv sync` en proyectos de uv; si no, crea
 * `.venv` (e instala `requirements.txt` si existe). `null` si el proyecto no es de Python.
 */
fun planEntornoPython(archivos: Set<String>, leer: (String) -> String?): PlanEjecucion? = when {
    proyectoUv(archivos, leer) -> PlanEjecucion("uv sync", conUv("uv sync"))
    "requirements.txt" in archivos -> PlanEjecucion("uv venv", conUv("$CREAR_VENV && uv pip install -r requirements.txt"))
    "pyproject.toml" in archivos || archivos.any { it.endsWith(".py") } -> PlanEjecucion("uv venv", conUv(CREAR_VENV))
    else -> null
}

/**
 * Elige el comando de ▶ Ejecutar (§6.4 del diseño). [archivos]: nombres de la raíz del proyecto
 * (incluidas carpetas como `node_modules`); [activo]: archivo abierto, relativo al proyecto;
 * [leer] da el contenido de un archivo de la raíz. `null` si no hay nada que ejecutar.
 */
fun detectarEjecucion(archivos: Set<String>, activo: String?, leer: (String) -> String?): PlanEjecucion? {
    propio(archivos, leer)?.let { return it }
    if ("package.json" in archivos) return node(archivos, leer)
    if ("Cargo.toml" in archivos) return PlanEjecucion("▶ cargo run", "cargo run")
    if ("pom.xml" in archivos) return PlanEjecucion("▶ mvn", "mvn -q compile exec:java")
    if ("build.gradle" in archivos || "build.gradle.kts" in archivos) return PlanEjecucion("▶ gradle run", "gradle run")
    if ("CMakeLists.txt" in archivos) return cmake(leer("CMakeLists.txt").orEmpty())
    val makefile = listOf("Makefile", "makefile", "GNUmakefile").firstOrNull { it in archivos }
    if (makefile != null) {
        val run = Regex("^run\\s*:", RegexOption.MULTILINE).containsMatchIn(leer(makefile).orEmpty())
        return if (run) PlanEjecucion("▶ make run", "make run") else PlanEjecucion("▶ make", "make")
    }
    if ("requirements.txt" in archivos || "pyproject.toml" in archivos) {
        val principal = activo?.takeIf { it.endsWith(".py") } ?: listOf("main.py", "app.py").firstOrNull { it in archivos }
        if (principal != null) {
            val titulo = "▶ ${principal.substringAfterLast('/')}"
            // uv run crea .venv e instala lo que falte según pyproject.toml/uv.lock.
            if (proyectoUv(archivos, leer)) return PlanEjecucion(titulo, conUv("uv run ${comillas(principal)}"))
            val preparacion = if ("requirements.txt" in archivos && ".venv" !in archivos) {
                conUv("$CREAR_VENV && uv pip install -r requirements.txt")
            } else {
                null
            }
            return PlanEjecucion(
                titulo,
                pythonDelVenv(archivos, principal),
                preparacion,
                explicacion = preparacion?.let { "uv pip install -r requirements.txt" },
            )
        }
    }
    if ("index.html" in archivos) return PlanEjecucion("▶ Servidor web", "python -m http.server 8000 --bind 127.0.0.1")
    activo?.let { suelto(it, archivos) }?.let { return it }
    // Sin archivo abierto ejecutable: el archivo principal de las plantillas.
    return listOf("main.py", "app.py", "index.js", "Main.java", "main.cpp", "main.c", "main.rs")
        .firstOrNull { it in archivos }
        ?.let { suelto(it, archivos) }
}

private fun propio(archivos: Set<String>, leer: (String) -> String?): PlanEjecucion? {
    if ("colmenide.json" !in archivos) return null
    val config = leer("colmenide.json")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
    val comando = config?.get("ejecutar")?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
    return comando?.takeIf { it.isNotBlank() }?.let { PlanEjecucion("▶ ${it.take(24)}", it) }
}

private fun node(archivos: Set<String>, leer: (String) -> String?): PlanEjecucion {
    val paquete: JsonObject? = leer("package.json")?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
    val scripts = paquete?.get("scripts")?.let { runCatching { it.jsonObject }.getOrNull() }
    val base = when {
        paquete == null -> "npm start"
        scripts?.containsKey("dev") == true -> "npm run dev"
        scripts?.containsKey("start") == true -> "npm start"
        else -> {
            val main = paquete["main"]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } ?: "index.js"
            "node ${comillas(main)}"
        }
    }
    val instalar = if ("node_modules" in archivos) "" else "npm install && "
    return PlanEjecucion("▶ $base", instalar + base)
}

private fun cmake(contenido: String): PlanEjecucion {
    val objetivo = Regex("add_executable\\s*\\(\\s*([^\\s)]+)", RegexOption.IGNORE_CASE).find(contenido)?.groupValues?.get(1)
    val compilar = "cmake -S . -B build && cmake --build build"
    return if (objetivo == null) PlanEjecucion("▶ cmake", compilar)
    else PlanEjecucion("▶ $objetivo", "$compilar && ${comillas("./build/$objetivo")}")
}

/** Comando para un archivo suelto según su extensión. */
private fun suelto(ruta: String, archivos: Set<String>): PlanEjecucion? {
    val nombre = ruta.substringAfterLast('/')
    val base = nombre.substringBeforeLast('.')
    val r = comillas(ruta)
    fun compilado(compilar: String): String {
        val salida = ".colmenide/$base"
        return "mkdir -p .colmenide && $compilar -o ${comillas(salida)} && ${comillas("./$salida")}"
    }
    val comando = when (nombre.substringAfterLast('.', "").lowercase()) {
        "py" -> pythonDelVenv(archivos, ruta)
        "js", "mjs", "cjs" -> "node $r"
        "java" -> "java $r"
        "cpp", "cc", "cxx" -> compilado("clang++ -std=c++20 -g $r")
        "c" -> compilado("clang -std=c17 -g $r")
        "rs" -> compilado("rustc $r")
        "sh" -> "bash $r"
        else -> return null
    }
    return PlanEjecucion("▶ $nombre", comando)
}
