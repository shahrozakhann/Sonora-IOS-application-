import Foundation
import SwiftUI
import Observation

/// Favourites and listening history, stored on the device only.
@MainActor
@Observable
final class LibraryStore {
    static let shared = LibraryStore()

    private(set) var favorites: [Track] = []
    private(set) var history: [Track] = []
    private(set) var searchHistory: [String] = []

    @ObservationIgnored private let fileURL: URL

    private struct Snapshot: Codable {
        var favorites: [Track]
        var history: [Track]
        var searchHistory: [String]
    }

    private init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        fileURL = dir.appendingPathComponent("library.json")
        if let data = try? Data(contentsOf: fileURL),
           let snap = try? JSONDecoder().decode(Snapshot.self, from: data) {
            favorites = snap.favorites
            history = snap.history
            searchHistory = snap.searchHistory
        }
    }

    func isFavorite(_ track: Track) -> Bool { favorites.contains { $0.id == track.id } }

    func toggleFavorite(_ track: Track) {
        if isFavorite(track) { favorites.removeAll { $0.id == track.id } } else { favorites.insert(track, at: 0) }
        save()
    }

    func removeFavorites(at offsets: IndexSet) {
        favorites.remove(atOffsets: offsets)
        save()
    }

    func addToHistory(_ track: Track) {
        history.removeAll { $0.id == track.id }
        history.insert(track, at: 0)
        if history.count > 200 { history.removeLast(history.count - 200) }
        save()
    }

    func removeHistory(at offsets: IndexSet) {
        history.remove(atOffsets: offsets)
        save()
    }

    func clearHistory() { history.removeAll(); save() }

    func addSearch(_ query: String) {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return }
        searchHistory.removeAll { $0.caseInsensitiveCompare(q) == .orderedSame }
        searchHistory.insert(q, at: 0)
        if searchHistory.count > 30 { searchHistory.removeLast(searchHistory.count - 30) }
        save()
    }

    func removeSearch(_ query: String) { searchHistory.removeAll { $0 == query }; save() }

    private func save() {
        let snap = Snapshot(favorites: favorites, history: history, searchHistory: searchHistory)
        if let data = try? JSONEncoder().encode(snap) { try? data.write(to: fileURL, options: .atomic) }
    }
}
