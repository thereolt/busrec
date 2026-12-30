package com.busrec.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class AudioDspTest {

    @Test
    fun gainReductionAttenuatesSignalAccurately() {
        val dsp = AudioDsp()
        dsp.snapGainTo(-12f)
        // 0 dBFS stereo constant test buffer (2048 stereo frames)
        val samples = FloatArray(4096) { 0.8f }
        val pcmOut = ByteArray(samples.size * 2)

        val meter = dsp.processBuffer(
            samples = samples,
            sampleCount = samples.size,
            channels = 2,
            sampleRate = 48000,
            targetGainDb = -12f,
            softLimiterEnabled = true,
            pcm16Out = pcmOut
        )

        // 0.8 * 10^(-12/20) ~= 0.8 * 0.2512 ~= 0.201 (-13.94 dBFS)
        assertTrue("Expected hold peak near -14 dB, got ${meter.holdLeftDb}", meter.holdLeftDb in -14.5f..-13.5f)
        assertFalse("Should not clip at -12 dB", meter.clipped)
        assertFalse("Limiter should not engage at -14 dBFS", meter.limiterActive)
    }

    @Test
    fun softLimiterPreventsHardClippingOnHotInput() {
        val dsp = AudioDsp()
        dsp.snapGainTo(6f) // +6 dB boost (~2x)
        val samples = FloatArray(2048) { 0.9f } // boosted -> 1.8x -> soft limited below 0.95
        val pcmOut = ByteArray(samples.size * 2)

        val meter = dsp.processBuffer(
            samples = samples,
            sampleCount = samples.size,
            channels = 2,
            sampleRate = 48000,
            targetGainDb = 6f,
            softLimiterEnabled = true,
            pcm16Out = pcmOut
        )

        assertTrue("Limiter should engage on hot signal", meter.limiterActive)
        assertTrue("Post-limiter samples must stay below 0.96", samples.all { abs(it) < 0.96f })
        assertFalse("Post-limiter output should not hard-clip", meter.clipped)
    }

    @Test
    fun wavHeaderHandlesTwoHourRecordingSize() {
        // 2 hours of 48 kHz 16-bit stereo = 1,382,400,000 bytes
        val twoHoursBytes = 48000L * 2L * 2L * 7200L
        val header = OutputTargetFactory.buildWavHeader(twoHoursBytes, 48000, 2, 16)
        assertEquals(44, header.size)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals('R'.code.toByte(), bb.get(0))
        assertEquals('W'.code.toByte(), bb.get(8))
        assertEquals((36L + twoHoursBytes).toInt(), bb.getInt(4))
        assertEquals(48000, bb.getInt(24))
        assertEquals(twoHoursBytes.toInt(), bb.getInt(40))
    }
}
