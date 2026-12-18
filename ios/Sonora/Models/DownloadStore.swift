import Foundation
import Observation

/// A song saved for offline listening.
struct DownloadItem: Codable, Hashable, Identifiable, Sendable {
    enum State: String, Codable, Sendable { case queued, downloading, done, failed }
    let track: Track
    var state: State
    var progress: Double
    var id: String { track.id }
}

/// Offline downloads: the audio file is copied into a folder that is never cleaned up
/// (AudioCache.downloadsDirectory), so the player finds it with no network.
@MainActor
@Observable
final class DownloadStore {
    static let shared = DownloadStore()

    private(set) var items: [String: DownloadItem] = [:]
    /// Newest first, for the Downloads list.
    var list: [DownloadItem] { order.compactMap { items[$0] } }

    @ObservationIgnored private var order: [String] = []
    @ObservationIgnored private let indexURL = AudioCache.downloadsDirectory.appendingPathComponent("index.json")
    @ObservationIgnored private var running = 0
    @ObservationIgnored private var waiting: [Track] = []

    private init() {
        if let data = try? Data(contentsOf: indexURL),
           let saved = try? JSONDecoder().decode([DownloadItem].self, from: data) {
            // Keep only finished downloads whose file is still there.
            for item in saved where item.state == .done && AudioCache.downloaded(item.id) != nil {
                items[item.id] = item
                order.append(item.id)
            }
        }
    }

    func state(_ id: String) -> DownloadItem? { items[id] }

    var doneTracks: [Track] { list.filter { $0.state == .done }.map(\.track) }

    var bytesUsed: Int64 {
        let urls = (try? FileManager.default.contentsOfDirectory(at: AudioCache.downloadsDirectory, includingPropertiesForKeys: [.fileSizeKey])) ?? []
        return urls.reduce(0) { $0 + Int64((try? $1.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) }
    }

    func download(_ track: Track) {
        if let s = items[track.id]?.state, s == .done || s == .downloading || s == .queued { return }
        items[track.id] = DownloadItem(track: track, state: .queued, progress: 0)
        order.removeAll { $0 == track.id }
        order.insert(track.id, at: 0)
        waiting.append(track)
        pump()
    }

    func downloadAll(_ tracks: [Track]) { tracks.forEach(download) }

    func remove(_ id: String) {
        waiting.removeAll { $0.id == id }
        items[id] = nil
        order.removeAll { $0 == id }
        let dir = AudioCache.downloadsDirectory
        try? FileManager.default.removeItem(at: dir.appendingPathComponent(id + ".m4a"))
        try? FileManager.default.removeItem(at: dir.appendingPathComponent(id + ".json"))
        save()
    }

    func removeAll() { order.forEach(remove) }

    /// Two at a time.
    private func pump() {
        while running < 2, !waiting.isEmpty {
            let track = waiting.removeFirst()
            running += 1
            Task {
                await run(track)
                running -= 1
                pump()
            }
        }
    }

    private func run(_ track: Track) async {
        guard items[track.id] != nil else { return } // removed while waiting
        items[track.id]?.state = .downloading
        let settings = AppSettings.shared
        do {
            let audio = try await AudioCache.shared.audio(for: track.id, quality: settings.quality, allowRemote: settings.remoteFallback) { p in
                Task { @MainActor in
                    if DownloadStore.shared.items[track.id]?.state == .downloading { DownloadStore.shared.items[track.id]?.progress = p }
                }
            }
            guard items[track.id] != nil else { return }
            let dir = AudioCache.downloadsDirectory
            let dest = dir.appendingPathComponent(track.id + ".m4a")
            if audio.fileURL != dest {
                try? FileManager.default.removeItem(at: dest)
                try FileManager.default.copyItem(at: audio.fileURL, to: dest)
                try JSONEncoder().encode(audio.info).write(to: dir.appendingPathComponent(track.id + ".json"))
            }
            items[track.id] = DownloadItem(track: track, state: .done, progress: 1)
            save()
        } catch {
            if items[track.id] != nil { items[track.id]?.state = .failed }
        }
    }

    private func save() {
        let done = list.filter { $0.state == .done }
        if let data = try? JSONEncoder().encode(done) { try? data.write(to: indexURL, options: .atomic) }
    }
}
