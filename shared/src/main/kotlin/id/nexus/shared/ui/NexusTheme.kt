package id.nexus.shared.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

object NexusColors {
    val Bg = Color(0xFF0A0D13)
    val Panel = Color(0xFF121722)
    val Line = Color(0xFF232B3B)
    val Ink = Color(0xFFE8ECF4)
    val Muted = Color(0xFF8A94A8)
    val Accent = Color(0xFF2DD4A7)
    val OnAccent = Color(0xFF04110C)
    val Danger = Color(0xFFFF6B6B)
    val Warn = Color(0xFFF5B84A)
}

private val base = Typography()
private val NexusTypography = base.copy(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
)

@Composable
fun NexusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = NexusColors.Accent,
            onPrimary = NexusColors.OnAccent,
            background = NexusColors.Bg,
            onBackground = NexusColors.Ink,
            surface = NexusColors.Panel,
            onSurface = NexusColors.Ink,
            onSurfaceVariant = NexusColors.Muted,
            outline = NexusColors.Line,
            error = NexusColors.Danger,
        ),
        typography = NexusTypography,
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = NexusColors.Bg, content = content)
    }
}
