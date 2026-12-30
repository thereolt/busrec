package com.busrec.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.busrec.app.audio.AudioRecorderEngine
import com.busrec.app.audio.formatGain
import com.busrec.app.ui.theme.BusRecColors
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Precision Input Gain Reducer module (-36.0 dB to +6.0 dB) with:
 * - Smooth custom studio fader with unity (0 dB) tactile detent
 * - Fine -1 dB / +1 dB nudge buttons
 * - Instant one-tap attenuation presets (0, -6, -12, -18, -24 dB)
 * - Soft Limiter (-0.5 dB clip guard) and Pre-gain meter marker switches
 */
@Composable
fun GainReducerModule(
    gainDb: Float,
    softLimiterEnabled: Boolean,
    onGainChange: (Float) -> Unit,
    onNudgeGain: (Float) -> Unit,
    onSoftLimiterChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(BusRecColors.ConsoleDeck)
            .border(1.dp, BusRecColors.HairlineBevel, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Header row: label + fine -/+ controls flanking tabular gain readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Gain trim",
                color = BusRecColors.SecondaryInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                NudgeButton(
                    icon = Icons.Rounded.Remove,
                    contentDesc = "Reduce gain 1 dB",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNudgeGain(-1f)
                    }
                )

                val valueColor = when {
                    gainDb < -0.05f -> BusRecColors.TrimCobalt
                    gainDb > 0.05f -> BusRecColors.HeadroomAmber
                    else -> BusRecColors.BrushedInk
                }
                Text(
                    text = formatGain(gainDb),
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        color = valueColor,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.width(74.dp)
                )

                NudgeButton(
                    icon = Icons.Rounded.Add,
                    contentDesc = "Increase gain 1 dB",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNudgeGain(1f)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Tactile Studio Fader Rail
        StudioGainFader(
            gainDb = gainDb,
            minDb = AudioRecorderEngine.MIN_GAIN_DB,
            maxDb = AudioRecorderEngine.MAX_GAIN_DB,
            onGainChange = onGainChange,
            onUnityCrossed = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        // One-tap attenuation presets
        val presets = listOf(0f, -6f, -12f, -18f, -24f)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEach { preset ->
                val selected = abs(gainDb - preset) < 0.25f
                val label = if (preset == 0f) "0 dB" else "${preset.toInt()} dB"
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) BusRecColors.TrimCobaltDim else BusRecColors.DeckRaised
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) BusRecColors.TrimCobalt else BusRecColors.HairlineBevel,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onGainChange(preset)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = TextStyle(
                            color = if (selected) BusRecColors.TrimCobalt else BusRecColors.SecondaryInk,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(thickness = 1.dp, color = BusRecColors.HairlineSubtle)
        Spacer(modifier = Modifier.height(4.dp))

        // Soft limiter row separated by hairline divider (no nested box)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onSoftLimiterChange(!softLimiterEnabled) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Soft limiter (−0.5 dB ceiling)",
                color = if (softLimiterEnabled) BusRecColors.BrushedInk else BusRecColors.MutedGraphite,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Switch(
                checked = softLimiterEnabled,
                onCheckedChange = onSoftLimiterChange,
                modifier = Modifier.scale(0.80f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = BusRecColors.ObsidianChassis,
                    checkedTrackColor = BusRecColors.TrimCobalt,
                    uncheckedThumbColor = BusRecColors.MutedGraphite,
                    uncheckedTrackColor = BusRecColors.DeckRaised,
                    uncheckedBorderColor = BusRecColors.HairlineBevel
                )
            )
        }
    }
}

