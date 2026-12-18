package com.sonora.music.mood

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What a track sounds like, measured from ~40 s of its audio (all values 0..1 except bpm).
 * Similar in spirit to Spotify's audio features (energy, tempo, danceability...).
 */
data class Features(
    val bpm: Float,
    /** Overall loudness/intensity. */
    val energy: Float,
    /** How strong and regular the beat is. */
    val pulse: Float,
    /** Spectral brightness: dull/warm (0) to bright/sharp (1). */
    val brightness: Float,
    /** Share of low-end (kick/bass) energy. */
    val bass: Float,
    /** Loud/quiet contrast within the excerpt. */
    val dynamics: Float,
)

/** Pure-Kotlin signal analysis (no Android APIs), so it is unit-tested on the JVM. */
object AudioFeatures {
    const val TARGET_RATE = 11_025
    private const val FRAME = 1024
    private const val HOP = 512

    /** [mono] is PCM in -1..1 at [sampleRate]; it is downsampled internally. */
    fun analyze(mono: FloatArray, sampleRate: Int): Features {
        val signal = downsample(mono, sampleRate)
        val rate = sampleRate.toFloat() / max(1, sampleRate / TARGET_RATE)
        val frames = (signal.size - FRAME) / HOP + 1
        require(frames >= 32) { "Need at least ~3 s of audio" }

        val window = FloatArray(FRAME) { (0.5 - 0.5 * cos(2 * PI * it / (FRAME - 1))).toFloat() }
        val re = DoubleArray(FRAME)
        val im = DoubleArray(FRAME)
        val bins = FRAME / 2 + 1
        val binHz = rate / FRAME
        var prevLog = FloatArray(bins)
        val flux = FloatArray(frames)
        val rmsDb = FloatArray(frames)
        var centroidSum = 0.0
        var centroidWeight = 0.0
        var bassSum = 0.0
        var fullSum = 0.0
        var powerSum = 0.0
        var logMagSum = 0.0

        for (f in 0 until frames) {
            val start = f * HOP
            var sq = 0.0
            for (i in 0 until FRAME) {
                val s = signal[start + i]
                sq += s * s
                re[i] = (s * window[i]).toDouble()
                im[i] = 0.0
            }
            val rms = sqrt(sq / FRAME)
            powerSum += sq / FRAME
            rmsDb[f] = (20 * log10(max(rms, 1e-6))).toFloat()
            fft(re, im)

            val logMag = FloatArray(bins)
            var magSum = 0.0
            var weighted = 0.0
            var bass = 0.0
            var full = 0.0
            var fl = 0.0
            for (b in 0 until bins) {
                val mag = sqrt(re[b] * re[b] + im[b] * im[b])
                val hz = b * binHz
                logMag[b] = ln(1 + 10 * mag).toFloat()
                logMagSum += logMag[b]
                magSum += mag
                weighted += mag * hz
                if (hz < 150) bass += mag
                if (hz < 5000) full += mag
                if (f > 0) fl += max(0f, logMag[b] - prevLog[b])
            }
            flux[f] = fl.toFloat()
            prevLog = logMag
            // Brightness and bass are averaged weighted by loudness, so silence doesn't skew them.
            centroidSum += weighted
            centroidWeight += magSum
            bassSum += bass
            fullSum += full
        }

        val frameRate = rate / HOP
        val onset = onsetEnvelope(flux, frameRate)
        val (bpm, peak) = tempo(onset, frameRate)
        // How much "hitting" there is: onset strength relative to how much sound there is at all.
        // Sustained tones and slow swells score ~0 here, so their tempo estimate is ignored.
        val hits = onset.average() / max(1e-9, logMagSum / frames) * 1000
        val pulse = peak * smoothstep(MIN_HITS, MIN_HITS * 4, hits.toFloat())
        lastHits = hits.toFloat()

        // Loudness from mean power (like an RMS meter), so silent gaps between beats don't dominate.
        val meanDb = (10 * log10(max(powerSum / frames, 1e-12))).toFloat()
        val centroid = if (centroidWeight > 0) (centroidSum / centroidWeight).toFloat() else 0f
        val bassRatio = if (fullSum > 0) (bassSum / fullSum).toFloat() else 0f
        val active = rmsDb.filter { it > meanDb - 30 }
        val std = if (active.size > 1) sqrt(active.map { (it - active.average()).let { d -> d * d } }.average()).toFloat() else 0f

        return Features(
            bpm = bpm,
            energy = clamp01((meanDb + 34f) / 24f),       // ~-34 dBFS -> 0, ~-10 dBFS -> 1
            pulse = clamp01(pulse / 0.45f),
            brightness = clamp01((centroid - 700f) / 2300f),
            bass = clamp01(bassRatio / 0.30f),
            dynamics = clamp01(std / 9f),
        )
    }

