import AVFoundation
import Foundation
import Network
import Observation

/// Sorts songs by mood in the background: gets the song's audio (downloads and cache first,
/// otherwise YouTube), reads ~45 s from past the intro, measures it and saves the result.
@MainActor
@Observable
final class MoodAnalyzer {
    static let shared = MoodAnalyzer()

    struct Progress: Equatable, Sendable {
        var done: Int
        var total: Int
        var current: String?
    }

    /// Non-nil while songs are being sorted.
    private(set) var progress: Progress?
    /// True on Wi-Fi or another network that isn't expensive or in Low Data Mode.
    private(set) var onUnmeteredNetwork = false

    @ObservationIgnored private var queue: [Track] = []
    @ObservationIgnored private var queued = Set<String>()
    @ObservationIgnored private var working = false
    @ObservationIgnored private var done = 0
    @ObservationIgnored private let monitor = NWPathMonitor()

    private init() {
        monitor.pathUpdateHandler = { path in
            let free = path.status == .satisfied && !path.isExpensive && !path.isConstrained
            Task { @MainActor in MoodAnalyzer.shared.onUnmeteredNetwork = free }
        }
        monitor.start(queue: DispatchQueue(label: "sonora.network"))
    }

    func pending(_ tracks: [Track]) -> [Track] { tracks.filter { MoodStore.shared.needsAnalysis($0.id) } }

    func analyze(_ tracks: [Track]) {
        let fresh = pending(tracks).filter { !queued.contains($0.id) }
        guard !fresh.isEmpty else { return }
        fresh.forEach { queued.insert($0.id) }
        queue += fresh
        if !working {
            done = 0
            working = true
            Task { await drain() }
        }
        progress = Progress(done: done, total: done + queue.count, current: progress?.current)
    }

    private func drain() async {
        let settings = AppSettings.shared
        while !queue.isEmpty {
            let track = queue.removeFirst()
            progress = Progress(done: done, total: done + queue.count + 1, current: track.title)
            do {
                let audio = try await AudioCache.shared.audio(for: track.id, quality: settings.quality, allowRemote: settings.remoteFallback)
                let url = audio.fileURL
                let features = try await Task.detached(priority: .utility) { try Self.measure(url) }.value
                MoodStore.shared.setFeatures(track.id, features)
            } catch {
                MoodStore.shared.markFailed(track.id)
            }
            queued.remove(track.id)
            done += 1
        }
        working = false
        progress = nil
    }

    /// Decodes ~45 s (from 20 s in, or a third of the way into short songs) to mono and measures it.
    nonisolated static func measure(_ url: URL) throws -> Features {
        let file = try AVAudioFile(forReading: url)
        let format = file.processingFormat
        let rate = format.sampleRate
        let start = AVAudioFramePosition(min(20 * rate, Double(file.length) / 3))
        let count = AVAudioFrameCount(max(0, min(Double(file.length - start), 45 * rate)))
        guard count > 0, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: count) else {
            throw AudioFeatures.AnalysisError.tooShort
        }
        file.framePosition = start
        try file.read(into: buffer, frameCount: count)
        guard let channels = buffer.floatChannelData else { throw AudioFeatures.AnalysisError.tooShort }
        let frames = Int(buffer.frameLength)
        let channelCount = Int(format.channelCount)
        var mono = [Float](repeating: 0, count: frames)
        for c in 0..<channelCount {
            let data = channels[c]
            for i in 0..<frames { mono[i] += data[i] / Float(channelCount) }
        }
        return try AudioFeatures.analyze(mono, sampleRate: Int(rate))
    }
}