@Composable
private fun NudgeButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    onClick: () -> Unit
) {
    // 44dp accessible hit target wrapping a crisp 32dp hardware button
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(BusRecColors.DeckRaised)
                .border(1.dp, BusRecColors.HairlineBevel, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = BusRecColors.BrushedInk,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun StudioGainFader(
    gainDb: Float,
    minDb: Float,
    maxDb: Float,
    onGainChange: (Float) -> Unit,
    onUnityCrossed: () -> Unit
) {
    val currentGain by rememberUpdatedState(gainDb)
    val currentCallback by rememberUpdatedState(onGainChange)
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var lastSnappedUnity by remember { mutableFloatStateOf(gainDb) }

    fun positionToDb(xPx: Float, widthPx: Float): Float {
        val pad = 14f
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        val frac = ((xPx - pad) / usable).coerceIn(0f, 1f)
        val raw = minDb + frac * (maxDb - minDb)
        // Soft magnetic snap to 0.0 dB within +/- 0.7 dB
        return if (abs(raw) < 0.7f) 0f else round(raw * 2f) / 2f
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(minDb, maxDb) {
                    detectTapGestures { offset ->
                        val next = positionToDb(offset.x, trackWidthPx)
                        if (next == 0f && lastSnappedUnity != 0f) onUnityCrossed()
                        lastSnappedUnity = next
                        currentCallback(next)
                    }
                }
                .pointerInput(minDb, maxDb) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val next = positionToDb(change.position.x, trackWidthPx)
                        if (next == 0f && lastSnappedUnity != 0f) onUnityCrossed()
                        lastSnappedUnity = next
                        currentCallback(next)
                    }
                }
        ) {
            val pad = 14.dp.toPx()
            val usableW = (size.width - pad * 2f).coerceAtLeast(1f)
            val centerY = size.height / 2f
            val trackH = 8.dp.toPx()

            fun dbToX(db: Float): Float {
                val f = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
                return pad + f * usableW
            }

            // Recessed groove rail
            drawRoundRect(
                color = BusRecColors.MeterWell,
                topLeft = Offset(pad, centerY - trackH / 2f),
                size = Size(usableW, trackH),
                cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
            )

            // Calibrated scale ticks above/below rail
            val unityX = dbToX(0f)
            val thumbX = dbToX(currentGain)

            val majorTicks = listOf(-36f, -24f, -18f, -12f, -6f, 0f, 6f)
            majorTicks.forEach { t ->
                val tx = dbToX(t)
                val isUnity = t == 0f
                drawLine(
                    color = if (isUnity) BusRecColors.BrushedInk.copy(alpha = 0.7f) else BusRecColors.HairlineBevel,
                    start = Offset(tx, centerY - trackH / 2f - (if (isUnity) 6.dp.toPx() else 3.dp.toPx())),
                    end = Offset(tx, centerY + trackH / 2f + (if (isUnity) 6.dp.toPx() else 3.dp.toPx())),
                    strokeWidth = if (isUnity) 1.5.dp.toPx() else 1.dp.toPx()
                )
            }

            // Active fill extending from unity (0 dB) to current handle
            val fillLeft = minOf(unityX, thumbX)
            val fillWidth = abs(thumbX - unityX)
            if (fillWidth > 1f) {
                val fillColor = if (currentGain < 0f) BusRecColors.TrimCobalt else BusRecColors.HeadroomAmber
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(fillLeft, centerY - trackH / 2f),
                    size = Size(fillWidth, trackH),
                    cornerRadius = CornerRadius(trackH / 2f, trackH / 2f)
                )
            }

            // Machined studio fader cap
            val capW = 24.dp.toPx()
            val capH = 26.dp.toPx()
            drawRoundRect(
                color = BusRecColors.BrushedInk,
                topLeft = Offset(thumbX - capW / 2f, centerY - capH / 2f),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
            )
            // Center grip notch on fader cap
            val notchColor = when {
                currentGain < -0.05f -> BusRecColors.TrimCobalt
                currentGain > 0.05f -> BusRecColors.HeadroomAmber
                else -> BusRecColors.ObsidianChassis
            }
            drawLine(
                color = notchColor,
                start = Offset(thumbX, centerY - 6.dp.toPx()),
                end = Offset(thumbX, centerY + 6.dp.toPx()),
                strokeWidth = 2.5.dp.toPx()
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(14.dp)
        ) {
            val totalW = constraints.maxWidth.toFloat()
            val scaleLabels = listOf(-36f to "-36", -24f to "-24", -12f to "-12", 0f to "0 dB", 6f to "+6")
            scaleLabels.forEach { (db, text) ->
                val norm = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
                val alignFrac = when (db) {
                    minDb -> 0f
                    maxDb -> 1f
                    else -> 0.5f
                }
                val approxPx = text.length * 6.5f * (totalW / 300f)
                val xPx = (norm * totalW - alignFrac * approxPx).coerceIn(0f, (totalW - approxPx).coerceAtLeast(0f))
                Text(
                    text = text,
                    color = if (db == 0f) BusRecColors.SecondaryInk else BusRecColors.MutedGraphite,
                    fontSize = 10.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    modifier = Modifier.offset { IntOffset(xPx.roundToInt(), 0) }
                )
            }
        }
    }
}
