import Foundation
import SwiftUI

enum Mood: String, CaseIterable, Codable, Identifiable, Sendable {
    case peaceful, romantic, soul, sad, drive, party, fast
    var id: String { rawValue }

    var label: String {
        switch self {
        case .peaceful: return "Peaceful"
        case .romantic: return "Romantic"
        case .soul: return "Soul"
        case .sad: return "Sad"
        case .drive: return "Drive"
        case .party: return "Party"
        case .fast: return "Fast"
        }
    }

    var blurb: String {
        switch self {
        case .peaceful: return "Calm, soft, slow"
        case .romantic: return "Love songs, warm and gentle"
        case .soul: return "Sufi, qawwali, soulful vocals"
        case .sad: return "Heartbreak and slow feelings"
        case .drive: return "Steady groove for the road"
        case .party: return "Dance, remix, big beats"
        case .fast: return "High tempo, gym and hype"
        }
    }

    var systemImage: String {
        switch self {
        case .peaceful: return "leaf.fill"
        case .romantic: return "heart.fill"
        case .soul: return "figure.mind.and.body"
        case .sad: return "drop.fill"
        case .drive: return "car.fill"
        case .party: return "party.popper.fill"
        case .fast: return "bolt.fill"
        }
    }

    var tint: Color {
        switch self {
        case .peaceful: return Color(red: 0x7F / 255, green: 0xD6 / 255, blue: 1)
        case .romantic: return Color(red: 1, green: 0x5C / 255, blue: 0x80 / 255)
        case .soul: return Color(red: 1, green: 0xB5 / 255, blue: 0x47 / 255)
        case .sad: return Color(red: 0x8C / 255, green: 0x9B / 255, blue: 1)
        case .drive: return .neonFill
        case .party: return Color(red: 1, green: 0x4F / 255, blue: 0xD8 / 255)
        case .fast: return Color(red: 1, green: 0x6A / 255, blue: 0x3D / 255)
        }
    }
}

struct MoodResult: Hashable, Sendable {
    let primary: Mood
    let secondary: Mood?
    let scores: [Mood: Float]
    func matches(_ m: Mood) -> Bool { primary == m || secondary == m }
}

/// Sound + title hints → mood. Same rules and words as Android.
enum MoodClassifier {
    static let keywords: [Mood: [String]] = [
        .peaceful: ["lofi", "lo-fi", "lo fi", "chill", "calm", "relax", "sleep", "acoustic", "unplugged", "piano", "ambient",
                    "meditation", "rain", "slowed", "reverb", "sukoon", "instrumental", "soft", "lullaby", "peaceful"],
        .romantic: ["love", "romantic", "romance", "ishq", "pyaar", "pyar", "mohabbat", "muhabbat", "sanam", "jaanam", "humsafar",
                    "dilbar", "mahiya", "mahiye", "sajna", "saiyaan", "piya", "valentine", "kiss", "heart", "aashiqui",
                    "dil diyan", "tujhe", "pehla pyaar"],
        .soul: ["sufi", "qawwali", "soul", "soulful", "gospel", "r&b", "rnb", "nusrat", "abida", "maula", "khuda", "rabba",
                "allah", "kalam", "naat", "bhajan", "kun faya", "dua", "dhamaal", "ali ali", "coke studio"],
        .sad: ["sad", "dard", "bewafa", "tanha", "tanhai", "judaa", "judai", "broken", "alone", "heartbreak", "tears", "cry",
               "alvida", "gham", "ghum", "dukh", "lonely", "missing you", "yaadein", "toota", "rula"],
        .drive: ["drive", "driving", "road", "highway", "cruise", "ride", "safar", "journey", "sunset", "night drive", "car", "travel"],
        .party: ["party", "dj", "remix", "club", "dance", "nachle", "nach", "bhangra", "disco", "edm", "mashup", "dhol", "shake",
                 "boliyan", "lit", "banger", "wedding", "shaadi", "mehndi"],
        .fast: ["workout", "gym", "phonk", "hardstyle", "sped up", "speed up", "nightcore", "trap", "drill", "rap", "rock",
                "metal", "hype", "beast", "power", "run", "fast"],
    ]

