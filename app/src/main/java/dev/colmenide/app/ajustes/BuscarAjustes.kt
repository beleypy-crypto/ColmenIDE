package dev.colmenide.app.ajustes

import java.text.Normalizer

/** Una sección de Ajustes: su grupo, su título y las palabras con las que se encuentra en el buscador. */
data class SeccionAjustes(val grupo: String, val titulo: String, val palabras: List<String>)

/** Ajustes por temas: cada cosa junto a sus compañeras («Personalizar», «Programar», «Sistema»). */
val SECCIONES_AJUSTES: List<SeccionAjustes> = listOf(
    SeccionAjustes("Personalizar", "Apariencia", listOf("tema", "colores", "oscuro", "claro", "automático", "modo")),
    SeccionAjustes("Personalizar", "Editor", listOf("tamaño", "letra", "fuente", "ligaduras", "código", "jetbrains", "cascadia", "fira", "source code")),
    SeccionAjustes("Personalizar", "Terminal", listOf("letra", "fuente", "tamaño", "cursor", "parpadeo", "pellizcar", "jetbrains", "cascadia", "fira", "source code")),
    SeccionAjustes("Programar", "Lenguajes", listOf("instalar", "quitar", "javascript", "java", "c++", "rust")),
    SeccionAjustes("Programar", "Python", listOf("pyright", "pyrefly", "ruff", "uv", "tipos", "comprobación", "instalación", "diagnóstico")),
    SeccionAjustes("Programar", "Cuenta de Git", listOf("usuario", "token", "push", "pull", "github")),
    SeccionAjustes("Sistema", "Puente y Termux", listOf("puente", "termux", "registro", "reconectar", "repetir", "configuración")),
    SeccionAjustes("Sistema", "Acerca de", listOf("versión", "licencias", "créditos")),
)

private fun normalizar(texto: String): String =
    Normalizer.normalize(texto.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

/** Si [seccion] se ve con lo escrito en el buscador (sin mayúsculas ni tildes; en blanco, todo). */
fun coincideAjuste(filtro: String, seccion: SeccionAjustes): Boolean {
    val f = normalizar(filtro)
    if (f.isEmpty()) return true
    return (listOf(seccion.titulo, seccion.grupo) + seccion.palabras).any { normalizar(it).contains(f) }
}
