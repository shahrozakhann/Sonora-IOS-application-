import Foundation

/// Downloads the chosen audio stream to disk and keeps an LRU cache (512 MB).
/// Playing from a local file is what lets the player run it through AVAudioEngine (EQ, float pipeline)
/// and makes replays instant and offline-capable.
actor AudioCache {
    static let shared = AudioCache()

    struct Audio: Sendable {
        let fileURL: URL
        let info: StreamInfo
    }

    let limitBytes: Int64 = 512 * 1024 * 1024
    private let directory: URL
    private var inflight: [String: Task<Audio, Error>] = [:]

    private init() {
        directory = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("audio", isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
    }

    func audio(
        for id: String,
        quality: AudioQuality,
        allowRemote: Bool,
        progress: @escaping @Sendable (Double) -> Void = { _ in }
    ) async throws -> Audio {
        if let cached = cached(id) { return cached }
        if let running = inflight[id] { return try await running.value }

        let dir = directory
        let task = Task<Audio, Error> {
            let resolved = try await StreamService.resolve(videoID: id, quality: quality, allowRemote: allowRemote)
            let partial = dir.appendingPathComponent(id + ".part")
            try await Downloader.download(resolved.url, to: partial, expectedLength: resolved.expectedLength, progress: progress)
            let dest = dir.appendingPathComponent(id + ".m4a")
            try? FileManager.default.removeItem(at: dest)
            try FileManager.default.moveItem(at: partial, to: dest)
            try JSONEncoder().encode(resolved.info).write(to: dir.appendingPathComponent(id + ".json"))
            return Audio(fileURL: dest, info: resolved.info)
        }
        inflight[id] = task
        defer { inflight[id] = nil }
        let audio = try await task.value
        evictIfNeeded()
        return audio
    }

    /// Starts a background download so the next track starts instantly.
    func prefetch(_ id: String, quality: AudioQuality, allowRemote: Bool) {
        guard cached(id) == nil, inflight[id] == nil else { return }
        Task { _ = try? await self.audio(for: id, quality: quality, allowRemote: allowRemote) }
    }

    func isCached(_ id: String) -> Bool { cached(id) != nil }

    func sizeOnDisk() -> Int64 {
        audioFiles().reduce(0) { $0 + $1.size }
    }

    func clear() {
        let fm = FileManager.default
        for url in (try? fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)) ?? [] {
            try? fm.removeItem(at: url)
        }
    }

    /// Songs you downloaded live here (never evicted, not backed up). See DownloadStore.
    nonisolated static let downloadsDirectory: URL = {
        var dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("downloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true // re-downloadable, so keep it out of iCloud backups
        try? dir.setResourceValues(values)
        return dir
    }()

    /// A downloaded copy, if there is one.
    nonisolated static func downloaded(_ id: String) -> Audio? {
        let dir = downloadsDirectory
        let file = dir.appendingPathComponent(id + ".m4a")
        guard FileManager.default.fileExists(atPath: file.path),
              let data = try? Data(contentsOf: dir.appendingPathComponent(id + ".json")),
              let info = try? JSONDecoder().decode(StreamInfo.self, from: data) else { return nil }
        return Audio(fileURL: file, info: info)
    }

    private func cached(_ id: String) -> Audio? {
        if let saved = Self.downloaded(id) { return saved }
        let file = directory.appendingPathComponent(id + ".m4a")
        guard FileManager.default.fileExists(atPath: file.path),
              let data = try? Data(contentsOf: directory.appendingPathComponent(id + ".json")),
              let info = try? JSONDecoder().decode(StreamInfo.self, from: data) else { return nil }
        try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: file.path) // LRU touch
        return Audio(fileURL: file, info: info)
    }

    private func audioFiles() -> [(url: URL, size: Int64, date: Date)] {
        let keys: [URLResourceKey] = [.fileSizeKey, .contentModificationDateKey]
        let urls = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: keys)) ?? []
        return urls.filter { $0.pathExtension == "m4a" }.map { url in
            let values = try? url.resourceValues(forKeys: Set(keys))
            return (url, Int64(values?.fileSize ?? 0), values?.contentModificationDate ?? .distantPast)
        }
    }

    private func evictIfNeeded() {
        var files = audioFiles().sorted { $0.date < $1.date }
        var total = files.reduce(0) { $0 + $1.size }
        while total > limitBytes, !files.isEmpty {
            let oldest = files.removeFirst()
            try? FileManager.default.removeItem(at: oldest.url)
            try? FileManager.default.removeItem(at: oldest.url.deletingPathExtension().appendingPathExtension("json"))
            total -= oldest.size
        }
    }
}

enum Downloader {
    private static let session: URLSession = {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        config.waitsForConnectivity = false
        return URLSession(configuration: config)
    }()

    /// Downloads in 2 MB range requests. YouTube throttles single, unranged requests for large files.
    static func download(
        _ url: URL,
        to destination: URL,
        expectedLength: Int64?,
        progress: @Sendable (Double) -> Void
    ) async throws {
        let fm = FileManager.default
        try? fm.removeItem(at: destination)
        fm.createFile(atPath: destination.path, contents: nil)
        let handle = try FileHandle(forWritingTo: destination)
        defer { try? handle.close() }

        let chunk: Int64 = 2 * 1024 * 1024
        var offset: Int64 = 0
        var total = expectedLength
        while true {
            try Task.checkCancellation()
            var request = URLRequest(url: url)
            request.setValue("bytes=\(offset)-\(offset + chunk - 1)", forHTTPHeaderField: "Range")
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse else { throw SonoraError.badResponse }
            guard http.statusCode == 200 || http.statusCode == 206 else { throw SonoraError.http(http.statusCode) }
            if total == nil, let range = http.value(forHTTPHeaderField: "Content-Range"),
               let slash = range.lastIndex(of: "/") {
                total = Int64(range[range.index(after: slash)...])
            }
            try handle.write(contentsOf: data)
            offset += Int64(data.count)
            if http.statusCode == 200 { break } // server ignored Range and sent the whole file
            if let total {
                progress(min(1, Double(offset) / Double(max(total, 1))))
                if offset >= total { break }
            }
            if data.isEmpty || Int64(data.count) < chunk { break }
        }
        progress(1)
    }
}
