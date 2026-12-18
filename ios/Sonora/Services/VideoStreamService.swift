import AVFoundation
import Foundation
import YouTubeKit

/// A video-capable stream source, best first. Kept as plain URLs (Sendable) so the selection logic is testable.
enum VideoSource: Equatable, Sendable {
    /// YouTube's HLS manifest: adaptive quality with audio, played natively by AVPlayer.
    case hls(URL)
    /// A video-only H.264 MP4 plus the audio-only AAC stream, merged with AVComposition.
    case composite(video: URL, audio: URL, height: Int)
    /// The single stream that already contains both (usually 360p).
    case muxed(URL, height: Int)

    var label: String {
        switch self {
        case .hls: return "HLS adaptive"
        case .composite(_, _, let h): return "\(h)p H.264 + AAC"
        case .muxed(_, let h): return h > 0 ? "\(h)p H.264 (combined)" : "Combined stream"
        }
    }
}

/// A video stream reduced to what the selector needs.
struct VideoCandidate: Equatable, Sendable {
    let url: URL
    let height: Int
    /// H.264 in MP4: what AVFoundation can always decode.
    let isH264MP4: Bool
    let hasAudio: Bool
}

enum VideoSelector {
    /// Orders the sources to try: HLS first, then the best H.264 video-only stream at or below
    /// `maxHeight` merged with the best AAC audio, then the best combined stream.
    static func sources(hls: URL?, video: [VideoCandidate], audio: [AudioCandidate], maxHeight: Int) -> [VideoSource] {
        var out: [VideoSource] = []
        if let hls { out.append(.hls(hls)) }

        let videoOnly = video.filter { $0.isH264MP4 && !$0.hasAudio && $0.height > 0 }
        let fitting = videoOnly.filter { $0.height <= maxHeight }
        let bestVideo = fitting.max { $0.height < $1.height } ?? videoOnly.min { $0.height < $1.height }
        if let bestVideo, let bestAudio = StreamSelector.choose(audio, quality: .best) {
            out.append(.composite(video: bestVideo.url, audio: bestAudio.url, height: bestVideo.height))
        }

        let muxed = video.filter { $0.isH264MP4 && $0.hasAudio }
        let bestMuxed = muxed.filter { $0.height <= maxHeight }.max { $0.height < $1.height }
            ?? muxed.min { $0.height < $1.height }
        if let bestMuxed { out.append(.muxed(bestMuxed.url, height: bestMuxed.height)) }
        return out
    }
}

enum VideoStreamService {
    static func sources(videoID: String, maxHeight: Int, allowRemote: Bool) async throws -> [VideoSource] {
        var methods: [YouTube.ExtractionMethod] = [.local]
        if allowRemote { methods.append(.remote) }
        let youtube = YouTube(videoID: videoID, methods: methods)
        let streams = try await youtube.streams
        // YouTubeKit returns the HLS manifest for normal videos too, when YouTube provides one.
        let livestreams = (try? await youtube.livestreams) ?? []
        let hls = livestreams.first(where: { $0.streamType == .hls })?.url

        let video: [VideoCandidate] = streams.filter(\.includesVideoTrack).map { s in
            var h264 = false
            if case .some(.avc1(_)) = s.videoCodec { h264 = s.fileExtension == .mp4 }
            return VideoCandidate(url: s.url, height: s.videoResolution ?? 0, isH264MP4: h264, hasAudio: s.includesAudioTrack)
        }
        let audio: [AudioCandidate] = streams.filter { $0.includesAudioTrack && !$0.includesVideoTrack }.map { s in
            var isAAC = false
            if case .some(.mp4a(_)) = s.audioCodec { isAAC = s.fileExtension == .m4a }
            return AudioCandidate(
                url: s.url,
                itag: StreamSelector.queryValue("itag", in: s.url).flatMap { Int($0) } ?? 0,
                bitrateBps: s.averageBitrate ?? s.bitrate ?? 0,
                isAAC: isAAC,
                mimeType: s.mimeType
            )
        }
        let result = VideoSelector.sources(hls: hls, video: video, audio: audio, maxHeight: maxHeight)
        guard !result.isEmpty else { throw SonoraError.noVideoStream }
        // Some videos only serve after a short wait (preroll-ad timing).
        if let first = streams.first(where: \.includesVideoTrack) { try? await first.waitUntilAvailable() }
        return result
    }

    /// Builds the AVPlayerItem for a source. Composite sources load both remote assets first.
    @MainActor
    static func makeItem(_ source: VideoSource, maxHeight: Int) async throws -> AVPlayerItem {
        let item: AVPlayerItem
        switch source {
        case .hls(let url):
            item = AVPlayerItem(url: url)
        case .muxed(let url, _):
            item = AVPlayerItem(url: url)
        case .composite(let videoURL, let audioURL, _):
            let videoAsset = AVURLAsset(url: videoURL)
            let audioAsset = AVURLAsset(url: audioURL)
            guard let videoTrack = try await videoAsset.loadTracks(withMediaType: .video).first,
                  let audioTrack = try await audioAsset.loadTracks(withMediaType: .audio).first else {
                throw SonoraError.noVideoStream
            }
            let videoLength = try await videoAsset.load(.duration)
            let audioLength = try await audioAsset.load(.duration)
            let length = CMTimeMinimum(videoLength, audioLength)
            let range = CMTimeRange(start: .zero, duration: length)
            let composition = AVMutableComposition()
            let v = composition.addMutableTrack(withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid)
            try v?.insertTimeRange(range, of: videoTrack, at: .zero)
            v?.preferredTransform = try await videoTrack.load(.preferredTransform)
            let a = composition.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)
            try a?.insertTimeRange(range, of: audioTrack, at: .zero)
            item = AVPlayerItem(asset: composition)
        }
        // Caps HLS adaptive quality at the chosen resolution.
        item.preferredMaximumResolution = CGSize(width: CGFloat(maxHeight) * 16 / 9, height: CGFloat(maxHeight))
        return item
    }
}
