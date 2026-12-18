import Foundation
import SwiftUI
import Observation

/// A playlist you made in Sonora, stored on the phone.
struct Playlist: Codable, Hashable, Identifiable, Sendable {
    let id: String
    var name: String
    var tracks: [Track]
    var updatedAt: Date

    var coverURL: URL? { tracks.first?.thumbnailURL }
    var totalSeconds: Int { tracks.reduce(0) { $0 + $1.durationSec } }
    var summary: String {
        "\(tracks.count) track\(tracks.count == 1 ? "" : "s")" + (totalSeconds > 0 ? " · \(formatDuration(Double(totalSeconds)))" : "")
    }
}

/// Pure playlist rules (unit-tested), same as Android's PlaylistOps.
enum PlaylistOps {
    static func cleanName(_ name: String) -> String {
        let trimmed = String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(80))
        return trimmed.isEmpty ? "My playlist" : trimmed
    }

    static func adding(_ track: Track, to p: Playlist) -> Playlist {
        guard !p.tracks.contains(where: { $0.id == track.id }) else { return p }
        var out = p
        out.tracks.append(track)
        return out
    }

    static func removing(at offsets: IndexSet, from p: Playlist) -> Playlist {
        var out = p
        out.tracks.remove(atOffsets: offsets.filteredIndexSet { $0 < p.tracks.count })
        return out
    }

    static func moving(from source: IndexSet, to destination: Int, in p: Playlist) -> Playlist {
        var out = p
        out.tracks.move(fromOffsets: source, toOffset: min(destination, p.tracks.count))
        return out
    }
}

@MainActor
@Observable
final class PlaylistStore {
    static let shared = PlaylistStore()

    /// Most recently changed first.
    private(set) var all: [Playlist] = []
    @ObservationIgnored private let fileURL: URL

    private init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        fileURL = dir.appendingPathComponent("playlists.json")
        if let data = try? Data(contentsOf: fileURL), let list = try? JSONDecoder().decode([Playlist].self, from: data) {
            all = list
        }
    }

    func playlist(_ id: String) -> Playlist? { all.first { $0.id == id } }

    @discardableResult
    func create(_ name: String, tracks: [Track] = []) -> Playlist {
        var seen = Set<String>()
        let p = Playlist(id: UUID().uuidString, name: PlaylistOps.cleanName(name),
                         tracks: tracks.filter { seen.insert($0.id).inserted }, updatedAt: Date())
        all.insert(p, at: 0)
        save()
        return p
    }

    func rename(_ id: String, to name: String) { edit(id) { $0.name = PlaylistOps.cleanName(name) } }

    func delete(_ id: String) { all.removeAll { $0.id == id }; save() }

    /// Returns false if the track was already in the playlist.
    @discardableResult
    func add(_ track: Track, to id: String) -> Bool {
        guard let p = playlist(id), !p.tracks.contains(where: { $0.id == track.id }) else { return false }
        edit(id) { $0 = PlaylistOps.adding(track, to: $0) }
        return true
    }

    func remove(at offsets: IndexSet, from id: String) { edit(id) { $0 = PlaylistOps.removing(at: offsets, from: $0) } }

    func move(from source: IndexSet, to destination: Int, in id: String) {
        edit(id) { $0 = PlaylistOps.moving(from: source, to: destination, in: $0) }
    }

    private func edit(_ id: String, _ change: (inout Playlist) -> Void) {
        guard let i = all.firstIndex(where: { $0.id == id }) else { return }
        var p = all.remove(at: i)
        change(&p)
        p.updatedAt = Date()
        all.insert(p, at: 0)
        save()
    }

    private func save() {
        if let data = try? JSONEncoder().encode(all) { try? data.write(to: fileURL, options: .atomic) }
    }
}
