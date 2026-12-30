package com.busrec.app.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time stereo/mono DSP engine:
 * - Smooth ramped digital gain trim (-36 dB .. +6 dB) with zero zipper clicks
 * - Optional brickwall soft-knee limiter (-2 dBFS knee -> -0.5 dBFS ceiling)
 * - Accurate pre-gain and post-gain Peak + RMS metering in dBFS
 * - Peak hold ballistics and clip latch state
 * - TPDF-dithered float -> PCM16 conversion for clean 16-bit recording
 */
class AudioDsp {
    private var currentLinearGain: Float = 1.0f
    private var holdLeftDb: Float = MeterData.MIN_DB
    private var holdRightDb: Float = MeterData.MIN_DB
    private var holdLeftFrames: Int = 0
    private var holdRightFrames: Int = 0
    private var smoothRmsLeftDb: Float = MeterData.MIN_DB
    private var smoothRmsRightDb: Float = MeterData.MIN_DB
    private var smoothPeakLeftDb: Float = MeterData.MIN_DB
    private var smoothPeakRightDb: Float = MeterData.MIN_DB

    @Volatile
    private var clippedLatch: Boolean = false

    @Volatile
    private var preClippedLatch: Boolean = false

    private var ditherSeed: Int = 0x13579BDF

    // Circular waveform buffer (newest at end when copied)
    private val waveformRing = FloatArray(MeterData.WAVEFORM_POINTS)
    private var waveformCursor = 0
    private var waveSampleAccum = 0
    private var wavePeakAccum = 0f

    fun resetMeters() {
        holdLeftDb = MeterData.MIN_DB
        holdRightDb = MeterData.MIN_DB
        holdLeftFrames = 0
        holdRightFrames = 0
        smoothRmsLeftDb = MeterData.MIN_DB
        smoothRmsRightDb = MeterData.MIN_DB
        smoothPeakLeftDb = MeterData.MIN_DB
        smoothPeakRightDb = MeterData.MIN_DB
        clippedLatch = false
        preClippedLatch = false
        waveformRing.fill(0f)
        waveformCursor = 0
        waveSampleAccum = 0
        wavePeakAccum = 0f
    }

    fun clearClipLatch() {
        clippedLatch = false
        preClippedLatch = false
    }

    fun snapGainTo(gainDb: Float) {
        currentLinearGain = dbToLinear(gainDb)
    }

