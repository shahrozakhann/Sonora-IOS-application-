package com.sonora.music.mood

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class MoodTest {
    private val rate = 22_050

    /** Synthetic track: a kick + noise click on every beat, optional off-beat hats and bass. */
    private fun beatTrack(bpm: Double, seconds: Int = 30, amp: Float = 0.8f, hats: Boolean = false, bass: Boolean = false): FloatArray {
        val rnd = Random(1)
        val n = rate * seconds
        val out = FloatArray(n)
        val beat = 60.0 / bpm
        var t = 0.0
        while (t < seconds) {
            val start = (t * rate).toInt()
            for (i in 0 until (0.12 * rate).toInt()) {
                if (start + i >= n) break
                val s = i.toDouble() / rate
                val kick = sin(2 * PI * (55 + 90 * exp(-s * 30)) * s) * exp(-s * 18)
                val click = (rnd.nextDouble() * 2 - 1) * exp(-s * 120)
                out[start + i] += (amp * (0.8 * kick + 0.5 * click)).toFloat()
            }
            if (hats) {
                val off = ((t + beat / 2) * rate).toInt()
                for (i in 0 until (0.03 * rate).toInt()) {
                    if (off + i >= n) break
                    out[off + i] += (amp * 0.3 * (rnd.nextDouble() * 2 - 1) * exp(-i.toDouble() / rate * 150)).toFloat()
                }
            }
            t += beat
        }
        if (bass) for (i in 0 until n) out[i] += (amp * 0.35 * sin(2 * PI * 50 * i / rate)).toFloat()
        return out
    }

    /** Quiet sustained chord with slow swell: no beat. */
    private fun softPad(seconds: Int = 30): FloatArray = FloatArray(rate * seconds) { i ->
        val s = i.toDouble() / rate
        val swell = 0.6 + 0.4 * sin(2 * PI * 0.1 * s)
        (0.025 * swell * (sin(2 * PI * 220 * s) + 0.6 * sin(2 * PI * 277.2 * s) + 0.5 * sin(2 * PI * 329.6 * s))).toFloat()
    }

    @Test fun detectsTempo() {
        assertEquals(120f, AudioFeatures.analyze(beatTrack(120.0), rate).bpm, 3f)
        assertEquals(90f, AudioFeatures.analyze(beatTrack(90.0), rate).bpm, 3f)
        assertEquals(140f, AudioFeatures.analyze(beatTrack(140.0, hats = true), rate).bpm, 3f)
    }

    @Test fun quietPadIsPeaceful() {
        val f = AudioFeatures.analyze(softPad(), rate)
        assertTrue("energy ${f.energy}", f.energy < 0.35f)
        assertTrue("pulse ${f.pulse}", f.pulse < 0.4f)
        assertEquals(Mood.PEACEFUL, MoodClassifier.classify(f, "Untitled", "")!!.primary)
    }

    @Test fun loudDanceBeatIsPartyOrFast() {
        val f = AudioFeatures.analyze(beatTrack(128.0, amp = 0.9f, hats = true, bass = true), rate)
        assertTrue("energy ${f.energy}", f.energy > 0.7f)
        assertTrue("pulse ${f.pulse}", f.pulse > 0.6f)
        val m = MoodClassifier.classify(f, "Untitled", "")!!
        assertTrue("got ${m.primary}", m.primary == Mood.PARTY || m.primary == Mood.FAST)
    }

    @Test fun veryFastLoudTrackIsFast() {
        val f = AudioFeatures.analyze(beatTrack(165.0, amp = 0.9f, hats = true), rate)
        assertEquals(165f, f.bpm, 4f)
        assertEquals(Mood.FAST, MoodClassifier.classify(f, "Untitled", "")!!.primary)
    }

    @Test fun titleHints() {
        fun guess(title: String, artist: String = "") = MoodClassifier.classify(null, title, artist)?.primary
        assertEquals(Mood.PEACEFUL, guess("Tum Hi Ho (Lofi Slowed + Reverb)"))
        assertEquals(Mood.SOUL, guess("Kun Faya Kun", "Sufi Night"))
        assertEquals(Mood.SOUL, guess("Mast Qalandar", "Nusrat Fateh Ali Khan"))
        assertEquals(Mood.ROMANTIC, guess("Pehla Pyaar"))
        assertEquals(Mood.PARTY, guess("Kala Chashma (DJ Remix)"))
        assertEquals(Mood.SAD, guess("Bewafa", "Sad Songs"))
        assertEquals(Mood.DRIVE, guess("Night Drive"))
        assertEquals(Mood.FAST, guess("Phonk Gym Workout"))
        assertNull(guess("Blinding Lights", "The Weeknd"))
        // Whole words only: "Lofi" inside another word must not count.
        assertNull(guess("Lofiland", "Partyman"))
    }

    @Test fun titleHintOutweighsAmbiguousSound() {
        // Middle-of-the-road sound; the title says sufi.
        val mid = Features(bpm = 96f, energy = 0.5f, pulse = 0.4f, brightness = 0.45f, bass = 0.4f, dynamics = 0.5f)
        assertEquals(Mood.SOUL, MoodClassifier.classify(mid, "Dama Dam Mast Qalandar (Sufi)", "")!!.primary)
        assertEquals(Mood.PARTY, MoodClassifier.classify(mid, "Lean On (Club Remix)", "")!!.primary)
    }

    @Test fun tempoBand() {
        assertEquals(1f, MoodClassifier.band(110f, 100f, 135f), 0f)
        assertTrue(MoodClassifier.band(150f, 100f, 135f) < 0.6f)
        assertEquals(0f, MoodClassifier.band(0f, 100f, 135f), 0f)
    }
}

class MoodStoreJsonTest {
    @Test fun roundTrip() {
        val f = Features(bpm = 124.5f, energy = 0.8f, pulse = 0.9f, brightness = 0.4f, bass = 0.7f, dynamics = 0.2f)
        val map = mapOf(
            "a" to MoodStore.Entry(features = f),
            "b" to MoodStore.Entry(override = Mood.SOUL),
            "c" to MoodStore.Entry(failed = true),
        )
        val back = MoodStore.fromJson(MoodStore.toJson(map))
        assertEquals(124.5f, back["a"]!!.features!!.bpm, 0.001f)
        assertEquals(0.9f, back["a"]!!.features!!.pulse, 0.001f)
        assertEquals(Mood.SOUL, back["b"]!!.override)
        assertTrue(back["c"]!!.failed)
    }

    @Test fun oldAnalysisVersionIsRedone() {
        val json = MoodStore.toJson(mapOf("a" to MoodStore.Entry(features = Features(100f, .5f, .5f, .5f, .5f, .5f), override = Mood.SAD)))
        json.getJSONObject("a").put("v", 0)
        val back = MoodStore.fromJson(json)["a"]!!
        assertNull(back.features)          // analysis dropped, will be redone
        assertEquals(Mood.SAD, back.override) // your own choice is kept
    }
}
