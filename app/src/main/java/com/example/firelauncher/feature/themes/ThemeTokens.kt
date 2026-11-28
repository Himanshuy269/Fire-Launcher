package com.example.firelauncher.feature.themes

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Design tokens matching Lite Home's Holo Ring and Liquid Glass themes,
 * using Orbitron and ShareTechMono (OFL) on API 28+.
 */
object FireThemeTokens {
    val DeepSpaceBg = Color(0xFF02040B)
    val PanelScrim = Color(0xE6050810)
    val TileSurface = Color(0xFF1C1C22)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xB3FFFFFF)

    // Holo Ring tokens
    val HoloCyan = Color(0xFF7FE3FF)
    val HoloCyanMuted = Color(0xC8A0E6FF)
    val HoloChipBg = Color(0x660A1E32)
    val HoloCardDark = Color(0xE6060A16)

    // Liquid Glass tokens
    val GlassFillTop = Color(0x3DFFFFFF)
    val GlassFillBottom = Color(0x14FFFFFF)
    val GlassBorder = Color(0x40FFFFFF)
    val GlassFocusedBorder = Color(0xCCFFFFFF)
    val GlassNeutral = Color(0xFF8C9BB8)

    private val typefaceCache = HashMap<String, FontFamily>()

    fun orbitron(context: Context, weight: Int): FontFamily =
        typefaceCache.getOrPut("orbitron_$weight") {
            val tf = runCatching {
                Typeface.Builder(context.assets, "fonts/Orbitron.ttf")
                    .setFontVariationSettings("'wght' $weight")
                    .build()
            }.getOrElse { Typeface.DEFAULT_BOLD }
            FontFamily(tf)
        }

    fun shareTechMono(context: Context): FontFamily =
        typefaceCache.getOrPut("share_tech_mono") {
            val tf = runCatching {
                Typeface.createFromAsset(context.assets, "fonts/ShareTechMono.ttf")
            }.getOrElse { Typeface.MONOSPACE }
            FontFamily(tf)
        }

    @Composable
    fun rememberOrbitron(weight: Int): FontFamily {
        val context = LocalContext.current
        return remember(weight) { orbitron(context, weight) }
    }

    @Composable
    fun rememberMono(): FontFamily {
        val context = LocalContext.current
        return remember { shareTechMono(context) }
    }

    val GlassClockStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Thin,
        fontSize = 112.sp,
        letterSpacing = (-2).sp,
        color = TextPrimary,
    )

    val GlassGreetingStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 3.3.sp,
        color = TextSecondary,
    )
}
