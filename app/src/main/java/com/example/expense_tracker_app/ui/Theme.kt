package com.example.expense_tracker_app.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.expense_tracker_app.R

val Ink = Color(0xFF17364C)
val Muted = Color(0xFF4A6579)
val Blue = Color(0xFF2F6485)
val Navy = Color(0xFF1E4560)
val NavIdle = Color(0xFFBFD6E2)
val Amber = Color(0xFFEFA662)
val AmberSoft = Color(0xFFFFF3E2)
val Cream = Color(0xFFFCF4E8)
val Line = Color(0xFFE6EDF1)
val More = Color(0xFF9A4F12)
val Less = Color(0xFF27607F)
val SkyTop = Color(0xFFBFDCE9)
val SkyBottom = Color(0xFFFDEBD0)
val Peach = Color(0xFFFBDDBB)
val Ice = Color(0xFFCFE3EC)
val Leaf = Color(0xFFD9E8DC)
val Sand = Color(0xFFE9E4DA)

val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Poppins, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

/** The sizes used in the design, by role. */
object Type {
    val hero = style(56, 64, FontWeight.SemiBold).copy(letterSpacing = (-2).sp)
    val big = style(36, 44, FontWeight.SemiBold).copy(letterSpacing = (-1).sp)
    val title = style(28, 36, FontWeight.SemiBold)
    val screen = style(24, 32, FontWeight.SemiBold)
    val value = style(22, 30, FontWeight.SemiBold)
    val heading = style(16, 24, FontWeight.SemiBold)
    val body = style(15, 22)
    val bodyMedium = style(15, 22, FontWeight.Medium)
    val bodyBold = style(15, 22, FontWeight.SemiBold)
    val small = style(14, 20)
    val smallMedium = style(14, 20, FontWeight.Medium)
    val caption = style(13, 18)
    val nav = style(12, 16)
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Blue, onPrimary = Color.White, primaryContainer = Ice, onPrimaryContainer = Ink,
            secondary = Amber, onSecondary = Ink, secondaryContainer = Ice, onSecondaryContainer = Ink,
            tertiary = Navy, background = Cream, onBackground = Ink, surface = Cream, onSurface = Ink,
            surfaceVariant = Line, onSurfaceVariant = Muted, outline = Muted, outlineVariant = Line, error = More,
            surfaceContainerLowest = Color.White, surfaceContainerLow = Cream, surfaceContainer = Cream,
            surfaceContainerHigh = Cream, surfaceContainerHighest = Line, inverseSurface = Navy, inverseOnSurface = Color.White, inversePrimary = Amber,
        ),
        typography = Typography(
            titleLarge = Type.screen, titleMedium = Type.heading, bodyLarge = Type.body, bodyMedium = Type.small, bodySmall = Type.caption,
            labelLarge = Type.smallMedium, labelMedium = Type.caption, labelSmall = Type.nav, headlineLarge = Type.title, headlineSmall = Type.screen,
        ),
    ) {
        // There is no Surface behind the scenes, so the default text colour is set here.
        CompositionLocalProvider(LocalContentColor provides Ink, content = content)
    }
}
