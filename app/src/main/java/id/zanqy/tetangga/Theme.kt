package id.zanqy.tetangga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

object Palette {
    // Frosted Glass — dari preview tetangga-ui-03
    val GradStart = Color(0xFF1B3B6F)
    val GradMid = Color(0xFF6A4C93)
    val GradEnd = Color(0xFFE07A5F)

    val Primary = Color(0xFFFFFFFF)
    val PrimaryDark = Color(0xFF1B3B6F)
    val PrimaryTint = Color(0x33FFFFFF)       // ~20% white glass
    val Background = Color(0xFF1B3B6F)
    val Surface = Color(0x29FFFFFF)           // ~16% white glass
    val SurfaceStrong = Color(0x40FFFFFF)     // ~25% white for emphasis cards
    val OnSurface = Color(0xFFFFFFFF)
    val Muted = Color(0xC7FFFFFF)             // 78% white
    val Divider = Color(0x47FFFFFF)           // 28% white
    val Error = Color(0xFFFFB4AB)
    val Success = Color(0xFF9BF0C0)
    val SuccessTint = Color(0x335DF0B0)
    val Warning = Color(0xFFFFD48A)
    val WarningTint = Color(0x33FFB74D)
    val DialogSurface = Color(0xFF1E2A44)     // opaque dark glass for dialogs/notif (tidak tembus)
}

fun Modifier.glassCard(radius: Int = 20) = this
    .clip(RoundedCornerShape(radius.dp))
    .background(Palette.Surface)
    .border(1.dp, Palette.Divider, RoundedCornerShape(radius.dp))

@Composable
fun GlassBackground(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Palette.GradStart, Palette.GradMid, Palette.GradEnd),
                    start = androidx.compose.ui.geometry.Offset(0f, 0f),
                    end = androidx.compose.ui.geometry.Offset(900f, 1800f)
                )
            )
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides Palette.OnSurface
        ) {
            content()
        }
    }
}

private val Scheme = lightColorScheme(
    primary = Palette.Primary,
    onPrimary = Palette.PrimaryDark,
    primaryContainer = Palette.PrimaryTint,
    onPrimaryContainer = Color.White,
    secondary = Color.White,
    onSecondary = Palette.PrimaryDark,
    secondaryContainer = Color(0x33FFFFFF),
    onSecondaryContainer = Color.White,
    background = Palette.Background,
    onBackground = Palette.OnSurface,
    surface = Palette.Surface,
    onSurface = Palette.OnSurface,
    surfaceVariant = Palette.SurfaceStrong,
    onSurfaceVariant = Palette.Muted,
    surfaceContainer = Palette.DialogSurface,
    surfaceContainerHigh = Palette.DialogSurface,
    surfaceContainerHighest = Palette.DialogSurface,
    surfaceContainerLow = Palette.DialogSurface,
    surfaceContainerLowest = Palette.DialogSurface,
    error = Palette.Error,
    onError = Color(0xFF3A0A08),
    outline = Palette.Divider
)

@Composable
fun TetanggaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, content = content)
}
