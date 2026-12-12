package com.denemelab.preview

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Instance-scoped colors; photos and exports are not inverted. */
class LegacyTones(val palette:ProPalette) {
    val Ink=palette.ink
    val InkSoft=if(palette.dark)Color(0xFFDEDEE2) else Color(0xFF2C2C2C)
    val Body=palette.muted
    val Muted=palette.muted
    val Canvas=palette.background
    val Accent=palette.ink
    val Surface=palette.panel
    val Subtle=palette.raised
    val Border=palette.line
    val Track=if(palette.dark)Color(0xFF414147) else Color(0xFFDCDCDC)
    val Positive=palette.gain
    val Negative=palette.loss
    val Warning=palette.amber
    val PositiveTint=if(palette.dark)Color(0xFF173528) else Color(0xFFECFDF3)
    val NegativeTint=if(palette.dark)Color(0xFF3C1D29) else Color(0xFFFEF2F2)
    val WarningTint=if(palette.dark)Color(0xFF352A18) else Color(0xFFFFFBEB)
    val ChartRamp=if(palette.dark) listOf(Color(0xFFF3F3F5),Color(0xFFC4C4C9),Color(0xFF9999A0),Color(0xFF777780),Color(0xFF56565F)) else DlColors.ChartRamp
    val OnInk=palette.background
}
val LocalLegacyTones=staticCompositionLocalOf { LegacyTones(ProPalette.of(ProAppearance.LIGHT)) }
