package id.zanqy.tetangga

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val Primary = Color(0xFF0F766E)       // teal 700, kontras >5:1 di putih
    val PrimaryDark = Color(0xFF115E59)
    val PrimaryTint = Color(0xFFE6F4F1)
    val Background = Color(0xFFF5F7F6)
    val Surface = Color(0xFFFFFFFF)
    val OnSurface = Color(0xFF16211F)
    val Muted = Color(0xFF4F5F5C)
    val Divider = Color(0xFFDCE5E2)
    val Error = Color(0xFFB3261E)
    val Success = Color(0xFF1B7A43)
    val SuccessTint = Color(0xFFE7F5EC)
    val WarningTint = Color(0xFFFFF4E0)
    val Warning = Color(0xFF8A5300)
}

private val Scheme = lightColorScheme(
    primary = Palette.Primary,
    onPrimary = Color.White,
    primaryContainer = Palette.PrimaryTint,
    onPrimaryContainer = Palette.PrimaryDark,
    secondary = Palette.PrimaryDark,
    onSecondary = Color.White,
    background = Palette.Background,
    onBackground = Palette.OnSurface,
    surface = Palette.Surface,
    onSurface = Palette.OnSurface,
    surfaceVariant = Palette.PrimaryTint,
    onSurfaceVariant = Palette.Muted,
    error = Palette.Error,
    onError = Color.White,
    outline = Palette.Divider
)

@Composable
fun TetanggaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
