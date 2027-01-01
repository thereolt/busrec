package com.busrec.app.ui

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.busrec.app.audio.AudioInputDevice
import com.busrec.app.audio.AudioOutputDevice
import com.busrec.app.audio.MaxDurationOption
import com.busrec.app.audio.MeterData
import com.busrec.app.audio.PlaybackState
import com.busrec.app.audio.RecorderMode
import com.busrec.app.audio.RecorderState
import com.busrec.app.audio.RecordingFormat
import com.busrec.app.audio.RecordingItem
import com.busrec.app.audio.formatDurationHms
import com.busrec.app.audio.formatDurationWithTenths
import com.busrec.app.audio.formatFileSize
import com.busrec.app.ui.components.FormatSettingsSheet
import com.busrec.app.ui.components.GainReducerModule
import com.busrec.app.ui.components.InputSourceSheet
import com.busrec.app.ui.components.MonitorOutputSheet
import com.busrec.app.ui.components.RecordingsLibrarySheet
import com.busrec.app.ui.components.StereoMeterBridge
import com.busrec.app.ui.theme.BusRecColors

@Composable
fun RecorderScreen(
    state: RecorderState,
    meter: MeterData,
    recordings: List<RecordingItem>,
    playback: PlaybackState,
    onRequestPermission: () -> Unit,
    onSelectDevice: (AudioInputDevice) -> Unit,
    onAutoSwitchUsbChange: (Boolean) -> Unit,
    onToggleMonitorOutput: (Boolean) -> Unit,
    onSelectOutputDevice: (AudioOutputDevice) -> Unit,
    onMonitorVolumeChange: (Float) -> Unit,
    onGainChange: (Float) -> Unit,
    onNudgeGain: (Float) -> Unit,
    onSoftLimiterChange: (Boolean) -> Unit,
    onSelectFormat: (RecordingFormat) -> Unit,
    onSelectMaxDuration: (MaxDurationOption) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onResetClip: () -> Unit,
    onStartRecording: () -> Unit,
    onTogglePause: () -> Unit,
    onStopRecording: () -> Unit,
    onDismissNotice: () -> Unit,
    onTogglePlay: (RecordingItem) -> Unit,
    onSeek: (Long) -> Unit,
    onShare: (RecordingItem) -> Unit,
    onRename: (RecordingItem, String) -> Unit,
    onDelete: (RecordingItem) -> Unit
) {
    var showSourceSheet by remember { mutableStateOf(false) }
    var showMonitorOutputSheet by remember { mutableStateOf(false) }
    var showFormatSheet by remember { mutableStateOf(false) }
    var showLibrarySheet by remember { mutableStateOf(false) }

    val haptics = LocalHapticFeedback.current
    val isRecordingOrPaused = state.mode == RecorderMode.RECORDING || state.mode == RecorderMode.PAUSED
    val isActivelyRecording = state.mode == RecorderMode.RECORDING

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BusRecColors.ObsidianChassis)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Top hardware header bar
            TopConsoleBar(
                state = state,
                recordingCount = recordings.size,
                onOpenSources = { showSourceSheet = true },
                onOpenFormat = { showFormatSheet = true },
                onOpenLibrary = { showLibrarySheet = true }
            )

            // 2. Hero timecode + session readout
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Live state badge above timecode
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val dotColor = when (state.mode) {
                        RecorderMode.RECORDING -> BusRecColors.ClipCrimson
                        RecorderMode.PAUSED -> BusRecColors.HeadroomAmber
                        RecorderMode.MONITORING -> BusRecColors.SignalEmerald
                        RecorderMode.IDLE -> BusRecColors.MutedGraphite
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    val modeLabel = when (state.mode) {
                        RecorderMode.RECORDING -> "Recording"
                        RecorderMode.PAUSED -> "Paused"
                        RecorderMode.MONITORING -> "Live monitor"
                        RecorderMode.IDLE -> "Standby"
                    }
                    Text(
                        text = modeLabel,
                        color = if (isActivelyRecording) BusRecColors.ClipCrimson else BusRecColors.SecondaryInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = formatDurationWithTenths(state.elapsedMs),
                    style = TextStyle(
                        color = if (isRecordingOrPaused) BusRecColors.BrushedInk else BusRecColors.BrushedInk.copy(alpha = 0.88f),
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1.2).sp,
                        fontFeatureSettings = "tnum"
                    )
                )

                val chLabel = if (state.channelCount >= 2) "Stereo" else "Mono"
                val rateLabel = if (state.sampleRate % 1000 == 0) "${state.sampleRate / 1000} kHz" else "${state.sampleRate} Hz"
                val subLine = if (isRecordingOrPaused) {
                    val sizeText = formatFileSize(state.bytesWritten)
                    val remText = if (state.maxDuration != MaxDurationOption.UNLIMITED) {
                        val rem = (state.maxDuration.durationMs - state.elapsedMs).coerceAtLeast(0L)
                        " · ${formatDurationHms(rem)} left"
                    } else ""
                    "$rateLabel $chLabel · $sizeText$remText"
                } else {
                    "$rateLabel $chLabel · ${state.audioSourceLabel}"
                }

                Text(
                    text = subLine,
                    style = TextStyle(
                        color = BusRecColors.MutedGraphite,
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum"
                    )
                )

                if (isRecordingOrPaused && state.maxDuration != MaxDurationOption.UNLIMITED) {
                    Spacer(modifier = Modifier.height(8.dp))
                    val progress = (state.elapsedMs.toFloat() / state.maxDuration.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = if (progress > 0.9f) BusRecColors.HeadroomAmber else BusRecColors.ClipCrimson,
                        trackColor = BusRecColors.HairlineBevel
                    )
                }
            }

            // Optional permission or notice banner
            if (!state.hasMicPermission) {
                PermissionCard(onRequestPermission = onRequestPermission)
            } else {
                val bannerText = state.errorMessage ?: state.statusNotice
                val isErr = state.errorMessage != null
                AnimatedVisibility(visible = bannerText != null) {
                    if (bannerText != null) {
                        NoticeBanner(
                            message = bannerText,
                            isError = isErr,
                            onDismiss = onDismissNotice
                        )
                    }
                }
            }

            // 3. Hero Module: Stereo Volume Monitor + Waveform Bridge + Monitor Out
            StereoMeterBridge(
                meter = meter,
                isUsbSource = state.selectedDevice?.isUsb == true,
                gainDb = state.gainDb,
                monitorOutputEnabled = state.monitorOutputEnabled,
                selectedOutputDevice = state.selectedOutputDevice,
                onToggleMonitorOutput = { enabled ->
                    // If toggling on when only Phone Speaker is available with Phone Mic, open picker first to prevent accidental feedback
                    val onlySpeakerWithMic = enabled &&
                        state.selectedDevice?.isUsb != true &&
                        state.selectedOutputDevice?.kind == com.busrec.app.audio.AudioOutputKind.SPEAKER
                    if (onlySpeakerWithMic) {
                        showMonitorOutputSheet = true
                    } else {
                        onToggleMonitorOutput(enabled)
                    }
                },
                onOpenMonitorOutputPicker = { showMonitorOutputSheet = true },
                onResetClip = onResetClip
            )

            // 4. Precision Gain Reducer Module
            GainReducerModule(
                gainDb = state.gainDb,
                softLimiterEnabled = state.softLimiterEnabled,
                onGainChange = onGainChange,
                onNudgeGain = onNudgeGain,
                onSoftLimiterChange = onSoftLimiterChange
            )

            // 5. Tactile Transport Deck (single primary action; Pause appears only while recording)
            TransportDeck(
                mode = state.mode,
                hasPermission = state.hasMicPermission,
                onRecordOrStop = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (isRecordingOrPaused) onStopRecording() else onStartRecording()
                },
                onTogglePause = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTogglePause()
                }
            )
        }
    }

    if (showSourceSheet) {
        InputSourceSheet(
            state = state,
            onSelectDevice = onSelectDevice,
            onAutoSwitchUsbChange = onAutoSwitchUsbChange,
            onDismiss = { showSourceSheet = false }
        )
    }

    if (showMonitorOutputSheet) {
        MonitorOutputSheet(
            state = state,
            onToggleMonitorOutput = onToggleMonitorOutput,
            onSelectOutputDevice = onSelectOutputDevice,
            onMonitorVolumeChange = onMonitorVolumeChange,
            onDismiss = { showMonitorOutputSheet = false }
        )
    }

    if (showFormatSheet) {
        FormatSettingsSheet(
            state = state,
            isRecording = isRecordingOrPaused,
            onSelectFormat = onSelectFormat,
            onSelectMaxDuration = onSelectMaxDuration,
            onKeepScreenOnChange = onKeepScreenOnChange,
            onDismiss = { showFormatSheet = false }
        )
    }

    if (showLibrarySheet) {
        RecordingsLibrarySheet(
            recordings = recordings,
            playback = playback,
            onTogglePlay = onTogglePlay,
            onSeek = onSeek,
            onShare = onShare,
            onRename = onRename,
            onDelete = onDelete,
            onDismiss = { showLibrarySheet = false }
        )
    }
}

