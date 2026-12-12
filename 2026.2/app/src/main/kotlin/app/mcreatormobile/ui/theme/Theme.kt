package app.mcreatormobile.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.mcreatormobile.core.AppSettings
import app.mcreatormobile.core.ThemeMode

fun isDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.AMOLED -> true
}

private fun onColor(c: Color): Color = if (c.luminance() > 0.5f) Color.Black else Color.White

/** Builds a full Material 3 scheme from a preset. In "classic" the accent picker supplies the colour. */
fun buildScheme(preset: ThemePreset, accent: Long, dark: Boolean): ColorScheme {
    val classic = preset.id == "classic"
    val primary = Color((if (classic) accent else preset.primary).toInt())
    val secondary = Color((if (classic) accent else preset.secondary).toInt())
    val tertiary = Color(preset.tertiary.toInt())
    val tint = Color((if (dark) preset.darkSurface else preset.lightSurface).toInt())
    // Dark mode lifts the brand colours towards white so text on them stays readable.
    val p = if (dark) primary.mix(Color.White, 0.25f) else primary
    val s = if (dark) secondary.mix(Color.White, 0.25f) else secondary
    val t = if (dark) tertiary.mix(Color.White, 0.15f) else tertiary
    val fg = if (dark) Color.White else Color.Black
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p, onPrimary = onColor(p),
        primaryContainer = p.mix(tint, if (dark) 0.65f else 0.8f), onPrimaryContainer = fg,
        secondary = s, onSecondary = onColor(s),
        secondaryContainer = s.mix(tint, if (dark) 0.7f else 0.82f), onSecondaryContainer = fg,
        tertiary = t, onTertiary = onColor(t),
        tertiaryContainer = t.mix(tint, if (dark) 0.7f else 0.8f), onTertiaryContainer = fg,
        background = tint, onBackground = fg,
        surface = tint, onSurface = fg,
        surfaceVariant = tint.mix(p, 0.08f), onSurfaceVariant = fg.copy(alpha = 0.75f),
        surfaceContainerLowest = tint.mix(if (dark) Color.Black else Color.White, 0.5f),
        surfaceContainerLow = tint.mix(p, 0.03f),
        surfaceContainer = tint.mix(p, 0.06f),
        surfaceContainerHigh = tint.mix(p, 0.09f),
        surfaceContainerHighest = tint.mix(p, 0.12f),
        outline = fg.copy(alpha = 0.5f).mix(p, 0.3f),
        outlineVariant = fg.copy(alpha = 0.2f).mix(p, 0.2f),
    )
}

/** Wraps the whole app so theme mode, colour theme and accent apply everywhere, not just in Settings. */
@Composable
fun MCreatorTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = isDarkTheme(settings.themeMode, isSystemInDarkTheme())
    val base = buildScheme(themePreset(settings.themeId), settings.accentColor, dark)
    val scheme = if (settings.themeMode == ThemeMode.AMOLED) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF101010),
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF1C1C1C),
            surfaceVariant = Color(0xFF1C1C1C),
        )
    } else base
    MaterialTheme(colorScheme = scheme, content = content)
}

val AccentChoices: List<Long> = listOf(
    0xFF4CAF50L, 0xFF2196F3L, 0xFF9C27B0L, 0xFFF44336L,
    0xFFFF9800L, 0xFF009688L, 0xFFE91E63L, 0xFF795548L,
)
