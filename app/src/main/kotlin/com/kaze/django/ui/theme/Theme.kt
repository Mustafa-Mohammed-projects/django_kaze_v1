package com.kaze.django.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colors Material 3 has no role for: server states and syntax highlighting. */
@Immutable
data class CodeColors(
    val running: Color,
    val busy: Color,
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val decorator: Color,
    val tag: Color,
    val template: Color,
    val key: Color,
)

private val LightCode = CodeColors(
    running = Color(0xFF0A7A4B), busy = Color(0xFF9A5B00),
    keyword = Color(0xFF8B1FA9), string = Color(0xFF0B6E4F), comment = Color(0xFF65736D),
    number = Color(0xFF8A4B00), decorator = Color(0xFF8A6100), tag = Color(0xFF1257A8),
    template = Color(0xFFA3265E), key = Color(0xFF0B5F8A),
)

private val DarkCode = CodeColors(
    running = Color(0xFF44D39A), busy = Color(0xFFFFBF5E),
    keyword = Color(0xFFD19BF0), string = Color(0xFF8FDCA8), comment = Color(0xFF7F918A),
    number = Color(0xFFF2B27A), decorator = Color(0xFFE8CF6A), tag = Color(0xFF82B7FF),
    template = Color(0xFFFF93BC), key = Color(0xFF7FD0F0),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0C6B48), onPrimary = Color.White,
    primaryContainer = Color(0xFFC5EFDA), onPrimaryContainer = Color(0xFF002115),
    secondary = Color(0xFF45655A), secondaryContainer = Color(0xFFD5E8DF), onSecondaryContainer = Color(0xFF0E2019),
    background = Color(0xFFF6F8F7), onBackground = Color(0xFF111614),
    surface = Color(0xFFF6F8F7), onSurface = Color(0xFF111614),
    surfaceVariant = Color(0xFFE3EAE6), onSurfaceVariant = Color(0xFF3C4843),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFECF1EE), surfaceContainerHigh = Color(0xFFE5EBE8),
    surfaceContainerHighest = Color(0xFFDFE6E2),
    outline = Color(0xFF6C7A73), outlineVariant = Color(0xFFCDD7D2),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF44D39A), onPrimary = Color(0xFF00391F),
    primaryContainer = Color(0xFF0C4B33), onPrimaryContainer = Color(0xFFC5EFDA),
    secondary = Color(0xFFACCCBF), secondaryContainer = Color(0xFF2E4A40), onSecondaryContainer = Color(0xFFD5E8DF),
    background = Color(0xFF0E1311), onBackground = Color(0xFFE2EAE6),
    surface = Color(0xFF0E1311), onSurface = Color(0xFFE2EAE6),
    surfaceVariant = Color(0xFF26302C), onSurfaceVariant = Color(0xFFB4C2BB),
    surfaceContainerLowest = Color(0xFF090D0B), surfaceContainerLow = Color(0xFF151B18),
    surfaceContainer = Color(0xFF19201D), surfaceContainerHigh = Color(0xFF212A26),
    surfaceContainerHighest = Color(0xFF2B3531),
    outline = Color(0xFF7F918A), outlineVariant = Color(0xFF303B36),
    error = Color(0xFFFFB4AB),
)

val LocalCodeColors = staticCompositionLocalOf { DarkCode }

/** Code is always left-to-right, even inside the Arabic interface. */
val CodeTextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    lineHeight = 20.sp,
    textDirection = TextDirection.Ltr,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

@Composable
fun KazeTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalCodeColors provides if (dark) DarkCode else LightCode) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            shapes = Shapes(
                small = RoundedCornerShape(6.dp),
                medium = RoundedCornerShape(10.dp),
                large = RoundedCornerShape(14.dp),
            ),
            content = content,
        )
    }
}
