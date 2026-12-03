// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import app.shiyu.journal.journalAppearance
import app.van.timetable.domain.CoursePalette
import app.van.timetable.ui.nexio.LocalTextMotionEnabled
import app.van.timetable.ui.nexio.LocalVanMaterialLevel
import com.haooz.softglass.GlassMaterialLevel

data class VanColors(
    val dark: Boolean,
    val top: Color,
    val background: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val blue: Color,
    val tones: List<Color>,
    val inactive: Color,
    val inactiveText: Color,
    val border: Color,
)

// Match the journal WebView palette in assets/app.css.
private val journalCourseTones = listOf(
    Color(0xFF2563EB), Color(0xFF7C3AED), Color(0xFF059669),
    Color(0xFFD97706), Color(0xFFDB2777), Color(0xFF0891B2),
)
private val light = VanColors(
    false, Color(0xFFF7F8FA), Color(0xFFF7F8FA), Color.White,
    Color(0xFF111827), Color(0xFF6B7280), Color(0xFF2563EB),
    journalCourseTones, Color(0xFFF2F4F8), Color(0xFF6B7280), Color(0xFFE5E7EB),
)
private val dark = VanColors(
    true, Color(0xFF0D1117), Color(0xFF0D1117), Color(0xFF161B22),
    Color(0xFFF3F4F6), Color(0xFF9CA3AF), Color(0xFF3B82F6),
    journalCourseTones, Color(0xFF21262D), Color(0xFF9CA3AF), Color(0xFF30363D),
)
val LocalVan = staticCompositionLocalOf { light }

fun VanColors.courseColor(course: app.van.timetable.domain.Course): Color =
    course.customColor?.let { Color(it) } ?: tones[Math.floorMod(course.color, tones.size)]

fun courseTextColor(color: Color): Color =
    Color(CoursePalette.textArgb(color.toArgb().toLong() and 0xFFFFFFFF))

private fun courseScheme(c: VanColors): ColorScheme {
    val base = if (c.dark) darkColorScheme() else lightColorScheme()
    val accentFill = c.blue.copy(alpha = if (c.dark) .18f else .1f).compositeOver(c.surface)
    return base.copy(
        primary = c.blue, onPrimary = Color.White, primaryContainer = accentFill, onPrimaryContainer = c.text,
        secondary = c.blue, onSecondary = Color.White, secondaryContainer = accentFill, onSecondaryContainer = c.text,
        tertiary = c.blue, tertiaryContainer = accentFill, onTertiaryContainer = c.text,
        background = c.background, onBackground = c.text, surface = c.surface, onSurface = c.text,
        surfaceVariant = c.inactive, onSurfaceVariant = c.muted, surfaceTint = c.surface,
        surfaceContainerLowest = c.background, surfaceContainerLow = c.surface, surfaceContainer = c.surface,
        surfaceContainerHigh = c.surface, surfaceContainerHighest = c.inactive,
        outline = c.muted, outlineVariant = c.border, error = if (c.dark) Color(0xFFF87171) else Color(0xFFDC2626),
    )
}

private val courseTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
)
private val courseShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(16.dp),
)

@Composable
fun JournalCourseTheme(fontScale: Float = 1f, content: @Composable () -> Unit) {
    val isDark = when (journalAppearance()) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val colors = if (isDark) dark else light
    val scheme = remember(colors) { courseScheme(colors) }
    val density = LocalDensity.current
    val view = LocalView.current
    SideEffect {
        (view.context as? android.app.Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }
    CompositionLocalProvider(
        LocalVan provides colors,
        LocalVanMaterialLevel provides GlassMaterialLevel.NONE,
        LocalTextMotionEnabled provides false,
        LocalDensity provides Density(density.density, density.fontScale * fontScale),
    ) {
        MaterialTheme(colorScheme = scheme, shapes = courseShapes, typography = courseTypography) {
            Surface(Modifier.fillMaxSize(), color = colors.background) { content() }
        }
    }
}
