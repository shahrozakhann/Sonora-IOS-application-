import XCTest
@testable import Sonora

/// Same synthetic signals and expectations as the Android MoodTest.
final class MoodTests: XCTestCase {
    private let rate = 22_050

    /// Small deterministic random generator (Swift has no seeded one).
    private struct LCG { var state: UInt64; mutating func next() -> Double { state = state &* 6364136223846793005 &+ 1442695040888963407; return Double(state >> 11) / Double(1 << 53) } }

    private func beatTrack(bpm: Double, seconds: Int = 30, amp: Float = 0.8, hats: Bool = false, bass: Bool = false) -> [Float] {
        var rnd = LCG(state: 1)
        let n = rate * seconds
        var out = [Float](repeating: 0, count: n)
        let beat = 60 / bpm
        var t = 0.0
        while t < Double(seconds) {
            let start = Int(t * Double(rate))
            for i in 0..<Int(0.12 * Double(rate)) where start + i < n {
                let s = Double(i) / Double(rate)
                let kick = sin(2 * .pi * (55 + 90 * exp(-s * 30)) * s) * exp(-s * 18)
                let click = (rnd.next() * 2 - 1) * exp(-s * 120)
                out[start + i] += Float(Double(amp) * (0.8 * kick + 0.5 * click))
            }
            if hats {
                let off = Int((t + beat / 2) * Double(rate))
                for i in 0..<Int(0.03 * Double(rate)) where off + i < n {
                    out[off + i] += Float(Double(amp) * 0.3 * (rnd.next() * 2 - 1) * exp(-Double(i) / Double(rate) * 150))
                }
            }
            t += beat
        }
        if bass { for i in 0..<n { out[i] += Float(Double(amp) * 0.35 * sin(2 * .pi * 50 * Double(i) / Double(rate))) } }
        return out
    }

    private func softPad(seconds: Int = 30) -> [Float] {
        (0..<(rate * seconds)).map { i in
            let s = Double(i) / Double(rate)
            let swell = 0.6 + 0.4 * sin(2 * .pi * 0.1 * s)
            return Float(0.025 * swell * (sin(2 * .pi * 220 * s) + 0.6 * sin(2 * .pi * 277.2 * s) + 0.5 * sin(2 * .pi * 329.6 * s)))
        }
    }

    func testDetectsTempo() throws {
        XCTAssertEqual(try AudioFeatures.analyze(beatTrack(bpm: 120), sampleRate: rate).bpm, 120, accuracy: 3)
        XCTAssertEqual(try AudioFeatures.analyze(beatTrack(bpm: 90), sampleRate: rate).bpm, 90, accuracy: 3)
        XCTAssertEqual(try AudioFeatures.analyze(beatTrack(bpm: 140, hats: true), sampleRate: rate).bpm, 140, accuracy: 3)
    }

    func testQuietPadIsPeaceful() throws {
        let f = try AudioFeatures.analyze(softPad(), sampleRate: rate)
        XCTAssertLessThan(f.energy, 0.35)
        XCTAssertLessThan(f.pulse, 0.4)
        XCTAssertEqual(MoodClassifier.classify(f, title: "Untitled", artist: "")?.primary, .peaceful)
    }

    func testLoudDanceBeatIsPartyOrFast() throws {
        let f = try AudioFeatures.analyze(beatTrack(bpm: 128, amp: 0.9, hats: true, bass: true), sampleRate: rate)
        XCTAssertGreaterThan(f.energy, 0.7)
        XCTAssertGreaterThan(f.pulse, 0.6)
        let m = MoodClassifier.classify(f, title: "Untitled", artist: "")?.primary
        XCTAssertTrue(m == .party || m == .fast, "got \(String(describing: m))")
    }

    func testVeryFastLoudTrackIsFast() throws {
        let f = try AudioFeatures.analyze(beatTrack(bpm: 165, amp: 0.9, hats: true), sampleRate: rate)
        XCTAssertEqual(f.bpm, 165, accuracy: 4)
        XCTAssertEqual(MoodClassifier.classify(f, title: "Untitled", artist: "")?.primary, .fast)
    }

