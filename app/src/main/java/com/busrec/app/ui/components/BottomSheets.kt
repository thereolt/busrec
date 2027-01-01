package com.busrec.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.busrec.app.audio.AudioInputDevice
import com.busrec.app.audio.AudioOutputDevice
import com.busrec.app.audio.AudioOutputKind
import com.busrec.app.audio.MaxDurationOption
import com.busrec.app.audio.PlaybackState
import com.busrec.app.audio.RecorderState
import com.busrec.app.audio.RecordingFormat
import com.busrec.app.audio.RecordingItem
import com.busrec.app.audio.formatDurationHms
import com.busrec.app.audio.formatFileSize
import com.busrec.app.ui.theme.BusRecColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputSourceSheet(
    state: RecorderState,
    onSelectDevice: (AudioInputDevice) -> Unit,
    onAutoSwitchUsbChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BusRecColors.ConsoleDeck,
        contentColor = BusRecColors.BrushedInk
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Audio input source",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = BusRecColors.BrushedInk
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Captures unprocessed digital audio when supported by your mixer.",
                fontSize = 12.sp,
                color = BusRecColors.MutedGraphite
            )

            Spacer(modifier = Modifier.height(14.dp))

            val hasUsb = state.availableDevices.any { it.isUsb }
            if (!hasUsb) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BusRecColors.TrimCobaltDim.copy(alpha = 0.65f))
                        .border(1.dp, BusRecColors.TrimCobalt.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Usb,
                            contentDescription = null,
                            tint = BusRecColors.TrimCobalt,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "No USB mixer detected right now. Plug in your mixer via USB-C / OTG and BusRec will switch to it automatically.",
                            fontSize = 12.sp,
                            color = BusRecColors.BrushedInk
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            state.availableDevices.forEach { device ->
                val isSelected = state.selectedDevice?.id == device.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) BusRecColors.DeckRaised else BusRecColors.MeterWell)
                        .border(
                            1.dp,
                            if (isSelected) BusRecColors.TrimCobalt else BusRecColors.HairlineSubtle,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            onSelectDevice(device)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (device.isUsb) BusRecColors.UsbTeal.copy(alpha = 0.16f)
                                else BusRecColors.DeckRaised
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (device.isUsb) Icons.Rounded.Usb else Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = if (device.isUsb) BusRecColors.UsbTeal else BusRecColors.SecondaryInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.displayName,
                            color = BusRecColors.BrushedInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        val specs = buildString {
                            append(if (device.isUsb) "USB digital audio" else "Built-in / analog")
                            if (device.maxChannels >= 2) append(" · Stereo")
                            if (device.supportedSampleRates.isNotEmpty()) {
                                val topRate = device.supportedSampleRates.maxOrNull() ?: 48000
                                append(" · ${topRate / 1000} kHz")
                            }
                        }
                        Text(
                            text = specs,
                            color = BusRecColors.MutedGraphite,
                            fontSize = 11.sp
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = BusRecColors.TrimCobalt,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(BusRecColors.MeterWell)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-select USB mixer",
                        color = BusRecColors.BrushedInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Switch automatically when plugged in",
                        color = BusRecColors.MutedGraphite,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = state.autoSwitchUsb,
                    onCheckedChange = onAutoSwitchUsbChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BusRecColors.ObsidianChassis,
                        checkedTrackColor = BusRecColors.TrimCobalt
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonitorOutputSheet(
    state: RecorderState,
    onToggleMonitorOutput: (Boolean) -> Unit,
    onSelectOutputDevice: (AudioOutputDevice) -> Unit,
    onMonitorVolumeChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isPhoneMicActive = state.selectedDevice?.isUsb != true
    val selectedSpeakerWithMic = isPhoneMicActive && state.selectedOutputDevice?.kind == AudioOutputKind.SPEAKER
    val hasBluetoothOutput = state.availableOutputDevices.any { it.kind == AudioOutputKind.BLUETOOTH }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BusRecColors.ConsoleDeck,
        contentColor = BusRecColors.BrushedInk
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Monitor output",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BusRecColors.BrushedInk
                    )
                    Text(
                        text = "Send live post-gain audio to headphones or a speaker.",
                        fontSize = 12.sp,
                        color = BusRecColors.MutedGraphite
                    )
                }
                Switch(
                    checked = state.monitorOutputEnabled,
                    onCheckedChange = onToggleMonitorOutput,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BusRecColors.ObsidianChassis,
                        checkedTrackColor = BusRecColors.TrimCobalt
                    )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Monitor headphone volume (independent of recorded file level)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Monitor volume",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = BusRecColors.SecondaryInk
                )
                Text(
                    text = "${(state.monitorVolume * 100).toInt()}%",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BusRecColors.BrushedInk,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
            Slider(
                value = state.monitorVolume,
                onValueChange = onMonitorVolumeChange,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = BusRecColors.TrimCobalt,
                    activeTrackColor = BusRecColors.TrimCobalt,
                    inactiveTrackColor = BusRecColors.HairlineBevel
                ),
                modifier = Modifier.height(30.dp)
            )
            Text(
                text = "Affects monitoring playback only; does not change recorded volume.",
                fontSize = 11.sp,
                color = BusRecColors.MutedGraphite
            )

            if (selectedSpeakerWithMic) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(BusRecColors.HeadroomAmber.copy(alpha = 0.14f))
                        .border(1.dp, BusRecColors.HeadroomAmber.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = "Phone Speaker with Phone Mic can cause acoustic feedback. Use Bluetooth/wired headphones or plug in your USB mixer.",
                        fontSize = 12.sp,
                        color = BusRecColors.HeadroomAmber
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Output device",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = BusRecColors.SecondaryInk
            )
            Spacer(modifier = Modifier.height(6.dp))

            state.availableOutputDevices.forEach { device ->
                val isSelected = state.selectedOutputDevice?.id == device.id
                val icon = when (device.kind) {
                    AudioOutputKind.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                    AudioOutputKind.WIRED -> Icons.Rounded.Headphones
                    AudioOutputKind.USB -> Icons.Rounded.Usb
                    AudioOutputKind.SPEAKER -> Icons.Rounded.VolumeUp
                }
                val subtitle = when (device.kind) {
                    AudioOutputKind.BLUETOOTH -> "Bluetooth stereo audio"
                    AudioOutputKind.WIRED -> "Wired headphones / line-out"
                    AudioOutputKind.USB -> "USB audio output"
                    AudioOutputKind.SPEAKER -> "Built-in phone speaker"
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) BusRecColors.DeckRaised else BusRecColors.MeterWell)
                        .border(
                            1.dp,
                            if (isSelected) BusRecColors.TrimCobalt else BusRecColors.HairlineSubtle,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectOutputDevice(device) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (device.kind == AudioOutputKind.BLUETOOTH) {
                                    BusRecColors.TrimCobalt.copy(alpha = 0.16f)
                                } else {
                                    BusRecColors.DeckRaised
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (device.kind == AudioOutputKind.BLUETOOTH) BusRecColors.TrimCobalt else BusRecColors.SecondaryInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device.displayName,
                            color = BusRecColors.BrushedInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = subtitle,
                            color = BusRecColors.MutedGraphite,
                            fontSize = 11.sp
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = BusRecColors.TrimCobalt,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (hasBluetoothOutput) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Bluetooth monitoring has ~150–250 ms wireless delay; your recorded file is unaffected.",
                    fontSize = 11.sp,
                    color = BusRecColors.MutedGraphite
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatSettingsSheet(
    state: RecorderState,
    isRecording: Boolean,
    onSelectFormat: (RecordingFormat) -> Unit,
    onSelectMaxDuration: (MaxDurationOption) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BusRecColors.ConsoleDeck,
        contentColor = BusRecColors.BrushedInk
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Recording settings",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = BusRecColors.BrushedInk
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Files are saved directly to Music/BusRec so any app can open them.",
                fontSize = 12.sp,
                color = BusRecColors.MutedGraphite
            )

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "File format",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = BusRecColors.SecondaryInk
            )
            Spacer(modifier = Modifier.height(6.dp))

            RecordingFormat.entries.forEach { fmt ->
                val selected = state.format == fmt
                val twoHrGb = (fmt.approxMbPerHourStereo48k * 2) / 1024.0
                val twoHrLabel = if (twoHrGb >= 1.0) String.format("%.2f GB / 2h", twoHrGb)
                else "${fmt.approxMbPerHourStereo48k * 2} MB / 2h"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) BusRecColors.DeckRaised else BusRecColors.MeterWell)
                        .border(
                            1.dp,
                            if (selected) BusRecColors.TrimCobalt else BusRecColors.HairlineSubtle,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable(enabled = !isRecording) { onSelectFormat(fmt) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = fmt.title,
                            color = if (isRecording && !selected) BusRecColors.MutedGraphite else BusRecColors.BrushedInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${fmt.subtitle} ($twoHrLabel)",
                            color = BusRecColors.MutedGraphite,
                            fontSize = 11.sp
                        )
                    }
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = BusRecColors.TrimCobalt,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Auto-stop session limit",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = BusRecColors.SecondaryInk
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MaxDurationOption.entries.forEach { option ->
                    val selected = state.maxDuration == option
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) BusRecColors.TrimCobaltDim else BusRecColors.MeterWell)
                            .border(
                                1.dp,
                                if (selected) BusRecColors.TrimCobalt else BusRecColors.HairlineBevel,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectMaxDuration(option) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = option.label,
                            color = if (selected) BusRecColors.TrimCobalt else BusRecColors.SecondaryInk,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(BusRecColors.MeterWell)
                    .clickable { onKeepScreenOnChange(!state.keepScreenOn) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Keep screen on",
                        color = BusRecColors.BrushedInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Stay awake while BusRec is open",
                        color = BusRecColors.MutedGraphite,
                        fontSize = 11.sp
                    )
                }
                Switch(
                    checked = state.keepScreenOn,
                    onCheckedChange = onKeepScreenOnChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BusRecColors.ObsidianChassis,
                        checkedTrackColor = BusRecColors.TrimCobalt
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val freeStr = formatFileSize(state.freeStorageBytes)
            val bytesPerHour = state.format.approxMbPerHourStereo48k * 1024L * 1024L
            val estHours = if (bytesPerHour > 0) (state.freeStorageBytes.toDouble() / bytesPerHour) else 0.0
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(BusRecColors.MeterWell)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = String.format(
                        "Available storage: %s · fits ~%.1f hrs of %s",
                        freeStr,
                        estHours,
                        state.format.shortLabel
                    ),
                    color = BusRecColors.SecondaryInk,
                    fontSize = 12.sp,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingsLibrarySheet(
    recordings: List<RecordingItem>,
    playback: PlaybackState,
    onTogglePlay: (RecordingItem) -> Unit,
    onSeek: (Long) -> Unit,
    onShare: (RecordingItem) -> Unit,
    onRename: (RecordingItem, String) -> Unit,
    onDelete: (RecordingItem) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var renameTarget by remember { mutableStateOf<RecordingItem?>(null) }
    var deleteTarget by remember { mutableStateOf<RecordingItem?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BusRecColors.ConsoleDeck,
        contentColor = BusRecColors.BrushedInk
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Recordings",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BusRecColors.BrushedInk
                    )
                    Text(
                        text = "Saved in Music/BusRec",
                        fontSize = 12.sp,
                        color = BusRecColors.MutedGraphite
                    )
                }
                Text(
                    text = "${recordings.size} ${if (recordings.size == 1) "file" else "files"}",
                    fontSize = 12.sp,
                    color = BusRecColors.SecondaryInk,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (recordings.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BusRecColors.MeterWell),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = BusRecColors.MutedGraphite,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No recordings yet",
                            color = BusRecColors.SecondaryInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Dial in your gain trim and press Record.",
                            color = BusRecColors.MutedGraphite,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recordings, key = { "${it.uri}" }) { item ->
                        val isActive = playback.playingUri == item.uri
                        val isPlaying = isActive && playback.isPlaying
                        val dateText = remember(item.dateAddedMs) {
                            SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date(item.dateAddedMs))
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isActive) BusRecColors.DeckRaised else BusRecColors.MeterWell)
                                .border(
                                    1.dp,
                                    if (isActive) BusRecColors.TrimCobalt.copy(alpha = 0.6f) else BusRecColors.HairlineSubtle,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isPlaying) BusRecColors.TrimCobalt else BusRecColors.ConsoleDeck
                                        )
                                        .border(1.dp, BusRecColors.HairlineBevel, CircleShape)
                                        .clickable { onTogglePlay(item) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = if (isPlaying) BusRecColors.ObsidianChassis else BusRecColors.BrushedInk,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(10.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        color = BusRecColors.BrushedInk,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatDurationHms(item.durationMs)} · ${formatFileSize(item.sizeBytes)} · ${item.formatLabel} · $dateText",
                                        color = BusRecColors.MutedGraphite,
                                        fontSize = 11.sp,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }

                                IconButton(
                                    onClick = { onShare(item) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share",
                                        tint = BusRecColors.SecondaryInk,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { renameTarget = item },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Rename",
                                        tint = BusRecColors.SecondaryInk,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { deleteTarget = item },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = BusRecColors.ClipCrimson.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (isActive && playback.durationMs > 0L) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Slider(
                                    value = playback.positionMs.toFloat().coerceIn(0f, playback.durationMs.toFloat()),
                                    onValueChange = { onSeek(it.toLong()) },
                                    valueRange = 0f..playback.durationMs.toFloat().coerceAtLeast(1f),
                                    colors = SliderDefaults.colors(
                                        thumbColor = BusRecColors.TrimCobalt,
                                        activeTrackColor = BusRecColors.TrimCobalt,
                                        inactiveTrackColor = BusRecColors.HairlineBevel
                                    ),
                                    modifier = Modifier.height(24.dp)
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = formatDurationHms(playback.positionMs),
                                        color = BusRecColors.SecondaryInk,
                                        fontSize = 10.sp,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                    Text(
                                        text = formatDurationHms(playback.durationMs),
                                        color = BusRecColors.MutedGraphite,
                                        fontSize = 10.sp,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var text by remember(target) { mutableStateOf(target.displayName.substringBeforeLast('.')) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = BusRecColors.DeckRaised,
            title = { Text("Rename recording", color = BusRecColors.BrushedInk) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("File name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRename(target, text)
                    renameTarget = null
                }) { Text("Save", color = BusRecColors.TrimCobalt) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel", color = BusRecColors.SecondaryInk)
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = BusRecColors.DeckRaised,
            title = { Text("Delete recording?", color = BusRecColors.BrushedInk) },
            text = {
                Text(
                    text = "Remove ${target.displayName} permanently from Music/BusRec?",
                    color = BusRecColors.SecondaryInk
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target)
                    deleteTarget = null
                }) { Text("Delete", color = BusRecColors.ClipCrimson) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = BusRecColors.SecondaryInk)
                }
            }
        )
    }
}
