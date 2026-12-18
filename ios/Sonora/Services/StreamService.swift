import Foundation
import YouTubeKit

/// Facts about the stream being played, shown in the player.
struct StreamInfo: Codable, Hashable, Sendable {
    let codec: String
    let bitrateKbps: Int
    let itag: Int
    let mimeType: String
}

/// A playable audio-only stream, reduced to what the selector needs (keeps the logic testable).
struct AudioCandidate: Equatable, Sendable {
    let url: URL
    let itag: Int
    let bitrateBps: Int
    let isAAC: Bool
    let mimeType: String
}

enum StreamSelector {
    /// iOS decodes AAC in MP4 natively; YouTube's WebM/Opus streams are skipped.
    static func choose(_ candidates: [AudioCandidate], quality: AudioQuality) -> AudioCandidate? {
        let aac = candidates.filter(\.isAAC)
        guard !aac.isEmpty else { return nil }
        let byBitrate: (AudioCandidate, AudioCandidate) -> Bool = { $0.bitrateBps < $1.bitrateBps }
        switch quality {
        case .best:
            return aac.max(by: byBitrate)
        case .balanced:
            return aac.filter { $0.bitrateBps > 0 && $0.bitrateBps <= 135_000 }.max(by: byBitrate) ?? aac.min(by: byBitrate)
        case .dataSaver:
            return aac.min(by: byBitrate)
        }
    }

    static func queryValue(_ name: String, in url: URL) -> String? {
        URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == name }?.value
    }
}

enum StreamService {
    struct Resolved: Sendable {
        let url: URL
        let info: StreamInfo
        let expectedLength: Int64?
    }

    static func resolve(videoID: String, quality: AudioQuality, allowRemote: Bool) async throws -> Resolved {
        var methods: [YouTube.ExtractionMethod] = [.local]
        if allowRemote { methods.append(.remote) }
        let streams = try await YouTube(videoID: videoID, methods: methods).streams
            .filter { $0.includesAudioTrack && !$0.includesVideoTrack }

        let pairs: [(AudioCandidate, YouTubeKit.Stream)] = streams.map { s in
            var isAAC = false
            if case .some(.mp4a(_)) = s.audioCodec { isAAC = s.fileExtension == .m4a }
            let candidate = AudioCandidate(
                url: s.url,
                itag: StreamSelector.queryValue("itag", in: s.url).flatMap { Int($0) } ?? 0,
                bitrateBps: s.averageBitrate ?? s.bitrate ?? 0,
                isAAC: isAAC,
                mimeType: s.mimeType
            )
            return (candidate, s)
        }
        guard let chosen = StreamSelector.choose(pairs.map { $0.0 }, quality: quality),
              let stream = pairs.first(where: { $0.0 == chosen })?.1 else { throw SonoraError.noAudioStream }
        try await stream.waitUntilAvailable()

        return Resolved(
            url: chosen.url,
            info: StreamInfo(
                codec: chosen.bitrateBps < 64_000 ? "HE-AAC" : "AAC-LC",
                bitrateKbps: chosen.bitrateBps / 1000,
                itag: chosen.itag,
                mimeType: chosen.mimeType
            ),
            expectedLength: StreamSelector.queryValue("clen", in: chosen.url).flatMap { Int64($0) }
        )
    }
}
