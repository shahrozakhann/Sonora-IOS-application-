import Foundation
import Observation

/// Saved mood analysis per video id, plus moods you set by hand. Stored on the phone.
@MainActor
@Observable
final class MoodStore {
    static let shared = MoodStore()
    /// Bump when the analysis changes so old results are redone.
    nonisolated static let analysisVersion = 1

    struct Entry: Codable, Hashable, Sendable {
        var features: Features?
        var override: Mood?
        var failed = false
        var version = MoodStore.analysisVersion
    }

    private(set) var entries: [String: Entry] = [:]
    @ObservationIgnored private let fileURL: URL

    private init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        fileURL = dir.appendingPathComponent("moods.json")
        if let data = try? Data(contentsOf: fileURL) { entries = Self.decode(data) }
    }

    func needsAnalysis(_ id: String) -> Bool {
        guard let e = entries[id] else { return true }
        return e.features == nil && !e.failed && e.override == nil
    }

    func setFeatures(_ id: String, _ f: Features) { edit(id) { $0.features = f; $0.failed = false } }
    func markFailed(_ id: String) { edit(id) { $0.failed = true } }
    func setOverride(_ id: String, _ mood: Mood?) { edit(id) { $0.override = mood } }

    /// Your choice if you set one, otherwise analysis + title hints.
    func mood(of track: Track) -> MoodResult? {
        let e = entries[track.id]
        if let m = e?.override { return MoodResult(primary: m, secondary: nil, scores: [:]) }
        return MoodClassifier.classify(e?.features, title: track.title, artist: track.artist)
    }

    private func edit(_ id: String, _ change: (inout Entry) -> Void) {
        var e = entries[id] ?? Entry()
        change(&e)
        e.version = Self.analysisVersion
        entries[id] = e
        if let data = try? JSONEncoder().encode(entries) { try? data.write(to: fileURL, options: .atomic) }
    }

    /// Drops analysis from an older version (it will be redone) but keeps your own choices.
    nonisolated static func decode(_ data: Data) -> [String: Entry] {
        guard let saved = try? JSONDecoder().decode([String: Entry].self, from: data) else { return [:] }
        return saved.mapValues { e in
            guard e.version != analysisVersion else { return e }
            return Entry(features: nil, override: e.override, failed: false, version: analysisVersion)
        }
    }
}
