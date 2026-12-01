package dev.colmenide.app.espacio

import androidx.annotation.DrawableRes
import dev.colmenide.app.R

/** Lo que se puede hacer desde el menú ⋮ del editor. */
enum class AccionMenu {
    ABRIR_RAPIDO, BUSCAR_PROYECTO, SIMBOLOS, DEFINICION, USOS, SIMBOLOS_PROYECTO,
    DESHACER, REHACER, GUARDAR, COMENTAR, BUSCAR, RENOMBRAR,
    INFORMACION, FORMATEAR, ORDENAR_IMPORTS, ARREGLAR_TODO, ENTORNO_PYTHON,
    VISTA_PREVIA, PUENTE,
}

/** Una opción del menú. Las [enFila] (deshacer, rehacer, guardar) se dibujan juntas como tres botones. */
data class ItemMenu(
    val accion: AccionMenu,
    val texto: String,
    @param:DrawableRes val icono: Int,
    val atajo: String? = null,
    val habilitado: Boolean = true,
    val enFila: Boolean = false,
)

data class GrupoMenu(val titulo: String, val items: List<ItemMenu>)

/**
 * El menú ⋮ ordenado por grupos: cada acción junto a sus parecidas («Ir a», «Editar», «Código Python» y
 * «Herramientas»). Los grupos sin nada que ofrecer no salen.
 */
fun gruposMenu(hayArchivo: Boolean, esPython: Boolean, puedeGuardar: Boolean, hayVistaPrevia: Boolean, urlVista: String? = null): List<GrupoMenu> {
    val irA = buildList {
        add(ItemMenu(AccionMenu.ABRIR_RAPIDO, "Abrir archivo por nombre", R.drawable.ic_description, "Ctrl+P"))
        add(ItemMenu(AccionMenu.BUSCAR_PROYECTO, "Buscar en el proyecto", R.drawable.ic_manage_search, "Ctrl+⇧+F"))
        if (hayArchivo) add(ItemMenu(AccionMenu.SIMBOLOS, "Funciones y clases", R.drawable.ic_data_object, "Ctrl+⇧+O"))
        if (esPython) {
            add(ItemMenu(AccionMenu.DEFINICION, "Ir a la definición", R.drawable.ic_arrow_outward, "F12"))
            add(ItemMenu(AccionMenu.USOS, "Buscar usos", R.drawable.ic_travel_explore, "⇧+F12"))
            add(ItemMenu(AccionMenu.SIMBOLOS_PROYECTO, "Símbolo del proyecto", R.drawable.ic_code, "Ctrl+T"))
        }
    }
    val editar = if (!hayArchivo) emptyList() else buildList {
        add(ItemMenu(AccionMenu.DESHACER, "Deshacer", R.drawable.ic_undo, "Ctrl+Z", enFila = true))
        add(ItemMenu(AccionMenu.REHACER, "Rehacer", R.drawable.ic_redo, "Ctrl+Y", enFila = true))
        add(ItemMenu(AccionMenu.GUARDAR, "Guardar", R.drawable.ic_save, "Ctrl+S", habilitado = puedeGuardar, enFila = true))
        add(ItemMenu(AccionMenu.COMENTAR, "Comentar o descomentar", R.drawable.ic_comment, "Ctrl+/"))
        add(ItemMenu(AccionMenu.BUSCAR, "Buscar y reemplazar", R.drawable.ic_find_replace, "Ctrl+F"))
        if (esPython) add(ItemMenu(AccionMenu.RENOMBRAR, "Renombrar símbolo", R.drawable.ic_drive_file_rename, "F2"))
    }
    val python = buildList {
        if (esPython) {
            add(ItemMenu(AccionMenu.INFORMACION, "Información del símbolo", R.drawable.ic_info))
            add(ItemMenu(AccionMenu.FORMATEAR, "Dar formato", R.drawable.ic_format_align_left, "Ruff"))
            add(ItemMenu(AccionMenu.ORDENAR_IMPORTS, "Ordenar imports", R.drawable.ic_sort_by_alpha))
            add(ItemMenu(AccionMenu.ARREGLAR_TODO, "Arreglar todo", R.drawable.ic_build, "Ruff"))
        }
        add(ItemMenu(AccionMenu.ENTORNO_PYTHON, "Entorno de Python", R.drawable.ic_inventory_2, "uv"))
    }
    val herramientas = listOf(
        ItemMenu(
            AccionMenu.VISTA_PREVIA,
            if (urlVista != null) "Vista previa ($urlVista)" else "Vista previa (no hay web en marcha)",
            R.drawable.ic_public,
            habilitado = hayVistaPrevia,
        ),
        ItemMenu(AccionMenu.PUENTE, "Estado del puente", R.drawable.ic_hub),
    )
    return listOf(
        GrupoMenu("Ir a", irA),
        GrupoMenu("Editar", editar),
        GrupoMenu("Código Python", python),
        GrupoMenu("Herramientas", herramientas),
    ).filter { it.items.isNotEmpty() }
}

/** Las pestañas del panel de abajo: hermanas que se turnan el mismo sitio. Git abre su pantalla. */
enum class PestanaInferior { TERMINAL, PROBLEMAS, AGENTE }

/**
 * Qué pasa al tocar la pestaña [pulsada]: si ya estaba a la vista, el panel se oculta; si no, se muestra
 * esa pestaña (a media pantalla si estaba oculto; si estaba a pantalla completa, sigue así).
 */
fun alPulsarPestana(panel: Panel, actual: PestanaInferior, pulsada: PestanaInferior, agenteCompleto: Boolean = false): Pair<Panel, PestanaInferior> = when {
    panel != Panel.OCULTO && actual == pulsada -> Panel.OCULTO to actual
    // En el teléfono el chat necesita toda la altura (con el teclado abierto, a media pantalla no cabe).
    pulsada == PestanaInferior.AGENTE && agenteCompleto -> Panel.COMPLETO to pulsada
    panel == Panel.OCULTO -> Panel.MITAD to pulsada
    else -> panel to pulsada
}

/** Al ejecutar algo (▶, instalar un paquete…) se enseña la terminal, sea cual sea la pestaña que estaba. */
fun alLanzar(panel: Panel): Pair<Panel, PestanaInferior> =
    (if (panel == Panel.OCULTO) Panel.MITAD else panel) to PestanaInferior.TERMINAL