@Composable
private fun TopConsoleBar(
    state: RecorderState,
    recordingCount: Int,
    onOpenSources: () -> Unit,
    onOpenFormat: () -> Unit,
    onOpenLibrary: () -> Unit
) {
    val activeDevice = state.selectedDevice
    val isUsb = activeDevice?.isUsb == true
    val sourceTitle = activeDevice?.displayName ?: "No input"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Active input source selector pill
        Row(
            modifier = Modifier
                .weight(1f)
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isUsb) BusRecColors.UsbTeal.copy(alpha = 0.12f) else BusRecColors.ConsoleDeck)
                .border(
                    1.dp,
                    if (isUsb) BusRecColors.UsbTeal.copy(alpha = 0.5f) else BusRecColors.HairlineBevel,
                    RoundedCornerShape(12.dp)
                )
                .clickable(onClick = onOpenSources)
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isUsb) Icons.Rounded.Usb else Icons.Rounded.Mic,
                contentDescription = null,
                tint = if (isUsb) BusRecColors.UsbTeal else BusRecColors.SecondaryInk,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(7.dp))
            Text(
                text = sourceTitle,
                color = if (isUsb) BusRecColors.UsbTeal else BusRecColors.BrushedInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Choose audio source",
                tint = BusRecColors.MutedGraphite,
                modifier = Modifier.size(18.dp)
            )
        }

        // Format / Limit pill
        Box(
            modifier = Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BusRecColors.ConsoleDeck)
                .border(1.dp, BusRecColors.HairlineBevel, RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenFormat)
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${state.format.shortLabel} · ${state.maxDuration.label}",
                color = BusRecColors.SecondaryInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = "tnum")
            )
        }

        // Recordings folder button
        Row(
            modifier = Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(BusRecColors.ConsoleDeck)
                .border(1.dp, BusRecColors.HairlineBevel, RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenLibrary)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = "Recordings library",
                tint = BusRecColors.BrushedInk,
                modifier = Modifier.size(17.dp)
            )
            if (recordingCount > 0) {
                Text(
                    text = recordingCount.toString(),
                    color = BusRecColors.TrimCobalt,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(onRequestPermission: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BusRecColors.TrimCobaltDim)
            .border(1.dp, BusRecColors.TrimCobalt.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Allow audio access to monitor your USB mixer.",
            color = BusRecColors.BrushedInk,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(
                containerColor = BusRecColors.TrimCobalt,
                contentColor = BusRecColors.ObsidianChassis
            ),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text("Enable", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun NoticeBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val bg = if (isError) BusRecColors.ClipCrimsonDim else BusRecColors.DeckRaised
    val border = if (isError) BusRecColors.ClipCrimson.copy(alpha = 0.6f) else BusRecColors.HairlineBevel

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = message,
            color = BusRecColors.BrushedInk,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 6.dp)
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Dismiss",
                tint = BusRecColors.SecondaryInk,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun TransportDeck(
    mode: RecorderMode,
    hasPermission: Boolean,
    onRecordOrStop: () -> Unit,
    onTogglePause: () -> Unit
) {
    val context = LocalContext.current
    val animationsEnabled = remember(context) {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) > 0f
        } catch (_: Exception) {
            true
        }
    }

    val isActive = mode == RecorderMode.RECORDING || mode == RecorderMode.PAUSED
    val isPaused = mode == RecorderMode.PAUSED

    val innerSize by animateDpAsState(
        targetValue = if (isActive) 28.dp else 56.dp,
        animationSpec = tween(if (animationsEnabled) 220 else 0),
        label = "rec_shape_size"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isActive) 7.dp else 28.dp,
        animationSpec = tween(if (animationsEnabled) 220 else 0),
        label = "rec_shape_corner"
    )
    val ringColor by animateColorAsState(
        targetValue = if (isActive) BusRecColors.ClipCrimson else BusRecColors.BrushedInk.copy(alpha = 0.85f),
        animationSpec = tween(if (animationsEnabled) 220 else 0),
        label = "rec_ring"
    )

    val haloAlpha = if (animationsEnabled && mode == RecorderMode.RECORDING) {
        val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
        val animated by pulseTransition.animateFloat(
            initialValue = 0.12f,
            targetValue = 0.30f,
            animationSpec = infiniteRepeatable(
                animation = tween(950, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "rec_pulse_alpha"
        )
        animated
    } else if (mode == RecorderMode.RECORDING) {
        0.22f
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        contentAlignment = Alignment.Center
    ) {
        // Pause/Resume control anchored cleanly on left only while recording
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 24.dp)
            ) {
                TransportSideButton(
                    icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    label = if (isPaused) "Resume" else "Pause",
                    highlighted = isPaused,
                    onClick = onTogglePause
                )
            }
        }

        // Center tactile Record / Stop trigger (never shifts horizontally)
        Box(
            modifier = Modifier.size(86.dp),
            contentAlignment = Alignment.Center
        ) {
            if (haloAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .size(86.dp)
                        .clip(CircleShape)
                        .background(BusRecColors.ClipCrimson.copy(alpha = haloAlpha))
                )
            }

            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(BusRecColors.ConsoleDeck)
                    .border(2.5.dp, ringColor, CircleShape)
                    .clickable(enabled = hasPermission || isActive, onClick = onRecordOrStop),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(innerSize)
                        .clip(RoundedCornerShape(innerCorner))
                        .background(
                            if (hasPermission || isActive) BusRecColors.ClipCrimson
                            else BusRecColors.MutedGraphite
                        )
                )
            }
        }
    }
}

@Composable
private fun TransportSideButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (highlighted) BusRecColors.HeadroomAmber.copy(alpha = 0.16f) else BusRecColors.ConsoleDeck)
                .border(
                    1.dp,
                    if (highlighted) BusRecColors.HeadroomAmber else BusRecColors.HairlineBevel,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) BusRecColors.HeadroomAmber else BusRecColors.BrushedInk,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = if (highlighted) BusRecColors.HeadroomAmber else BusRecColors.MutedGraphite,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
