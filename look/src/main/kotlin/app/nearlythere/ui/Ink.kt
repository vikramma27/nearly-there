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
    val paper = Color(0xFFFFFBF0); val sand = Color(0xFFF3EBD6)
}

@OptIn(ExperimentalTextApi::class)
private fun anek(w: Int) = Font(R.font.anek_tamil, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(100f)))
/** One family drawn for Tamil and Latin together, so mixed lines sit well. */
val Anek = FontFamily(anek(400), anek(600), anek(750))