    /**
     * Processes [sampleCount] interleaved float samples in-place, writes PCM16 little-endian bytes
     * into [pcm16Out] if non-null, and returns an updated [MeterData] snapshot.
     */
    fun processBuffer(
        samples: FloatArray,
        sampleCount: Int,
        channels: Int,
        sampleRate: Int,
        targetGainDb: Float,
        softLimiterEnabled: Boolean,
        pcm16Out: ByteArray?
    ): MeterData {
        val targetGain = dbToLinear(targetGainDb)
        val isStereo = channels >= 2
        val frames = if (isStereo) sampleCount / 2 else sampleCount

        var prePeakL = 0f
        var prePeakR = 0f
        var postPeakL = 0f
        var postPeakR = 0f
        var sumSqL = 0.0
        var sumSqR = 0.0
        var limiterTriggered = false

        // Soft limiter parameters:
        // Knee starts at -2.0 dBFS (~0.7943f), asymptotic ceiling at -0.5 dBFS (~0.944f)
        val limThresh = 0.7943f
        val limHeadroom = 0.1497f // 0.944 - 0.7943

        var outIdx = 0
        // ~25 points per second for smooth scrolling waveform
        val samplesPerWavePoint = max(256, sampleRate / 25)

        if (isStereo) {
            var i = 0
            while (i + 1 < sampleCount) {
                // Smooth gain per stereo frame (~5 ms time constant at 48kHz)
                currentLinearGain += (targetGain - currentLinearGain) * 0.004f

                val rawL = samples[i]
                val rawR = samples[i + 1]
                val absRawL = abs(rawL)
                val absRawR = abs(rawR)
                if (absRawL > prePeakL) prePeakL = absRawL
                if (absRawR > prePeakR) prePeakR = absRawR

                var procL = rawL * currentLinearGain
                var procR = rawR * currentLinearGain

                if (softLimiterEnabled) {
                    val absL = abs(procL)
                    if (absL > limThresh) {
                        limiterTriggered = true
                        val shaped = limThresh + limHeadroom * tanh(((absL - limThresh) / limHeadroom).toDouble()).toFloat()
                        procL = if (procL >= 0f) shaped else -shaped
                    }
                    val absR = abs(procR)
                    if (absR > limThresh) {
                        limiterTriggered = true
                        val shaped = limThresh + limHeadroom * tanh(((absR - limThresh) / limHeadroom).toDouble()).toFloat()
                        procR = if (procR >= 0f) shaped else -shaped
                    }
                }

                val clampedL = procL.coerceIn(-1.0f, 1.0f)
                val clampedR = procR.coerceIn(-1.0f, 1.0f)
                samples[i] = clampedL
                samples[i + 1] = clampedR

                val absPostL = abs(clampedL)
                val absPostR = abs(clampedR)
                if (absPostL > postPeakL) postPeakL = absPostL
                if (absPostR > postPeakR) postPeakR = absPostR

                sumSqL += (clampedL * clampedL).toDouble()
                sumSqR += (clampedR * clampedR).toDouble()

                val monoPeak = max(absPostL, absPostR)
                if (monoPeak > wavePeakAccum) wavePeakAccum = monoPeak
                waveSampleAccum++
                if (waveSampleAccum >= samplesPerWavePoint) {
                    pushWaveformPoint(wavePeakAccum)
                    waveSampleAccum = 0
                    wavePeakAccum = 0f
                }

                if (pcm16Out != null) {
                    val sL = floatToPcm16Dithered(clampedL)
                    val sR = floatToPcm16Dithered(clampedR)
                    pcm16Out[outIdx++] = (sL and 0xFF).toByte()
                    pcm16Out[outIdx++] = ((sL shr 8) and 0xFF).toByte()
                    pcm16Out[outIdx++] = (sR and 0xFF).toByte()
                    pcm16Out[outIdx++] = ((sR shr 8) and 0xFF).toByte()
                }
                i += 2
            }
        } else {
            var i = 0
            while (i < sampleCount) {
                currentLinearGain += (targetGain - currentLinearGain) * 0.004f

                val raw = samples[i]
                val absRaw = abs(raw)
                if (absRaw > prePeakL) prePeakL = absRaw

                var proc = raw * currentLinearGain
                if (softLimiterEnabled) {
                    val absP = abs(proc)
                    if (absP > limThresh) {
                        limiterTriggered = true
                        val shaped = limThresh + limHeadroom * tanh(((absP - limThresh) / limHeadroom).toDouble()).toFloat()
                        proc = if (proc >= 0f) shaped else -shaped
                    }
                }

                val clamped = proc.coerceIn(-1.0f, 1.0f)
                samples[i] = clamped

                val absPost = abs(clamped)
                if (absPost > postPeakL) postPeakL = absPost
                sumSqL += (clamped * clamped).toDouble()

                if (absPost > wavePeakAccum) wavePeakAccum = absPost
                waveSampleAccum++
                if (waveSampleAccum >= samplesPerWavePoint) {
                    pushWaveformPoint(wavePeakAccum)
                    waveSampleAccum = 0
                    wavePeakAccum = 0f
                }

                if (pcm16Out != null) {
                    val s = floatToPcm16Dithered(clamped)
                    pcm16Out[outIdx++] = (s and 0xFF).toByte()
                    pcm16Out[outIdx++] = ((s shr 8) and 0xFF).toByte()
                }
                i++
            }
            prePeakR = prePeakL
            postPeakR = postPeakL
            sumSqR = sumSqL
        }

        val frameCountD = max(1, frames).toDouble()
        val rmsL = sqrt(sumSqL / frameCountD).toFloat()
        val rmsR = sqrt(sumSqR / frameCountD).toFloat()

        val rawRmsLDb = linearToDb(rmsL)
        val rawRmsRDb = linearToDb(rmsR)
        val rawPeakLDb = linearToDb(postPeakL)
        val rawPeakRDb = linearToDb(postPeakR)
        val prePeakLDb = linearToDb(prePeakL)
        val prePeakRDb = linearToDb(prePeakR)

        // Fast attack, smooth ballistic falloff for crisp readable meters
        smoothRmsLeftDb = smoothMeter(smoothRmsLeftDb, rawRmsLDb, attack = 0.65f, release = 0.22f)
        smoothRmsRightDb = smoothMeter(smoothRmsRightDb, rawRmsRDb, attack = 0.65f, release = 0.22f)
        smoothPeakLeftDb = smoothMeter(smoothPeakLeftDb, rawPeakLDb, attack = 0.85f, release = 0.26f)
        smoothPeakRightDb = smoothMeter(smoothPeakRightDb, rawPeakRDb, attack = 0.85f, release = 0.26f)

        // Peak hold (~1.2 seconds hold before gentle drop)
        if (rawPeakLDb >= holdLeftDb) {
            holdLeftDb = rawPeakLDb
            holdLeftFrames = 32
        } else if (holdLeftFrames > 0) {
            holdLeftFrames--
        } else {
            holdLeftDb = max(MeterData.MIN_DB, holdLeftDb - 0.9f)
        }

        if (rawPeakRDb >= holdRightDb) {
            holdRightDb = rawPeakRDb
            holdRightFrames = 32
        } else if (holdRightFrames > 0) {
            holdRightFrames--
        } else {
            holdRightDb = max(MeterData.MIN_DB, holdRightDb - 0.9f)
        }

        if (prePeakL >= 0.996f || prePeakR >= 0.996f) {
            preClippedLatch = true
        }
        if (postPeakL >= 0.995f || postPeakR >= 0.995f) {
            clippedLatch = true
        }

        val orderedWave = FloatArray(MeterData.WAVEFORM_POINTS)
        val ringLen = waveformRing.size
        for (idx in 0 until ringLen) {
            orderedWave[idx] = waveformRing[(waveformCursor + idx) % ringLen]
        }

        return MeterData(
            rmsLeftDb = smoothRmsLeftDb,
            rmsRightDb = smoothRmsRightDb,
            peakLeftDb = smoothPeakLeftDb,
            peakRightDb = smoothPeakRightDb,
            holdLeftDb = holdLeftDb,
            holdRightDb = holdRightDb,
            prePeakLeftDb = prePeakLDb,
            prePeakRightDb = prePeakRDb,
            clipped = clippedLatch,
            preClipped = preClippedLatch,
            limiterActive = limiterTriggered,
            isStereo = isStereo,
            waveform = orderedWave
        )
    }

