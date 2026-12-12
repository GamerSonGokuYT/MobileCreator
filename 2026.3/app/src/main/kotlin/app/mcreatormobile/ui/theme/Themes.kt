package app.mcreatormobile.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * A colour theme. Light and dark schemes are derived from these few colours in [buildScheme], so every theme
 * works in light, dark and AMOLED mode. "classic" has no colours of its own: it follows the accent picker.
 */
data class ThemePreset(
    val id: String,
    val name: String,
    val primary: Long,
    val secondary: Long,
    val tertiary: Long,
    /** Surface tint for light mode (very light shade of the theme). */
    val lightSurface: Long,
    /** Surface tint for dark mode (very dark shade of the theme). */
    val darkSurface: Long,
)

val ThemePresets: List<ThemePreset> = listOf(
    ThemePreset("classic", "Classic", 0xFF4CAF50, 0xFF4CAF50, 0xFF2196F3, 0xFFF6FBF4, 0xFF10150F),
    ThemePreset("ocean", "Ocean", 0xFF0277BD, 0xFF00838F, 0xFF26C6DA, 0xFFF1F8FC, 0xFF0B141A),
    ThemePreset("sunset", "Sunset", 0xFFE65100, 0xFFC2185B, 0xFFFFB300, 0xFFFFF7F2, 0xFF1A110C),
    ThemePreset("forest", "Forest", 0xFF2E7D32, 0xFF558B2F, 0xFF8D6E63, 0xFFF3F8F1, 0xFF0D140D),
    ThemePreset("lavender", "Lavender", 0xFF7E57C2, 0xFF9575CD, 0xFFF06292, 0xFFF7F4FC, 0xFF14111B),
    ThemePreset("rose", "Rose", 0xFFD81B60, 0xFFAD1457, 0xFFFF8A65, 0xFFFFF4F7, 0xFF1B0F14),
    ThemePreset("midnight", "Midnight", 0xFF3949AB, 0xFF5C6BC0, 0xFF7E57C2, 0xFFF3F4FB, 0xFF0A0C18),
    ThemePreset("amber", "Amber", 0xFFFF8F00, 0xFFF57C00, 0xFFFFD54F, 0xFFFFF9EC, 0xFF18130A),
    ThemePreset("mint", "Mint", 0xFF00897B, 0xFF26A69A, 0xFF80CBC4, 0xFFF0FAF8, 0xFF0A1514),
    ThemePreset("crimson", "Crimson", 0xFFC62828, 0xFFB71C1C, 0xFFFF7043, 0xFFFFF5F5, 0xFF1A0E0E),
    ThemePreset("slate", "Slate", 0xFF546E7A, 0xFF78909C, 0xFF4DB6AC, 0xFFF4F6F7, 0xFF0F1315),
    ThemePreset("cyber", "Cyberpunk", 0xFFD500F9, 0xFF00E5FF, 0xFFFFEA00, 0xFFFBF2FE, 0xFF0E0A14),
    ThemePreset("coffee", "Coffee", 0xFF6D4C41, 0xFF8D6E63, 0xFFD7A86E, 0xFFFAF6F3, 0xFF151009),
    ThemePreset("sakura", "Sakura", 0xFFEC407A, 0xFFF48FB1, 0xFFCE93D8, 0xFFFFF5F9, 0xFF1A1014),
    ThemePreset("arctic", "Arctic", 0xFF039BE5, 0xFF4FC3F7, 0xFFB3E5FC, 0xFFF2FAFE, 0xFF0A1318),
    ThemePreset("lava", "Lava", 0xFFFF3D00, 0xFFDD2C00, 0xFFFFAB00, 0xFFFFF4F0, 0xFF1A0D08),
    ThemePreset("emerald", "Emerald", 0xFF00A86B, 0xFF009688, 0xFFC0CA33, 0xFFF0FAF5, 0xFF08150F),
    ThemePreset("royal", "Royal", 0xFF1A237E, 0xFF5E35B1, 0xFFFFC107, 0xFFF3F3FB, 0xFF0A0B1A),
    ThemePreset("desert", "Desert", 0xFFBF8040, 0xFFA1887F, 0xFFE0A458, 0xFFFBF7F0, 0xFF16110A),
    ThemePreset("neon", "Neon", 0xFF00C853, 0xFF00B8D4, 0xFFAEEA00, 0xFFF1FBF4, 0xFF081109),
)

fun themePreset(id: String): ThemePreset = ThemePresets.firstOrNull { it.id == id } ?: ThemePresets.first()

fun Color.mix(other: Color, fraction: Float): Color = androidx.compose.ui.graphics.lerp(this, other, fraction)
