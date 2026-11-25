package dev.colmenide.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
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

/** Colores de acento y de estado que dependen del tema (en claro, más oscuros para leerse sobre crema). */
data class Paleta(val miel: Color, val ambar: Color, val naranja: Color, val exito: Color, val error: Color)

private val paletaOscura = Paleta(
    miel = Marca.miel,
    ambar = Marca.ambar,
    naranja = Marca.naranja,
    exito = Color(0xFF7BC67E),
    error = Color(0xFFFF8A80),
)

// Contraste de al menos 4,5:1 sobre el fondo crema y las superficies claras.
private val paletaClara = Paleta(
    miel = Color(0xFF7A4100),
    ambar = Color(0xFF8F5300),
    naranja = Color(0xFF8A4800),
    exito = Color(0xFF1B6B2A),
    error = Color(0xFFB3261E),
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

private val esquema = darkColorScheme(
    primary = Marca.ambar,
    onPrimary = Marca.fondo,
    secondary = Marca.miel,
    onSecondary = Marca.fondo,
    background = Marca.fondo,
    onBackground = Marca.crema,
    surface = Marca.superficie,
    onSurface = Marca.crema,
    surfaceVariant = Marca.superficie,
    onSurfaceVariant = Marca.crema.copy(alpha = 0.8f),
    error = paletaOscura.error,
)

private val esquemaClaro = lightColorScheme(
    primary = Marca.naranja,
    onPrimary = Marca.fondo,
    secondary = Marca.ambar,
    onSecondary = Marca.fondo,
    background = Marca.crema,
    onBackground = Marca.fondo,
    surface = Color(0xFFFFE7B0),
    onSurface = Marca.fondo,
    surfaceVariant = Color(0xFFFFDC8F),
    onSurfaceVariant = Marca.fondo.copy(alpha = 0.8f),
    error = paletaClara.error,
)

@Composable
fun Tema(oscuro: Boolean = true, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPaleta provides if (oscuro) paletaOscura else paletaClara) {
        MaterialTheme(colorScheme = if (oscuro) esquema else esquemaClaro, content = content)
    }
}