    private fun pushWaveformPoint(peakLinear: Float) {
        // Perceptually scaled 0..1 using dB curve so quiet mixer detail is still visible
        val db = linearToDb(peakLinear)
        val norm = ((db - MeterData.MIN_DB) / (0f - MeterData.MIN_DB)).coerceIn(0f, 1f)
        waveformRing[waveformCursor] = norm
        waveformCursor = (waveformCursor + 1) % waveformRing.size
    }

    private fun smoothMeter(current: Float, target: Float, attack: Float, release: Float): Float {
        val coeff = if (target > current) attack else release
        return current + (target - current) * coeff
    }

    private fun floatToPcm16Dithered(sample: Float): Int {
        // Fast xorshift32 TPDF dither at +/- 1 LSB
        val r1 = nextRandUnit()
        val r2 = nextRandUnit()
        val dither = (r1 - r2) * (1.0f / 32768.0f)
        val scaled = ((sample + dither) * 32767.0f).toInt()
        return scaled.coerceIn(-32768, 32767)
    }

    private fun nextRandUnit(): Float {
        var x = ditherSeed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        ditherSeed = x
        return (x and 0x7FFFFFFF).toFloat() / 2147483647.0f
    }

    companion object {
        fun dbToLinear(db: Float): Float {
            if (db <= -60f) return 0f
            return 10.0.pow(db / 20.0).toFloat()
        }

        fun linearToDb(linear: Float): Float {
            if (linear <= 0.00001f) return MeterData.MIN_DB
            val db = (20.0 * log10(linear.toDouble())).toFloat()
            return min(0f, max(MeterData.MIN_DB, db))
        }
    }
}