    func testTitleHints() {
        func guess(_ title: String, _ artist: String = "") -> Mood? { MoodClassifier.classify(nil, title: title, artist: artist)?.primary }
        XCTAssertEqual(guess("Tum Hi Ho (Lofi Slowed + Reverb)"), .peaceful)
        XCTAssertEqual(guess("Kun Faya Kun", "Sufi Night"), .soul)
        XCTAssertEqual(guess("Mast Qalandar", "Nusrat Fateh Ali Khan"), .soul)
        XCTAssertEqual(guess("Pehla Pyaar"), .romantic)
        XCTAssertEqual(guess("Kala Chashma (DJ Remix)"), .party)
        XCTAssertEqual(guess("Bewafa", "Sad Songs"), .sad)
        XCTAssertEqual(guess("Night Drive"), .drive)
        XCTAssertEqual(guess("Phonk Gym Workout"), .fast)
        XCTAssertNil(guess("Blinding Lights", "The Weeknd"))
        XCTAssertNil(guess("Lofiland", "Partyman"))
    }

    func testTitleHintOutweighsAmbiguousSound() {
        let mid = Features(bpm: 96, energy: 0.5, pulse: 0.4, brightness: 0.45, bass: 0.4, dynamics: 0.5)
        XCTAssertEqual(MoodClassifier.classify(mid, title: "Dama Dam Mast Qalandar (Sufi)", artist: "")?.primary, .soul)
        XCTAssertEqual(MoodClassifier.classify(mid, title: "Lean On (Club Remix)", artist: "")?.primary, .party)
    }

    func testTempoBand() {
        XCTAssertEqual(MoodClassifier.band(110, 100, 135), 1)
        XCTAssertLessThan(MoodClassifier.band(150, 100, 135), 0.6)
        XCTAssertEqual(MoodClassifier.band(0, 100, 135), 0)
    }

    func testOldAnalysisIsRedoneButOverrideKept() throws {
        let old: [String: MoodStore.Entry] = ["a": .init(features: Features(bpm: 100, energy: 0.5, pulse: 0.5, brightness: 0.5, bass: 0.5, dynamics: 0.5),
                                                         override: .sad, failed: true, version: 0)]
        let back = MoodStore.decode(try JSONEncoder().encode(old))["a"]
        XCTAssertNil(back?.features)
        XCTAssertEqual(back?.override, .sad)
        XCTAssertEqual(back?.failed, false)
    }
}

final class PlaylistOpsTests: XCTestCase {
    private func t(_ id: String) -> Track { Track(id: id, title: "Title \(id)", artist: "Artist", durationSec: 180, thumbnailURL: nil) }
    private var p: Playlist { Playlist(id: "p1", name: "Gym", tracks: [t("a"), t("b"), t("c")], updatedAt: Date()) }

    func testAddSkipsDuplicates() {
        XCTAssertEqual(PlaylistOps.adding(t("d"), to: p).tracks.map(\.id), ["a", "b", "c", "d"])
        XCTAssertEqual(PlaylistOps.adding(t("b"), to: p).tracks.map(\.id), ["a", "b", "c"])
    }

    func testRemoveAndMove() {
        XCTAssertEqual(PlaylistOps.removing(at: [1], from: p).tracks.map(\.id), ["a", "c"])
        XCTAssertEqual(PlaylistOps.removing(at: [9], from: p).tracks.map(\.id), ["a", "b", "c"])
        XCTAssertEqual(PlaylistOps.moving(from: [2], to: 0, in: p).tracks.map(\.id), ["c", "a", "b"])
        XCTAssertEqual(PlaylistOps.moving(from: [0], to: 2, in: p).tracks.map(\.id), ["b", "a", "c"])
    }

    func testNamesAreCleaned() {
        XCTAssertEqual(PlaylistOps.cleanName("  Road trip  "), "Road trip")
        XCTAssertEqual(PlaylistOps.cleanName("   "), "My playlist")
        XCTAssertEqual(PlaylistOps.cleanName(String(repeating: "x", count: 200)).count, 80)
    }

    func testSummary() {
        XCTAssertEqual(p.summary, "3 tracks · 9:00")
    }
}
