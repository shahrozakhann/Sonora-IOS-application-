import Foundation
import Observation

/// 10-band graphic EQ state (ISO octave centres), persisted in UserDefaults.
@MainActor
@Observable
final class EQSettings {
    static let shared = EQSettings()

    nonisolated static let frequencies: [Float] = [31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000]
    nonisolated static let gainRange: ClosedRange<Float> = -12...12

    struct Preset: Identifiable, Sendable {
        let name: String
        let gains: [Float]
        var id: String { name }
    }

    nonisolated static let presets: [Preset] = [
        Preset(name: "Flat", gains: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0]),
        Preset(name: "Bass Boost", gains: [6, 5, 4, 2, 0, 0, 0, 0, 0, 0]),
        Preset(name: "Bass Reducer", gains: [-6, -5, -3, -1, 0, 0, 0, 0, 0, 0]),
        Preset(name: "Vocal", gains: [-2, -1, 0, 2, 4, 4, 3, 1, 0, -1]),
        Preset(name: "Treble Boost", gains: [0, 0, 0, 0, 0, 1, 2, 4, 5, 6]),
        Preset(name: "Loudness", gains: [5, 4, 1, 0, -1, 0, 1, 3, 4, 4]),
        Preset(name: "Rock", gains: [5, 3, 1, -1, -2, -1, 1, 3, 4, 5]),
        Preset(name: "Electronic", gains: [5, 4, 1, 0, -2, 1, 0, 1, 4, 5]),
        Preset(name: "Hip-Hop", gains: [5, 4, 1, 3, -1, -1, 1, -1, 2, 3]),
        Preset(name: "Acoustic", gains: [4, 3, 2, 1, 1, 1, 2, 3, 3, 2]),
        Preset(name: "Classical", gains: [4, 3, 2, 1, -1, -1, 0, 2, 3, 4]),
        Preset(name: "Podcast", gains: [-4, -2, 0, 1, 3, 4, 4, 2, 0, -2]),
    ]

    var enabled: Bool { didSet { changed() } }
    var gains: [Float] { didSet { changed() } }
    /// Manual pre-gain in dB.
    var preamp: Float { didSet { changed() } }
    /// Lowers the pre-gain by the largest boost so boosted bands can't clip.
    var autoHeadroom: Bool { didSet { changed() } }
    /// Apple's peak limiter at the end of the chain.
    var clipProtection: Bool { didSet { changed() } }
    var presetName: String? { didSet { changed() } }

    @ObservationIgnored var onChange: (@MainActor () -> Void)?

    /// The pre-gain actually applied.
    var effectivePreamp: Float {
        preamp - (autoHeadroom ? max(0, gains.max() ?? 0) : 0)
    }

    private struct Stored: Codable {
        var enabled: Bool, gains: [Float], preamp: Float, autoHeadroom: Bool, clipProtection: Bool, presetName: String?
    }

    private init() {
        let s = UserDefaults.standard.data(forKey: "eq").flatMap { try? JSONDecoder().decode(Stored.self, from: $0) }
        enabled = s?.enabled ?? false
        gains = (s?.gains.count == Self.frequencies.count ? s?.gains : nil) ?? Array(repeating: 0, count: Self.frequencies.count)
        preamp = s?.preamp ?? 0
        autoHeadroom = s?.autoHeadroom ?? true
        clipProtection = s?.clipProtection ?? true
        presetName = s?.presetName ?? "Flat"
    }

    func setGain(_ gain: Float, band: Int) {
        guard gains.indices.contains(band) else { return }
        gains[band] = min(max(gain, Self.gainRange.lowerBound), Self.gainRange.upperBound)
        presetName = nil
    }

    func apply(_ preset: Preset) {
        gains = preset.gains
        presetName = preset.name
    }

    func reset() {
        apply(Self.presets[0])
        preamp = 0
    }

    private func changed() {
        let s = Stored(enabled: enabled, gains: gains, preamp: preamp, autoHeadroom: autoHeadroom,
                       clipProtection: clipProtection, presetName: presetName)
        if let data = try? JSONEncoder().encode(s) { UserDefaults.standard.set(data, forKey: "eq") }
        onChange?()
    }
}