    /** Box-filter decimation to about [TARGET_RATE]. */
    fun downsample(mono: FloatArray, sampleRate: Int): FloatArray {
        val k = max(1, sampleRate / TARGET_RATE)
        if (k == 1) return mono
        val out = FloatArray(mono.size / k)
        for (i in out.indices) {
            var s = 0f
            for (j in 0 until k) s += mono[i * k + j]
            out[i] = s / k
        }
        return out
    }

    /** Spectral flux minus its ~1 s moving average, half-wave rectified. */
    private fun onsetEnvelope(flux: FloatArray, frameRate: Float): FloatArray {
        val half = max(2, (frameRate / 2).toInt())
        val out = FloatArray(flux.size)
        var sum = 0.0
        var count = 0
        var lo = 0
        var hi = -1
        for (i in flux.indices) {
            while (hi < min(flux.size - 1, i + half)) { hi++; sum += flux[hi]; count++ }
            while (lo < i - half) { sum -= flux[lo]; lo++; count-- }
            out[i] = max(0f, flux[i] - (sum / count).toFloat())
        }
        return out
    }

    /**
     * Tempo by autocorrelation of the onset envelope over 60..190 BPM, weighted toward ~120 BPM
     * (one octave wide) to avoid half/double-tempo picks. Returns (bpm, normalized peak strength).
     */
    private fun tempo(onset: FloatArray, frameRate: Float): Pair<Float, Float> {
        val n = onset.size
        val mean = onset.average().toFloat()
        val x = FloatArray(n) { onset[it] - mean }
        var r0 = 0.0
        for (v in x) r0 += v * v
        if (r0 <= 1e-9) return 0f to 0f
        r0 /= n

        val minLag = max(1, (frameRate * 60f / 190f).toInt())
        val maxLag = min(n - 2, (frameRate * 60f / 60f).toInt() + 1)
        if (maxLag <= minLag + 1) return 0f to 0f
        val raw = DoubleArray(maxLag + 2)
        for (lag in minLag - 1..maxLag + 1) {
            if (lag < 1 || lag >= n) continue
            var s = 0.0
            for (i in 0 until n - lag) s += x[i] * x[i + lag]
            raw[lag] = s / (n - lag) / r0
        }
        var best = -1
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            val bpm = 60.0 * frameRate / lag
            val prior = exp(-0.5 * (log2(bpm / 120.0) / 1.0).let { it * it })
            val score = raw[lag] * prior
            if (score > bestScore) { bestScore = score; best = lag }
        }
        if (best < 0) return 0f to 0f
        // Parabolic interpolation around the peak for sub-frame accuracy.
        val a = raw[best - 1]
        val b = raw[best]
        val c = raw[best + 1]
        val denom = a - 2 * b + c
        val offset = if (abs(denom) > 1e-12) (0.5 * (a - c) / denom).coerceIn(-0.5, 0.5) else 0.0
        val bpm = (60.0 * frameRate / (best + offset)).toFloat()
        // Beat strength = how much the correlation at the beat period stands out from nearby periods.
        // A steady beat gives a sharp peak; a slow swell or noise gives a flat curve (≈0).
        val off = (best * 0.2).toInt().coerceAtLeast(2)
        val neighbours = listOf(best - off, best - off / 2 - 1, best + off / 2 + 1, best + off)
            .filter { it in 1 until raw.size }
            .map { lag -> if (lag in minLag - 1..maxLag + 1) raw[lag] else autocorr(x, lag, r0) }
        val peakiness = b - (if (neighbours.isEmpty()) 0.0 else neighbours.average())
        return bpm to max(0.0, peakiness).toFloat()
    }

    private fun autocorr(x: FloatArray, lag: Int, r0: Double): Double {
        if (lag <= 0 || lag >= x.size) return 0.0
        var s = 0.0
        for (i in 0 until x.size - lag) s += x[i] * x[i + lag]
        return s / (x.size - lag) / r0
    }

    /** In-place iterative radix-2 FFT. */
    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val ur = re[i + k]
                    val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun clamp01(v: Float) = v.coerceIn(0f, 1f)

    private fun smoothstep(lo: Float, hi: Float, x: Float): Float {
        val t = ((x - lo) / (hi - lo)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** Onset strength (per mille of spectral content) below which there is no usable beat. */
    private const val MIN_HITS = 4f

    /** Diagnostics for tests: the onset strength of the last analysed signal. */
    @Volatile var lastHits = 0f
        private set
}
