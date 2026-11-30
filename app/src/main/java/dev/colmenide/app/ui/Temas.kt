package dev.colmenide.app.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Un tema de toda la app (interfaz, editor y terminal). [id] es también el archivo
 * `textmate/themes/<id>.json` de donde salen sus colores, salvo los de la marca ([propios]).
 */
data class TemaApp(
    val id: String,
    val nombre: String,
    val oscuro: Boolean,
    /** Tema TextMate que colorea el código. */
    val editorId: String = id,
    /** Colores de la interfaz si el tema no viene de un archivo (los de la marca). */
    val propios: Map<String, String>? = null,
)

const val TEMA_OSCURO_POR_DEFECTO = "colmena-oscuro"
const val TEMA_CLARO_POR_DEFECTO = "colmena-claro"

private val COLMENA_OSCURO = mapOf(
    "editor.background" to "#1E1E1E",
    "editor.foreground" to "#FFF3D1",
    "sideBar.background" to "#2E2214",
    "tab.inactiveBackground" to "#2E2214",
    "button.background" to "#F5A800",
    "textLink.foreground" to "#FFC53D",
    "terminal.ansiYellow" to "#E89400",
    "terminal.background" to "#1A1209",
    "terminal.foreground" to "#FFF3D1",
    "editorCursor.foreground" to "#F5A800",
    "terminal.ansiGreen" to "#7BC67E",
    "errorForeground" to "#FF8A80",
)
private val COLMENA_CLARO = mapOf(
    "editor.background" to "#FFFFFF",
    "editor.foreground" to "#22180C",
    "sideBar.background" to "#FFE7B0",
    "tab.inactiveBackground" to "#FFDC8F",
    "button.background" to "#8A4800",
    "textLink.foreground" to "#8F5300",
    "terminal.ansiYellow" to "#8A4800",
    "terminal.background" to "#FFF3D1",
    "terminal.foreground" to "#22180C",
    "editorCursor.foreground" to "#8A4800",
    "terminal.ansiGreen" to "#1B6B2A",
    "errorForeground" to "#B3261E",
)

/** Los temas que lleva la app (todos MIT o Apache-2.0; ver Ajustes → Acerca de). */
val TEMAS: List<TemaApp> = listOf(
    TemaApp("colmena-oscuro", "Colmena", true, editorId = "dark-plus", propios = COLMENA_OSCURO),
    TemaApp("dark-plus", "VS Code Oscuro (Dark+)", true),
    TemaApp("monokai", "Monokai", true),
    TemaApp("dracula", "Dracula", true),
    TemaApp("one-dark-pro", "One Dark Pro", true),
    TemaApp("github-dark", "GitHub Oscuro", true),
    TemaApp("github-dark-high-contrast", "GitHub Oscuro (alto contraste)", true),
    TemaApp("tokyo-night", "Tokyo Night", true),
    TemaApp("nord", "Nord", true),
    TemaApp("solarized-dark", "Solarized Oscuro", true),
    TemaApp("catppuccin-mocha", "Catppuccin Mocha", true),
    TemaApp("gruvbox-dark-medium", "Gruvbox Oscuro", true),
    TemaApp("night-owl", "Night Owl", true),
    TemaApp("material-theme-ocean", "Material Ocean", true),
    TemaApp("ayu-dark", "Ayu Oscuro", true),
    TemaApp("rose-pine", "Rosé Pine", true),
    TemaApp("synthwave-84", "Synthwave '84", true),
    TemaApp("vesper", "Vesper", true),
    TemaApp("min-dark", "Min Oscuro", true),
    TemaApp("colmena-claro", "Colmena Claro", false, editorId = "light-plus", propios = COLMENA_CLARO),
    TemaApp("light-plus", "VS Code Claro (Light+)", false),
    TemaApp("github-light", "GitHub Claro", false),
    TemaApp("github-light-high-contrast", "GitHub Claro (alto contraste)", false),
    TemaApp("solarized-light", "Solarized Claro", false),
    TemaApp("one-light", "One Light", false),
    TemaApp("catppuccin-latte", "Catppuccin Latte", false),
    TemaApp("gruvbox-light-medium", "Gruvbox Claro", false),
    TemaApp("ayu-light", "Ayu Claro", false),
    TemaApp("rose-pine-dawn", "Rosé Pine Dawn", false),
    TemaApp("min-light", "Min Claro", false),
)

fun temaPorId(id: String?): TemaApp? = TEMAS.firstOrNull { it.id == id }

private val CACHE = java.util.concurrent.ConcurrentHashMap<String, EsquemaColores>()

/** Como [esquemaDeTema], pero cada tema se lee del archivo una sola vez (el selector los pide a cada rato). */
fun esquemaDeTemaConCache(t: TemaApp, leer: (String) -> String?): EsquemaColores {
    CACHE[t.id]?.let { return it }
    var leido = t.propios != null
    val e = esquemaDeTema(t) { ruta -> leer(ruta).also { if (it != null) leido = true } }
    // Si el archivo no se pudo leer, el esquema es el de repuesto: no se guarda para volver a intentarlo.
    if (leido) CACHE[t.id] = e
    return e
}

/** El colorido de [t]: de sus colores propios o del archivo `textmate/themes/<id>.json` que da [leer] (ruta de assets → texto). */
fun esquemaDeTema(t: TemaApp, leer: (String) -> String?): EsquemaColores {
    val colores = t.propios ?: run {
        val texto = leer("textmate/themes/${t.id}.json")
        val raiz = texto?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        ((raiz?.get("colors") as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap()) ?: emptyMap()
    }
    return esquemaDe(colores, t.oscuro)
}
