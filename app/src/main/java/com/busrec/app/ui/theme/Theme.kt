package com.busrec.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object BusRecColors {
    val ObsidianChassis = Color(0xFF0E1013)
    val ConsoleDeck = Color(0xFF16191F)
    val DeckRaised = Color(0xFF1E222B)
    val MeterWell = Color(0xFF0A0C0F)
    val HairlineBevel = Color(0xFF282D36)
    val HairlineSubtle = Color(0xFF1F242C)

    val BrushedInk = Color(0xFFEEF1F4)
    val SecondaryInk = Color(0xFFB4BDCB)
    val MutedGraphite = Color(0xFF8C96A6)

    val SignalEmerald = Color(0xFF2FD17A)
    val HeadroomAmber = Color(0xFFF5B731)
    val ClipCrimson = Color(0xFFEF4444)
    val ClipCrimsonDim = Color(0xFF47181B)

    val TrimCobalt = Color(0xFF4DA3FF)
    val TrimCobaltDim = Color(0xFF182A3E)
    val UsbTeal = Color(0xFF2BD4A6)
}

private val BusRecColorScheme = darkColorScheme(
    primary = BusRecColors.TrimCobalt,
    onPrimary = Color(0xFF071320),
    secondary = BusRecColors.SignalEmerald,
    onSecondary = Color(0xFF051A0E),
    error = BusRecColors.ClipCrimson,
    onError = Color.White,
    background = BusRecColors.ObsidianChassis,
    onBackground = BusRecColors.BrushedInk,
    surface = BusRecColors.ConsoleDeck,
    onSurface = BusRecColors.BrushedInk,
    surfaceVariant = BusRecColors.DeckRaised,
    onSurfaceVariant = BusRecColors.SecondaryInk,
    outline = BusRecColors.HairlineBevel
)

private val BusRecTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.0).sp,
        fontFeatureSettings = "tnum"
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun BusRecTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BusRecColorScheme,
        typography = BusRecTypography,
        content = content
    )
}
