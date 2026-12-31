package com.busrec.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.busrec.app.audio.AudioOutputDevice
import com.busrec.app.audio.AudioOutputKind
import com.busrec.app.audio.MeterData
import com.busrec.app.ui.theme.BusRecColors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hardware-inspired calibrated stereo bargraph meter bridge + live scrolling waveform trace.
 * Shows post-gain RMS + peak + falling peak-hold marker, optional pre-gain raw USB input ghost tick,
 * soft-limiter engagement badge, and tap-to-clear Clip latch.
 */
@Composable
fun StereoMeterBridge(
    meter: MeterData,
    isUsbSource: Boolean,
    gainDb: Float,
    monitorOutputEnabled: Boolean,
    selectedOutputDevice: AudioOutputDevice?,
    onToggleMonitorOutput: (Boolean) -> Unit,
    onOpenMonitorOutputPicker: () -> Unit,
    onResetClip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(BusRecColors.ConsoleDeck)
            .border(1.dp, BusRecColors.HairlineBevel, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // Header row: title + active-only alert badges (quiet when nominal)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (meter.isStereo) "Stereo monitor" else "Input monitor",
                color = BusRecColors.SecondaryInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (meter.limiterActive) {
                    StatusPill(
                        label = "Limiter",
                        bg = BusRecColors.HeadroomAmber.copy(alpha = 0.18f),
                        fg = BusRecColors.HeadroomAmber,
                        border = BusRecColors.HeadroomAmber.copy(alpha = 0.45f)
                    )
                }

                if (meter.preClipped && !meter.clipped) {
                    StatusPill(
                        label = if (isUsbSource) "Mixer hot · Reset" else "Input hot · Reset",
                        bg = BusRecColors.HeadroomAmber.copy(alpha = 0.16f),
                        fg = BusRecColors.HeadroomAmber,
                        border = BusRecColors.HeadroomAmber.copy(alpha = 0.45f),
                        onClick = onResetClip
                    )
                }

                if (meter.clipped) {
                    StatusPill(
                        label = "Clip · Reset",
                        bg = BusRecColors.ClipCrimson,
                        fg = Color.White,
                        border = BusRecColors.ClipCrimson,
                        onClick = onResetClip
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Channel L
        MeterBarRow(
            channelLabel = if (meter.isStereo) "L" else "M",
            rmsDb = meter.rmsLeftDb,
            peakDb = meter.peakLeftDb,
            holdDb = meter.holdLeftDb,
            prePeakDb = meter.prePeakLeftDb,
            showPreMarker = kotlin.math.abs(gainDb) >= 0.5f
        )

        if (meter.isStereo) {
            Spacer(modifier = Modifier.height(7.dp))
            MeterBarRow(
                channelLabel = "R",
                rmsDb = meter.rmsRightDb,
                peakDb = meter.peakRightDb,
                holdDb = meter.holdRightDb,
                prePeakDb = meter.prePeakRightDb,
                showPreMarker = kotlin.math.abs(gainDb) >= 0.5f
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Calibrated dBFS scale ticks mathematically aligned with meter bar track
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 48.dp)
                .height(14.dp)
        ) {
            val totalW = constraints.maxWidth.toFloat()
            val tickValues = listOf(-60f, -48f, -36f, -24f, -12f, -6f, 0f)
            tickValues.forEach { db ->
                val norm = dbToNorm(db)
                val label = if (db == 0f) "0" else db.toInt().toString()
                val alignFrac = when (db) {
                    -60f -> 0f
                    0f -> 1f
                    else -> 0.5f
                }
                val approxLabelPx = (label.length * 6.5f) * (totalW / 300f)
                val xPx = (norm * totalW - alignFrac * approxLabelPx).coerceIn(0f, (totalW - approxLabelPx).coerceAtLeast(0f))
                Text(
                    text = label,
                    style = TextStyle(
                        color = if (db == 0f) BusRecColors.ClipCrimson.copy(alpha = 0.9f) else BusRecColors.MutedGraphite,
                        fontSize = 10.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    modifier = Modifier.offset { IntOffset(xPx.roundToInt(), 0) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Live scrolling waveform strip
        LiveWaveformStrip(
            waveform = meter.waveform,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = BusRecColors.HairlineSubtle)
        Spacer(modifier = Modifier.height(4.dp))

        // Monitor out route + switch (no nested box)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val outIcon = when (selectedOutputDevice?.kind) {
                AudioOutputKind.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                AudioOutputKind.WIRED -> Icons.Rounded.Headphones
                AudioOutputKind.USB -> Icons.Rounded.Usb
                AudioOutputKind.SPEAKER -> Icons.Rounded.VolumeUp
                null -> Icons.Rounded.Headphones
            }
            val targetLabel = selectedOutputDevice?.displayName ?: "Choose output"

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenMonitorOutputPicker)
                    .padding(vertical = 6.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = outIcon,
                    contentDescription = null,
                    tint = if (monitorOutputEnabled) BusRecColors.TrimCobalt else BusRecColors.SecondaryInk,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Monitor out",
                        color = if (monitorOutputEnabled) BusRecColors.BrushedInk else BusRecColors.SecondaryInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (monitorOutputEnabled) targetLabel else "$targetLabel · Off",
                        color = if (monitorOutputEnabled) BusRecColors.TrimCobalt else BusRecColors.MutedGraphite,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowRight,
                    contentDescription = "Choose monitor speaker or headset",
                    tint = BusRecColors.MutedGraphite,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }

            Switch(
                checked = monitorOutputEnabled,
                onCheckedChange = onToggleMonitorOutput,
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
private fun StatusPill(
    label: String,
    bg: Color,
    fg: Color,
    border: Color,
    onClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(6.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun MeterBarRow(
    channelLabel: String,
    rmsDb: Float,
    peakDb: Float,
    holdDb: Float,
    prePeakDb: Float,
    showPreMarker: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = channelLabel,
            color = BusRecColors.SecondaryInk,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))

        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(16.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(BusRecColors.MeterWell)
        ) {
            val w = size.width
            val h = size.height
            val segments = 36
            val gapPx = 2.dp.toPx()
            val segW = (w - gapPx * (segments - 1)) / segments

            val rmsNorm = dbToNorm(rmsDb)
            val peakNorm = dbToNorm(peakDb)
            val holdNorm = dbToNorm(holdDb)
            val preNorm = dbToNorm(prePeakDb)

            for (i in 0 until segments) {
                val segStartNorm = i.toFloat() / segments
                val segMidDb = MeterData.MIN_DB + ((i + 0.5f) / segments) * (0f - MeterData.MIN_DB)
                val zoneColor = when {
                    segMidDb >= -3f -> BusRecColors.ClipCrimson
                    segMidDb >= -12f -> BusRecColors.HeadroomAmber
                    else -> BusRecColors.SignalEmerald
                }

                val activeColor = when {
                    segStartNorm < rmsNorm -> zoneColor
                    segStartNorm < peakNorm -> zoneColor.copy(alpha = 0.58f)
                    else -> zoneColor.copy(alpha = 0.11f)
                }

                val left = i * (segW + gapPx)
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(left, 1.dp.toPx()),
                    size = Size(segW, h - 2.dp.toPx()),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                )
            }

            // Peak-hold bright needle
            if (holdNorm > 0.02f) {
                val hx = (holdNorm * w).coerceIn(2f, w - 2f)
                val holdColor = when {
                    holdDb >= -3f -> BusRecColors.ClipCrimson
                    holdDb >= -12f -> BusRecColors.HeadroomAmber
                    else -> BusRecColors.BrushedInk
                }
                drawLine(
                    color = holdColor,
                    start = Offset(hx, 0f),
                    end = Offset(hx, h),
                    strokeWidth = 2.dp.toPx()
                )
            }

            // Pre-gain raw USB input ghost indicator (thin cobalt triangle/tick along top)
            if (showPreMarker && preNorm > 0.03f) {
                val px = (preNorm * w).coerceIn(2f, w - 2f)
                drawLine(
                    color = BusRecColors.TrimCobalt.copy(alpha = 0.85f),
                    start = Offset(px, 0f),
                    end = Offset(px, h * 0.42f),
                    strokeWidth = 2.dp.toPx()
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        val readoutText = if (holdDb <= MeterData.MIN_DB + 0.5f) {
            "-\u221E"
        } else {
            String.format("%.1f", holdDb)
        }
        val readoutColor = when {
            holdDb >= -3f -> BusRecColors.ClipCrimson
            holdDb >= -12f -> BusRecColors.HeadroomAmber
            holdDb <= MeterData.MIN_DB + 0.5f -> BusRecColors.MutedGraphite
            else -> BusRecColors.BrushedInk
        }

        Text(
            text = readoutText,
            style = TextStyle(
                color = readoutColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = "tnum"
            ),
            modifier = Modifier.width(40.dp)
        )
    }
}

@Composable
private fun LiveWaveformStrip(
    waveform: FloatArray,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(BusRecColors.MeterWell)
    ) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        // Subtle center reference line
        drawLine(
            color = BusRecColors.HairlineBevel.copy(alpha = 0.65f),
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = 1.dp.toPx()
        )

        val count = waveform.size
        if (count == 0) return@Canvas
        val slotW = w / count
        val barW = max(1.5.dp.toPx(), slotW * 0.56f)

        for (i in 0 until count) {
            val amp = waveform[i].coerceIn(0f, 1f)
            val halfH = max(1.dp.toPx(), amp * (h * 0.44f))
            val x = i * slotW + (slotW - barW) / 2f
            val ageAlpha = 0.34f + 0.66f * (i.toFloat() / count)
            val color = when {
                amp >= 0.95f -> BusRecColors.ClipCrimson
                amp >= 0.80f -> BusRecColors.HeadroomAmber.copy(alpha = ageAlpha)
                else -> BusRecColors.SignalEmerald.copy(alpha = ageAlpha * 0.82f)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, midY - halfH),
                size = Size(barW, halfH * 2f),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

private fun dbToNorm(db: Float): Float {
    return ((db - MeterData.MIN_DB) / (0f - MeterData.MIN_DB)).coerceIn(0f, 1f)
}
