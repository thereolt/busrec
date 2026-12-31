package com.busrec.app.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Monitors available Android audio input and output devices in real time:
 * - Inputs prioritize USB digital-out mixers/interfaces
 * - Outputs prioritize Bluetooth headphones/headsets and wired headsets for live monitoring
 */
class AudioDeviceMonitor(
    context: Context,
    private val onInputsChanged: (List<AudioInputDevice>, usbJustConnected: AudioInputDevice?) -> Unit,
    private val onOutputsChanged: (List<AudioOutputDevice>, newlyConnectedHeadphone: AudioOutputDevice?) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var registered = false

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val allInputs = queryInputDevices()
            val newlyAddedUsb = addedDevices
                .firstOrNull { it.isSource && isUsbAudioType(it.type) }
                ?.let { info -> allInputs.firstOrNull { it.id == info.id } }
            onInputsChanged(allInputs, newlyAddedUsb)

            val allOutputs = queryOutputDevices()
            val newlyAddedHeadphone = addedDevices
                .firstOrNull { it.isSink && isPreferredMonitorOutputType(it.type) }
                ?.let { info -> allOutputs.firstOrNull { it.id == info.id } }
            onOutputsChanged(allOutputs, newlyAddedHeadphone)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            onInputsChanged(queryInputDevices(), null)
            onOutputsChanged(queryOutputDevices(), null)
        }
    }

    fun start() {
        if (registered) return
        registered = true
        val initialInputs = queryInputDevices()
        val initialOutputs = queryOutputDevices()
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onInputsChanged(initialInputs, initialInputs.firstOrNull { it.isUsb })
        onOutputsChanged(initialOutputs, initialOutputs.firstOrNull { it.isHeadphoneOrBluetooth })
    }

    fun stop() {
        if (!registered) return
        registered = false
        try {
            audioManager.unregisterAudioDeviceCallback(callback)
        } catch (_: Exception) {
        }
    }

    fun findInputDeviceInfo(id: Int): AudioDeviceInfo? {
        return audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == id }
    }

    fun findOutputDeviceInfo(id: Int): AudioDeviceInfo? {
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }
    }

    fun queryInputDevices(): List<AudioInputDevice> {
        val rawDevices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val filtered = rawDevices.filter { isUsefulInputType(it.type) }

        val mapped = filtered.map { info ->
            val isUsb = isUsbAudioType(info.type)
            val rawName = info.productName?.toString()?.trim().orEmpty()
            val cleanName = formatDeviceName(rawName, info.type, isUsb)
            val rates = info.sampleRates?.toList()?.filter { it > 0 }?.sorted() ?: emptyList()
            val maxCh = info.channelCounts?.maxOrNull() ?: if (isUsb) 2 else 1
            AudioInputDevice(
                id = info.id,
                displayName = cleanName,
                rawName = rawName,
                type = info.type,
                isUsb = isUsb,
                supportedSampleRates = rates,
                maxChannels = maxCh
            )
        }

        val seenBuiltInMic = mutableSetOf<String>()
        val deduped = mutableListOf<AudioInputDevice>()
        for (dev in mapped.sortedWith(compareByDescending<AudioInputDevice> { it.isUsb }.thenBy { inputPriority(it.type) })) {
            if (dev.type == AudioDeviceInfo.TYPE_BUILTIN_MIC) {
                val key = "builtin_${dev.displayName}"
                if (!seenBuiltInMic.add(key)) continue
            }
            deduped.add(dev)
        }
        return deduped
    }

    fun queryOutputDevices(): List<AudioOutputDevice> {
        val rawOutputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val filtered = rawOutputs.filter { isUsefulOutputType(it.type) }

        val mapped = filtered.map { info ->
            val rawName = info.productName?.toString()?.trim().orEmpty()
            val kind = outputKindFor(info.type)
            val cleanName = formatOutputName(rawName, info.type, kind)
            AudioOutputDevice(
                id = info.id,
                displayName = cleanName,
                rawName = rawName,
                type = info.type,
                kind = kind
            )
        }

        val seenKey = mutableSetOf<String>()
        val deduped = mutableListOf<AudioOutputDevice>()
        for (dev in mapped.sortedBy { outputPriority(it.type) }) {
            val key = "${dev.kind}_${dev.displayName}"
            if (!seenKey.add(key)) continue
            deduped.add(dev)
        }
        return deduped
    }

    companion object {
        fun isUsbAudioType(type: Int): Boolean {
            return type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }

        fun isBluetoothOutputType(type: Int): Boolean {
            if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                ) return true
            }
            return false
        }

        private fun isPreferredMonitorOutputType(type: Int): Boolean {
            return isBluetoothOutputType(type) ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        }

        private fun isUsefulInputType(type: Int): Boolean {
            return isUsbAudioType(type) ||
                type == AudioDeviceInfo.TYPE_BUILTIN_MIC ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }

        private fun isUsefulOutputType(type: Int): Boolean {
            return isBluetoothOutputType(type) ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                isUsbAudioType(type) ||
                type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }

        private fun outputKindFor(type: Int): AudioOutputKind = when {
            isBluetoothOutputType(type) -> AudioOutputKind.BLUETOOTH
            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                type == AudioDeviceInfo.TYPE_LINE_DIGITAL -> AudioOutputKind.WIRED
            isUsbAudioType(type) -> AudioOutputKind.USB
            else -> AudioOutputKind.SPEAKER
        }

        private fun inputPriority(type: Int): Int = when (type) {
            AudioDeviceInfo.TYPE_USB_DEVICE -> 0
            AudioDeviceInfo.TYPE_USB_HEADSET -> 1
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> 2
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> 3
            AudioDeviceInfo.TYPE_LINE_ANALOG -> 4
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> 5
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> 6
            else -> 10
        }

        private fun outputPriority(type: Int): Int {
            if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return 0
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (type == AudioDeviceInfo.TYPE_BLE_HEADSET) return 1
                if (type == AudioDeviceInfo.TYPE_BLE_SPEAKER) return 2
            }
            return when (type) {
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 3
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> 4
                AudioDeviceInfo.TYPE_LINE_ANALOG -> 5
                AudioDeviceInfo.TYPE_LINE_DIGITAL -> 6
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 7
                AudioDeviceInfo.TYPE_USB_HEADSET -> 8
                AudioDeviceInfo.TYPE_USB_DEVICE -> 9
                else -> 12
            }
        }

        fun formatDeviceName(rawName: String, type: Int, isUsb: Boolean): String {
            if (isUsb) {
                val cleaned = rawName
                    .removePrefix("USB-Audio - ")
                    .removePrefix("USB-Audio-")
                    .trim()
                return if (cleaned.isNotEmpty()) cleaned else "USB Audio Mixer"
            }
            return when (type) {
                AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Phone Mic"
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset Mic"
                AudioDeviceInfo.TYPE_LINE_ANALOG -> "Analog Line-In"
                AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital Line-In"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> if (rawName.isNotEmpty()) rawName else "Bluetooth Mic"
                else -> rawName.ifEmpty { "Audio Input" }
            }
        }

        fun formatOutputName(rawName: String, type: Int, kind: AudioOutputKind): String {
            return when (kind) {
                AudioOutputKind.BLUETOOTH -> rawName.ifEmpty { "Bluetooth Audio" }
                AudioOutputKind.WIRED -> when (type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired Headphones"
                    AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset"
                    AudioDeviceInfo.TYPE_LINE_ANALOG -> "Analog Line-Out"
                    AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital Line-Out"
                    else -> rawName.ifEmpty { "Wired Audio" }
                }
                AudioOutputKind.USB -> {
                    val cleaned = rawName
                        .removePrefix("USB-Audio - ")
                        .removePrefix("USB-Audio-")
                        .trim()
                    if (cleaned.isNotEmpty()) "$cleaned (USB Out)" else "USB Audio Out"
                }
                AudioOutputKind.SPEAKER -> "Phone Speaker"
            }
        }
    }
}