    /// 0...1 hint strength per mood from the title and artist (whole words only).
    static func keywordHints(title: String, artist: String) -> [Mood: Float] {
        let text = " " + normalize("\(title) \(artist)") + " "
        var out: [Mood: Float] = [:]
        for (mood, words) in keywords {
            let hits = words.filter { text.contains(" \(normalize($0)) ") }.count
            if hits > 0 { out[mood] = hits == 1 ? 0.6 : 1 }
        }
        return out
    }

    static func classify(_ features: Features?, title: String, artist: String) -> MoodResult? {
        let hints = keywordHints(title: title, artist: artist)
        guard let f = features else {
            // Deterministic tie-break (declaration order) when two hints are equally strong.
            guard let best = Mood.allCases.filter({ hints[$0] != nil }).max(by: { hints[$0]! < hints[$1]! }) else { return nil }
            return MoodResult(primary: best, secondary: nil, scores: hints)
        }
        let e: Float = f.energy, p: Float = f.pulse, t: Float = f.bpm, b: Float = f.brightness
        // One line per mood (kept separate so the compiler type-checks them quickly).
        let peaceful: Float = 0.50 * (1 - e) + 0.25 * (1 - b) + 0.25 * (1 - p)
        let romantic: Float = 0.40 * bell(e, 0.45, 0.20) + 0.30 * band(t, 62, 105) + 0.30 * bell(b, 0.45, 0.25)
        let soul: Float = 0.40 * bell(e, 0.50, 0.25) + 0.30 * (1 - p) + 0.30 * bell(f.dynamics, 0.6, 0.3)
        let sad: Float = 0.45 * (1 - e) + 0.30 * band(t, 55, 90) + 0.25 * (1 - b)
        let drive: Float = 0.40 * bell(e, 0.68, 0.20) + 0.30 * band(t, 88, 125) + 0.30 * p
        let party: Float = 0.35 * e + 0.30 * p + 0.15 * f.bass + 0.20 * band(t, 100, 135)
        let fast: Float = 0.45 * band(t, 125, 180) + 0.40 * e + 0.15 * b
        let sound: [Mood: Float] = [.peaceful: peaceful, .romantic: romantic, .soul: soul, .sad: sad,
                                    .drive: drive, .party: party, .fast: fast]
        var scores: [Mood: Float] = [:]
        for m in Mood.allCases { scores[m] = 0.65 * (sound[m] ?? 0) + 0.45 * (hints[m] ?? 0) }
        // Ties keep declaration order (Swift's sort isn't stable), same as Android.
        let order = Dictionary(uniqueKeysWithValues: Mood.allCases.enumerated().map { ($1, $0) })
        let ranked = Mood.allCases.sorted { scores[$0]! != scores[$1]! ? scores[$0]! > scores[$1]! : order[$0]! < order[$1]! }
        let first = ranked[0]
        let second = scores[first]! - scores[ranked[1]]! < 0.06 ? ranked[1] : nil
        return MoodResult(primary: first, secondary: second, scores: scores)
    }

    static func band(_ bpm: Float, _ lo: Float, _ hi: Float) -> Float {
        guard bpm > 0 else { return 0 }
        if bpm >= lo && bpm <= hi { return 1 }
        let d = bpm < lo ? log(lo / bpm) : log(bpm / hi)
        return exp(-(d * d) / (2 * 0.08 * 0.08))
    }

    private static func bell(_ x: Float, _ center: Float, _ width: Float) -> Float {
        let d = abs(x - center) / width
        return exp(-0.5 * d * d)
    }

    static func normalize(_ s: String) -> String {
        let folded = s.lowercased().folding(options: [.diacriticInsensitive], locale: nil)
        let spaced = folded.replacingOccurrences(of: "[^a-z0-9&]+", with: " ", options: .regularExpression)
        return spaced.trimmingCharacters(in: .whitespaces)
    }
}
