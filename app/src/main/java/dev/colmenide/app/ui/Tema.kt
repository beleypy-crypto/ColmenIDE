package dev.colmenide.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Colores {
    val fondo = Color(0xFF22180C)
    val superficie = Color(0xFF2E2214)
    val ambar = Color(0xFFF5A800)
    val miel = Color(0xFFFFC53D)
    val naranja = Color(0xFFE89400)
    val crema = Color(0xFFFFF3D1)
    val exito = Color(0xFF7BC67E)
    val error = Color(0xFFFF8A80)
}

private val esquema = darkColorScheme(
    primary = Colores.ambar,
    onPrimary = Colores.fondo,
    secondary = Colores.miel,
    onSecondary = Colores.fondo,
    background = Colores.fondo,
    onBackground = Colores.crema,
    surface = Colores.superficie,
    onSurface = Colores.crema,
    surfaceVariant = Colores.superficie,
    onSurfaceVariant = Colores.crema.copy(alpha = 0.8f),
    error = Colores.error,
)

@Composable
fun Tema(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = esquema, content = content)
}
