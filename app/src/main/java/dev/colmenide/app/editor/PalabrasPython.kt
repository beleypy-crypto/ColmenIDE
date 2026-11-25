package dev.colmenide.app.editor

import dev.colmenide.app.lsp.Sugerencia
import dev.colmenide.app.lsp.TipoSugerencia

private val PALABRAS_CLAVE = listOf(
    "False", "None", "True", "and", "as", "assert", "async", "await", "break", "case", "class", "continue", "def", "del",
    "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in", "is", "lambda", "match", "nonlocal",
    "not", "or", "pass", "raise", "return", "try", "while", "with", "yield",
)

private val FUNCIONES = listOf(
    "abs", "all", "any", "bool", "bytes", "callable", "chr", "dict", "dir", "divmod", "enumerate", "filter", "float",
    "format", "getattr", "hasattr", "help", "id", "input", "int", "isinstance", "issubclass", "iter", "len", "list", "map",
    "max", "min", "next", "object", "open", "ord", "pow", "print", "range", "repr", "reversed", "round", "set", "setattr",
    "sorted", "str", "sum", "super", "tuple", "type", "vars", "zip",
)

private val EXCEPCIONES = listOf(
    "ArithmeticError", "AssertionError", "AttributeError", "BaseException", "Exception", "FileNotFoundError", "ImportError",
    "ImportWarning", "IndexError", "KeyError", "KeyboardInterrupt", "ModuleNotFoundError", "NameError", "NotImplementedError",
    "OSError", "PermissionError", "RuntimeError", "StopIteration", "SyntaxError", "TypeError", "ValueError", "Warning",
    "ZeroDivisionError",
)

/**
 * Palabras clave, funciones y excepciones de Python que empiezan por [prefijo]: lo que se sugiere
 * cuando no hay servidor (sin conexión o sin «Ayuda para Python»). Sin prefijo, nada.
 */
fun sugerenciasLocales(prefijo: String): List<Sugerencia> {
    if (prefijo.isEmpty()) return emptyList()
    fun a(nombres: List<String>, tipo: TipoSugerencia, grupo: Char) = nombres
        .filter { it.startsWith(prefijo, ignoreCase = true) }
        .map { Sugerencia(it, it, null, tipo, "$grupo$it", it) }
    return a(PALABRAS_CLAVE, TipoSugerencia.PALABRA_CLAVE, '0') + a(FUNCIONES, TipoSugerencia.FUNCION, '1') + a(EXCEPCIONES, TipoSugerencia.CLASE, '2')
}
