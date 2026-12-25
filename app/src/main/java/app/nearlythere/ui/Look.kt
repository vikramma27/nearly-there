package app.nearlythere.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Three heights: the sheet, cards that lie on it, and wells pressed into it. No colour is left to the library, whose own lavender fits nowhere here.
private val light = lightColorScheme(
    primary = Ink.night, onPrimary = Ink.yellow, primaryContainer = Ink.yellow, onPrimaryContainer = Ink.night, secondary = Color(0xFF14724D), onSecondary = Color.White, secondaryContainer = Ink.well, onSecondaryContainer = Ink.night,
    background = Ink.mist, onBackground = Ink.night, surface = Ink.mist, onSurface = Ink.night, surfaceVariant = Ink.well, onSurfaceVariant = Color(0xFF4A476E), surfaceTint = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Ink.well,
    error = Color(0xFFB3261E), onError = Color.White, outline = Color(0xFF77748F), outlineVariant = Color(0xFFD9D6EE),
)
/** Also for the screens that are dark in every theme, because a map of the night city belongs to them. */
val night = darkColorScheme(
    primary = Ink.yellow, onPrimary = Ink.night, primaryContainer = Ink.yellow, onPrimaryContainer = Ink.night, secondary = Color(0xFF6FD6AA), onSecondary = Ink.night, secondaryContainer = Color(0xFF38347A), onSecondaryContainer = Color.White,
    background = Ink.night, onBackground = Color.White, surface = Color(0xFF1C1947), onSurface = Color.White, surfaceVariant = Color(0xFF38347A), onSurfaceVariant = Color(0xFFCFCDEB), surfaceTint = Color(0xFF29265F),
    surfaceContainerLowest = Color(0xFF29265F), surfaceContainerLow = Color(0xFF29265F), surfaceContainer = Color(0xFF29265F), surfaceContainerHigh = Color(0xFF29265F), surfaceContainerHighest = Color(0xFF38347A),
    error = Color(0xFFFFB4A8), onError = Color(0xFF5F0D05), outline = Color(0xFF9C99BF), outlineVariant = Color(0xFF423E85),
)
val ColorScheme.card get() = surfaceContainerLowest
val ColorScheme.dark get() = surface.luminance() < .5f

// Tamil letters go further up and down than Latin ones, so every line is given their height.
private fun style(size: Int, line: Int, weight: Int = 400) = TextStyle(fontFamily = Anek, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))
private fun wide(size: Int, line: Int) = TextStyle(fontFamily = AnekWide, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(800))
private val styles = Typography(
    displaySmall = wide(37, 46), headlineMedium = wide(27, 36), headlineSmall = wide(21, 29), titleLarge = style(22, 32, 600), titleMedium = style(18, 27, 750), titleSmall = style(16, 24, 600),
    bodyLarge = style(17, 27), bodyMedium = style(15, 24), bodySmall = style(14, 21), labelLarge = style(17, 25, 600), labelMedium = style(14, 21, 600), labelSmall = style(13, 20),
)

@Composable
fun Look(content: @Composable () -> Unit) = MaterialTheme(if (isSystemInDarkTheme()) night else light, typography = styles, content = content)
