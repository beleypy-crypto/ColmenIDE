package dev.colmenide.app.lsp

import dev.colmenide.app.ejecucion.CREAR_VENV
import dev.colmenide.app.ejecucion.PlanEjecucion
import dev.colmenide.app.ejecucion.comillas
import dev.colmenide.app.ejecucion.conUv
import dev.colmenide.app.ejecucion.esProyectoUv

/**
 * Códigos de «falta un paquete»: de Pyrefly (`missing-import`, `missing-source-for-stubs`) y de
 * Pyright (`reportMissingImports`, `reportMissingModuleSource`: hay stubs pero no el código).
 */
private val CODIGOS_DE_PAQUETE_FALTANTE =
    setOf("missing-import", "missing-source-for-stubs", "reportMissingImports", "reportMissingModuleSource")
/** Pyrefly pone el módulo entre `acentos graves`; Pyright, entre "comillas". */
private val ENTRE_COMILLAS = Regex("`([^`]+)`|\"([^\"]+)\"")

/**
 * El módulo de nivel superior que falta según [d] («Cannot find module `langchain.chains`» →
 * `langchain`), o `null` si el problema no es de un paquete que falta (o es un import relativo,
 * que apunta al propio proyecto).
 */
fun moduloFaltante(d: Diagnostico): String? {
    if (d.codigo !in CODIGOS_DE_PAQUETE_FALTANTE) return null
    val m = ENTRE_COMILLAS.find(d.mensaje) ?: return null
    val modulo = m.groupValues[1].ifEmpty { m.groupValues[2] }
    if (modulo.startsWith(".")) return null
    return modulo.substringBefore('.').takeIf { it.isNotEmpty() }
}

/** El nombre en PyPI cuando difiere del que se importa (`import cv2` → `opencv-python`). */
private val NOMBRES_DISTINTOS = mapOf(
    "cv2" to "opencv-python",
    "PIL" to "pillow",
    "yaml" to "pyyaml",
    "sklearn" to "scikit-learn",
    "skimage" to "scikit-image",
    "bs4" to "beautifulsoup4",
    "dotenv" to "python-dotenv",
    "dateutil" to "python-dateutil",
    "jwt" to "pyjwt",
    "serial" to "pyserial",
    "usb" to "pyusb",
    "OpenSSL" to "pyopenssl",
    "Crypto" to "pycryptodome",
    "attr" to "attrs",
    "git" to "gitpython",
    "magic" to "python-magic",
    "MySQLdb" to "mysqlclient",
    "psycopg2" to "psycopg2-binary",
    "docx" to "python-docx",
    "pptx" to "python-pptx",
    "fitz" to "pymupdf",
    "telegram" to "python-telegram-bot",
    "discord" to "discord.py",
    "zmq" to "pyzmq",
)

fun nombreDePaquete(modulo: String): String = NOMBRES_DISTINTOS[modulo] ?: modulo

private val NOMBRE_VALIDO = Regex("^[A-Za-z0-9][A-Za-z0-9._-]*$")

/**
 * Si [nombre] es un nombre de paquete simple. El nombre sale del texto de un archivo o de lo que
 * teclea la persona, y acaba en una orden de shell: solo letras, números, «.», «_» y «-», sin
 * empezar por guion (que sería una opción de uv).
 */
fun nombreValido(nombre: String): Boolean = nombre.length <= 100 && NOMBRE_VALIDO.matches(nombre)

/**
 * Cómo instalar [paquete] con uv: en un proyecto de uv, `uv add` (queda en `pyproject.toml`); si no,
 * se crea `.venv` si falta y `uv pip install`. [archivos] son los de la raíz del proyecto.
 */
fun planInstalarPaquete(archivos: Set<String>, pyproject: String?, paquete: String): PlanEjecucion {
    require(nombreValido(paquete)) { "Nombre de paquete no válido: $paquete" }
    val p = comillas(paquete)
    return if (esProyectoUv(archivos) { if (it == "pyproject.toml") pyproject else null }) {
        PlanEjecucion("uv add $paquete", conUv("uv add $p"))
    } else {
        PlanEjecucion("uv pip install $paquete", conUv("$CREAR_VENV && uv pip install $p"))
    }
}
