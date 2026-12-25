package app.nearlythere.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.nearlythere.R

object Ink {
    val night = Color(0xFF17153B); val dusk = Color(0xFF26235A); val yellow = Color(0xFFFFC93C); val red = Color(0xFFE8452C); val green = Color(0xFF1F9D6B)
    val paper = Color(0xFFFFFBF0); val sand = Color(0xFFF3EBD6)
}

private val light = lightColorScheme(
    primary = Ink.night, onPrimary = Ink.yellow, secondary = Color(0xFF14724D), onSecondary = Color.White, background = Ink.paper, onBackground = Ink.night,
    surface = Ink.paper, onSurface = Ink.night, surfaceVariant = Ink.sand, onSurfaceVariant = Color(0xFF4A476E), error = Color(0xFFB3261E), onError = Color.White, outline = Color(0xFF77748F),
)
/** Also for the screens that are dark in every theme, because a map of the night city belongs to them. */
val night = darkColorScheme(
    primary = Ink.yellow, onPrimary = Ink.night, secondary = Color(0xFF6FD6AA), onSecondary = Ink.night, background = Ink.night, onBackground = Color.White,
    surface = Color(0xFF1F1C4C), onSurface = Color.White, surfaceVariant = Color(0xFF302C6B), onSurfaceVariant = Color(0xFFCFCDEB), error = Color(0xFFFFB4A8), onError = Color(0xFF5F0D05), outline = Color(0xFF9C99BF),
)

@OptIn(ExperimentalTextApi::class)
private fun anek(w: Int) = Font(R.font.anek_tamil, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(100f)))
/** One family drawn for Tamil and Latin together, so mixed lines sit well. */
val Anek = FontFamily(anek(400), anek(600), anek(750))

// Tamil letters go further up and down than Latin ones, so every line is given their height.
private fun style(size: Int, line: Int, weight: Int = 400) = TextStyle(fontFamily = Anek, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))
private val styles = Typography(
    displaySmall = style(40, 48, 750), headlineMedium = style(28, 38, 600), titleLarge = style(22, 32, 600), titleMedium = style(18, 27, 600), titleSmall = style(16, 24, 600),
    bodyLarge = style(17, 27), bodyMedium = style(15, 24), bodySmall = style(14, 21), labelLarge = style(17, 25, 600), labelMedium = style(14, 21), labelSmall = style(13, 20),
)

@Composable
fun Look(content: @Composable () -> Unit) = MaterialTheme(if (isSystemInDarkTheme()) night else light, typography = styles, content = content)
