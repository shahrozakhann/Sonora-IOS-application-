package com.sonora.music.mood

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

enum class Mood(val label: String, val color: Long, val blurb: String) {
    PEACEFUL("Peaceful", 0xFF7FD6FF, "Calm, soft, slow"),
    ROMANTIC("Romantic", 0xFFFF5C80, "Love songs, warm and gentle"),
    SOUL("Soul", 0xFFFFB547, "Sufi, qawwali, soulful vocals"),
    SAD("Sad", 0xFF8C9BFF, "Heartbreak and slow feelings"),
    DRIVE("Drive", 0xFFC6FF1A, "Steady groove for the road"),
    PARTY("Party", 0xFFFF4FD8, "Dance, remix, big beats"),
    FAST("Fast", 0xFFFF6A3D, "High tempo, gym and hype"),
}

/** A track's mood: the best match, a close runner-up, and every score (for sorting). */
data class MoodResult(val primary: Mood, val secondary: Mood?, val scores: Map<Mood, Float>) {
    fun matches(m: Mood) = primary == m || secondary == m
}

/**
 * Combines measured sound ([Features]) with hints from the title and artist.
 * Hints are English plus romanized Hindi / Urdu / Punjabi, since song titles often say the mood.
 */
object MoodClassifier {
    private val keywords: Map<Mood, List<String>> = mapOf(
        Mood.PEACEFUL to listOf("lofi", "lo-fi", "lo fi", "chill", "calm", "relax", "sleep", "acoustic", "unplugged",
            "piano", "ambient", "meditation", "rain", "slowed", "reverb", "sukoon", "instrumental", "soft", "lullaby", "peaceful"),
        Mood.ROMANTIC to listOf("love", "romantic", "romance", "ishq", "pyaar", "pyar", "mohabbat", "muhabbat", "sanam",
            "jaanam", "humsafar", "dilbar", "mahiya", "mahiye", "sajna", "saiyaan", "piya", "valentine", "kiss", "heart",
            "aashiqui", "dil diyan", "tujhe", "pehla pyaar"),
        Mood.SOUL to listOf("sufi", "qawwali", "soul", "soulful", "gospel", "r&b", "rnb", "nusrat", "abida", "maula",
            "khuda", "rabba", "allah", "kalam", "naat", "bhajan", "kun faya", "dua", "dhamaal", "ali ali", "coke studio"),
        Mood.SAD to listOf("sad", "dard", "bewafa", "tanha", "tanhai", "judaa", "judai", "broken", "alone", "heartbreak",
            "tears", "cry", "alvida", "gham", "ghum", "dukh", "lonely", "missing you", "yaadein", "toota", "rula"),
        Mood.DRIVE to listOf("drive", "driving", "road", "highway", "cruise", "ride", "safar", "journey", "sunset",
            "night drive", "car", "travel"),
        Mood.PARTY to listOf("party", "dj", "remix", "club", "dance", "nachle", "nach", "bhangra", "disco", "edm",
            "mashup", "dhol", "shake", "boliyan", "lit", "banger", "wedding", "shaadi", "mehndi"),
        Mood.FAST to listOf("workout", "gym", "phonk", "hardstyle", "sped up", "speed up", "nightcore", "trap",
            "drill", "rap", "rock", "metal", "hype", "beast", "power", "run", "fast"),
    )

    /** 0..1 hint strength per mood from the title and artist. Whole-word matches only. */
    fun keywordHints(title: String, artist: String): Map<Mood, Float> {
        val text = " " + normalize("$title $artist") + " "
        return keywords.mapValues { (_, words) ->
            val hits = words.count { w -> text.contains(" ${normalize(w)} ") }
            when (hits) { 0 -> 0f; 1 -> 0.6f; else -> 1f }
        }.filterValues { it > 0f }
    }

    /**
     * Classifies a track. With no [features] (not analysed yet) only a clear title hint gives a result;
     * otherwise returns null.
     */
    fun classify(features: Features?, title: String, artist: String): MoodResult? {
        val hints = keywordHints(title, artist)
        if (features == null) {
            val best = hints.maxByOrNull { it.value } ?: return null
            return MoodResult(best.key, null, hints)
        }
        val f = features
        val e = f.energy
        val p = f.pulse
        val t = f.bpm
        val sound = mapOf(
            Mood.PEACEFUL to 0.50f * (1 - e) + 0.25f * (1 - f.brightness) + 0.25f * (1 - p),
            Mood.ROMANTIC to 0.40f * bell(e, 0.45f, 0.20f) + 0.30f * band(t, 62f, 105f) + 0.30f * bell(f.brightness, 0.45f, 0.25f),
            Mood.SOUL to 0.40f * bell(e, 0.50f, 0.25f) + 0.30f * (1 - p) + 0.30f * bell(f.dynamics, 0.6f, 0.3f),
            Mood.SAD to 0.45f * (1 - e) + 0.30f * band(t, 55f, 90f) + 0.25f * (1 - f.brightness),
            Mood.DRIVE to 0.40f * bell(e, 0.68f, 0.20f) + 0.30f * band(t, 88f, 125f) + 0.30f * p,
            Mood.PARTY to 0.35f * e + 0.30f * p + 0.15f * f.bass + 0.20f * band(t, 100f, 135f),
            Mood.FAST to 0.45f * band(t, 125f, 180f) + 0.40f * e + 0.15f * f.brightness,
        )
        // Title hints are strong evidence (a "sufi" or "remix" title says a lot), sound decides the rest.
        val scores = Mood.entries.associateWith { m -> 0.65f * (sound[m] ?: 0f) + 0.45f * (hints[m] ?: 0f) }
        val ranked = scores.entries.sortedByDescending { it.value }
        val first = ranked[0]
        val second = ranked[1].takeIf { first.value - it.value < 0.06f }?.key
        return MoodResult(first.key, second, scores)
    }

    /** 1 inside [lo, hi], falling off smoothly (in log-tempo) outside. */
    fun band(bpm: Float, lo: Float, hi: Float): Float {
        if (bpm <= 0f) return 0f
        if (bpm in lo..hi) return 1f
        val d = if (bpm < lo) ln(lo / bpm) else ln(bpm / hi)
        return exp(-(d * d) / (2 * 0.08f * 0.08f))
    }

    private fun bell(x: Float, center: Float, width: Float): Float {
        val d = abs(x - center) / width
        return exp(-0.5f * d * d)
    }

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^a-z0-9&]+"), " ")
            .trim()
}
