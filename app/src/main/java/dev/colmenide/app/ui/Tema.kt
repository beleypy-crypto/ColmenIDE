package dev.colmenide.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colores de la marca (`marca/`), fijos. */
private object Marca {
    val fondo = Color(0xFF22180C)
    val superficie = Color(0xFF2E2214)
    val ambar = Color(0xFFF5A800)
    val miel = Color(0xFFFFC53D)
    val naranja = Color(0xFFE89400)
    val crema = Color(0xFFFFF3D1)
}

/** Colores de acento y de estado que dependen del tema (todos con contraste suficiente sobre su fondo). */
data class Paleta(val miel: Color, val ambar: Color, val naranja: Color, val exito: Color, val error: Color)

private val paletaOscura = Paleta(
    miel = Marca.miel,
    ambar = Marca.ambar,
    naranja = Marca.naranja,
    exito = Color(0xFF7BC67E),
    error = Color(0xFFFF8A80),
)

val LocalPaleta = staticCompositionLocalOf { paletaOscura }

object Colores {
    /** Fondo oscuro de la marca (también el color del texto sobre ámbar). */
    val fondo = Marca.fondo
    val superficie = Marca.superficie
    /** Crema de la marca: texto sobre fondos oscuros fijos (la terminal). */
    val crema = Marca.crema

    val miel: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.miel
    val ambar: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.ambar
    val naranja: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.naranja
    val exito: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.exito
    val error: Color @Composable @ReadOnlyComposable get() = LocalPaleta.current.error
}

/** Los colores del tema [colores] como esquema de Material y paleta de la app. */
@Composable
fun Tema(colores: EsquemaColores, content: @Composable () -> Unit) {
    fun c(v: Int) = Color(v)
    val paleta = Paleta(
        miel = c(colores.acentoTexto),
        ambar = c(colores.secundario),
        naranja = c(colores.terciario),
        exito = c(colores.exito),
        error = c(colores.error),
    )
    // Los roles de Material que no se pasaban se quedaban en el morado de fábrica (menús, diálogos, chips).
    val contenedorPrimario = mezclar(colores.fondo, colores.acento, 0.25)
    val contenedorSecundario = mezclar(colores.fondo, colores.secundario, 0.25)
    val esquema = if (colores.oscuro) {
        darkColorScheme(
            primaryContainer = c(contenedorPrimario), onPrimaryContainer = c(ajustarContraste(colores.texto, contenedorPrimario, 4.5)),
            secondaryContainer = c(contenedorSecundario), onSecondaryContainer = c(ajustarContraste(colores.texto, contenedorSecundario, 4.5)),
            surfaceContainerLowest = c(colores.fondo), surfaceContainerLow = c(mezclar(colores.fondo, colores.superficie, 0.5)),
            surfaceContainer = c(colores.superficie), surfaceContainerHigh = c(colores.variante),
            surfaceContainerHighest = c(mezclar(colores.variante, colores.texto, 0.08)),
            outline = c(ajustarContraste(mezclar(colores.fondo, colores.texto, 0.5), colores.fondo, 3.0)),
            outlineVariant = c(mezclar(colores.fondo, colores.texto, 0.2)),
            inverseSurface = c(colores.texto), inverseOnSurface = c(colores.fondo), inversePrimary = c(colores.acentoTexto),
            primary = c(colores.acento), onPrimary = c(colores.sobreAcento),
            secondary = c(colores.secundario), onSecondary = c(textoSobre(colores.secundario)),
            background = c(colores.fondo), onBackground = c(colores.texto),
            surface = c(colores.superficie), onSurface = c(colores.textoSuperficie),
            surfaceVariant = c(colores.variante), onSurfaceVariant = c(ajustarContraste(mezclar(colores.textoVariante, colores.variante, 0.2), colores.variante, 4.5)),
            error = c(colores.error),
        )
    } else {
        lightColorScheme(
            primaryContainer = c(contenedorPrimario), onPrimaryContainer = c(ajustarContraste(colores.texto, contenedorPrimario, 4.5)),
            secondaryContainer = c(contenedorSecundario), onSecondaryContainer = c(ajustarContraste(colores.texto, contenedorSecundario, 4.5)),
            surfaceContainerLowest = c(colores.fondo), surfaceContainerLow = c(mezclar(colores.fondo, colores.superficie, 0.5)),
            surfaceContainer = c(colores.superficie), surfaceContainerHigh = c(colores.variante),
            surfaceContainerHighest = c(mezclar(colores.variante, colores.texto, 0.08)),
            outline = c(ajustarContraste(mezclar(colores.fondo, colores.texto, 0.5), colores.fondo, 3.0)),
            outlineVariant = c(mezclar(colores.fondo, colores.texto, 0.2)),
            inverseSurface = c(colores.texto), inverseOnSurface = c(colores.fondo), inversePrimary = c(colores.acentoTexto),
            primary = c(colores.acento), onPrimary = c(colores.sobreAcento),
            secondary = c(colores.secundario), onSecondary = c(textoSobre(colores.secundario)),
            background = c(colores.fondo), onBackground = c(colores.texto),
            surface = c(colores.superficie), onSurface = c(colores.textoSuperficie),
            surfaceVariant = c(colores.variante), onSurfaceVariant = c(ajustarContraste(mezclar(colores.textoVariante, colores.variante, 0.2), colores.variante, 4.5)),
            error = c(colores.error),
        )
    }
    CompositionLocalProvider(LocalPaleta provides paleta) {
        MaterialTheme(colorScheme = esquema, content = content)
    }
}

/** El tema de la marca (Colmena), claro u oscuro. */
@Composable
fun Tema(oscuro: Boolean = true, content: @Composable () -> Unit) {
    val colores = remember(oscuro) { esquemaDeTema(temaPorId(if (oscuro) TEMA_OSCURO_POR_DEFECTO else TEMA_CLARO_POR_DEFECTO)!!) { null } }
    Tema(colores, content)
}
