package com.busrec.app.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Monitors available Android audio input sources in real time, prioritizing USB Audio
 * mixers/interfaces (TYPE_USB_HEADSET, TYPE_USB_DEVICE, TYPE_USB_ACCESSORY).
 */
class AudioDeviceMonitor(
    context: Context,
    private val onDevicesChanged: (List<AudioInputDevice>, usbJustConnected: AudioInputDevice?) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var registered = false
    private val knownUsbIds = mutableSetOf<Int>()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val all = queryInputDevices()
            val newlyAddedUsb = addedDevices
                .firstOrNull { it.isSource && isUsbAudioType(it.type) }
                ?.let { info -> all.firstOrNull { it.id == info.id } }
            knownUsbIds.clear()
            all.filter { it.isUsb }.forEach { knownUsbIds.add(it.id) }
            onDevicesChanged(all, newlyAddedUsb)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val all = queryInputDevices()
            knownUsbIds.clear()
            all.filter { it.isUsb }.forEach { knownUsbIds.add(it.id) }
            onDevicesChanged(all, null)
        }
    }

    fun start() {
        if (registered) return
        registered = true
        val initial = queryInputDevices()
        knownUsbIds.clear()
        initial.filter { it.isUsb }.forEach { knownUsbIds.add(it.id) }
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDevicesChanged(initial, initial.firstOrNull { it.isUsb })
    }

    fun stop() {
        if (!registered) return
        registered = false
        try {
            audioManager.unregisterAudioDeviceCallback(callback)
        } catch (_: Exception) {
        }
    }

    fun findAudioDeviceInfo(id: Int): AudioDeviceInfo? {
        return audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.id == id }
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

        // Deduplicate by type+name if phone exposes multiple built-in mic aliases, keeping USB first
        val seenBuiltInMic = mutableSetOf<String>()
        val deduped = mutableListOf<AudioInputDevice>()
        for (dev in mapped.sortedWith(compareByDescending<AudioInputDevice> { it.isUsb }.thenBy { devicePriority(it.type) })) {
            if (dev.type == AudioDeviceInfo.TYPE_BUILTIN_MIC) {
                val key = "builtin_${dev.displayName}"
                if (!seenBuiltInMic.add(key)) continue
            }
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

        private fun isUsefulInputType(type: Int): Boolean {
            return isUsbAudioType(type) ||
                type == AudioDeviceInfo.TYPE_BUILTIN_MIC ||
                type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }

        private fun devicePriority(type: Int): Int = when (type) {
            AudioDeviceInfo.TYPE_USB_DEVICE -> 0
            AudioDeviceInfo.TYPE_USB_HEADSET -> 1
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> 2
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> 3
            AudioDeviceInfo.TYPE_LINE_ANALOG -> 4
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> 5
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> 6
            else -> 10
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
    }
}
