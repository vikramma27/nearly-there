package app.nearlythere.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.nearlythere.look.R

object Ink {
    val night = Color(0xFF17153B); val dusk = Color(0xFF26235A); val yellow = Color(0xFFFFC93C); val red = Color(0xFFE8452C); val green = Color(0xFF1F9D6B)
    /** The ground of the sheets by day: a haze of the night's own violet, so that white cards and the yellow stand out from it. */
    val mist = Color(0xFFF2F1FB); val well = Color(0xFFE6E4F6); val stop = Color(0xFFB92F1A)
}

@OptIn(ExperimentalTextApi::class)
private fun anek(w: Int) = Font(R.font.anek_tamil, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(100f)))
/** One family drawn for Tamil and Latin together, so mixed lines sit well. */
val Anek = FontFamily(anek(400), anek(600), anek(750))
/** The same letters, broad and heavy like those on a road sign: for places, minutes and the few big words. A file of its own, because
 * Android 8 leaves uneven gaps between the letters when it has to make this width itself. */
val AnekWide = FontFamily(Font(R.font.anek_wide, FontWeight(800)))
/** For names that are drawn on a map. */
val ANEK = R.font.anek_tamil
