package com.realwar.app.ui.theme

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.realwar.app.R

/**
 * Bright Cobalt Tactical FPS Visual System.
 *
 * Vibrant royal-cobalt / cerulean sky-studio surfaces inspired by Light Wars AR & Overwatch 2 —
 * clean high-key value separation so weapons, buttons and typography pop effortlessly even outdoors.
 *
 * Display/headings/counters: upright Barlow Condensed Bold (tabular lining numerals).
 * UI labels / body: crisp system SansSerif (Roboto).
 */
object Rw {
    // ---- bright royal-cobalt tactical surfaces ----
    val Ink = Color(0xFF0E2B57)
    val Ink2 = Color(0xFF14386E)
    val Panel = Color(0xE6183F77)
    val PanelHigh = Color(0xFF215294)
    val PanelTop = Color(0xFF2C66B2)
    val Line = Color(0xFF4F8FD4)
    val LineSoft = Color(0xFF2F64A6)

    // ---- high-energy primary accent: vivid tactical orange ----
    val Signal = Color(0xFFFF6B19)
    val SignalDeep = Color(0xFFE05206)
    val SignalSoft = Color(0x38FF6B19)
    val Accent = Signal
    val OnAccent = Color(0xFF120B05)

    // ---- bright semantic accents ----
    val Blue = Color(0xFF2563EB)
    val BlueDeep = Color(0xFF1D4ED8)
    val Orange = Color(0xFFFF7A26)
    val Amber = Color(0xFFFFC845)
    val Cyan = Color(0xFF4CE8FF)
    val CyanSoft = Color(0x334CE8FF)
    val Success = Color(0xFF39D98A)
    val Danger = Color(0xFFFF5252)
    val Pink = Color(0xFFFF5E7E)

    // ---- crisp high-contrast text ----
    val Text = Color(0xFFFFFFFF)
    val TextSoft = Color(0xFFE0ECFF)
    val Muted = Color(0xFFA9C7EB)
    val Dim = Color(0xFF7CA3D1)

    // ---- teams / gameplay readability (AR only) ----
    val TeamAlpha = Color(0xFF4CE8FF)
    val TeamBravo = Color(0xFFFF7A26)
    val TeamAlphaSoft = Color(0x3D4CE8FF)
    val TeamBravoSoft = Color(0x3DFF7A26)
    val Black = Color(0xFF000000)

    // ---- legacy aliases kept for source compatibility ----
    val Void = Ink
    val Deep = Ink2
    val Steel = PanelTop
    val Glass = SignalSoft
    val Ice = Cyan
    val Gold = Amber
    val Violet = TextSoft
    val Magenta = Danger
    val Silver = TextSoft
}

/** Primary display font: upright Barlow Condensed Bold (DIN Condensed / Tungsten style). */
val Barlow: FontFamily = FontFamily(
    Font(R.font.barlow_condensed_bold, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.barlow_condensed_bold, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.barlow_condensed_bold, FontWeight.ExtraBold, FontStyle.Normal),
    Font(R.font.barlow_condensed_bolditalic, FontWeight.Bold, FontStyle.Italic),
)

/** Clean sans-serif UI / body voice (Roboto). */
val BodySans: FontFamily = FontFamily.SansSerif

/** Legacy aliases mapped to the unified 2-font system (no monospace clutter). */
val Rajdhani: FontFamily = Barlow
val Chakra: FontFamily = Barlow
val MonoJet: FontFamily = BodySans
val Mono: FontFamily = BodySans

val DisplayXL = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 54.sp, lineHeight = 50.sp, letterSpacing = 0.6.sp)
val DisplayL = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 32.sp, letterSpacing = 0.5.sp)
val TitleL = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 24.sp, letterSpacing = 0.5.sp)
val TitleM = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp)
val BodyM = TextStyle(fontFamily = BodySans, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
val BodyS = TextStyle(fontFamily = BodySans, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 17.5.sp)
val LabelCaps = TextStyle(fontFamily = BodySans, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 1.1.sp)
val LabelS = TextStyle(fontFamily = BodySans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 15.sp, letterSpacing = 0.2.sp)
val MonoM = TextStyle(fontFamily = BodySans, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, fontFeatureSettings = "tnum")
val MonoL = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 26.sp, letterSpacing = 0.4.sp, fontFeatureSettings = "tnum")

/** Compact uppercase UI labels (no monospace). */
val MonoTech: FontFamily = BodySans
val MicroTech = TextStyle(fontFamily = BodySans, fontWeight = FontWeight.SemiBold, fontSize = 9.5.sp, lineHeight = 12.sp, letterSpacing = 1.05.sp)
val MicroTechBold = TextStyle(fontFamily = BodySans, fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = 1.1.sp)

// Crisp uniform corner geometry (sharp angled tactical cuts, restrained).
val RwCut = CutCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = 10.dp, bottomStart = 0.dp)
val RwCutSmall = CutCornerShape(topStart = 0.dp, topEnd = 0.dp, bottomEnd = 5.dp, bottomStart = 0.dp)
val RwRound = RoundedCornerShape(3.dp)

private val RwColors = darkColorScheme(
    primary = Rw.Signal,
    onPrimary = Rw.OnAccent,
    secondary = Rw.PanelHigh,
    onSecondary = Rw.Text,
    background = Rw.Ink,
    onBackground = Rw.Text,
    surface = Rw.Panel,
    onSurface = Rw.Text,
    surfaceVariant = Rw.PanelHigh,
    onSurfaceVariant = Rw.TextSoft,
    outline = Rw.Line,
    error = Rw.Danger,
)

@Composable
fun RealWarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RwColors,
        typography = Typography(
            displayLarge = DisplayXL,
            displayMedium = DisplayL,
            titleLarge = TitleL,
            titleMedium = TitleM,
            bodyLarge = BodyM,
            bodyMedium = BodyS,
            labelLarge = LabelS,
            labelSmall = LabelCaps,
        ),
        content = content,
    )
}
