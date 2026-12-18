import Foundation

/// One playable piece of audio, identified by its YouTube video id.
struct Track: Codable, Hashable, Identifiable, Sendable {
    let id: String
    var title: String
    var artist: String
    var durationSec: Int
    var thumbnailURL: URL?

    var watchURL: URL { URL(string: "https://www.youtube.com/watch?v=\(id)")! }
}

enum SonoraError: LocalizedError {
    case http(Int)
    case badResponse
    case noAudioStream
    case notAYouTubeLink
    case noVideoStream
    case videoFailed(String?)
    case notSignedIn
    case sessionExpired

    var errorDescription: String? {
        switch self {
        case .http(let code): return "Server returned HTTP \(code)"
        case .badResponse: return "Unexpected response from server"
        case .noAudioStream: return "No playable audio stream for this video"
        case .notAYouTubeLink: return "That doesn't look like a YouTube link"
        case .noVideoStream: return "No playable video stream for this video"
        case .videoFailed(let reason): return "Video couldn't start" + (reason.map { ": \($0)" } ?? "")
        case .notSignedIn: return "Not signed in to YouTube"
        case .sessionExpired: return "Your YouTube sign-in expired. Please sign in again."
        }
    }
}

func formatDuration(_ seconds: Double) -> String {
    guard seconds.isFinite, seconds > 0 else { return "--:--" }
    let total = Int(seconds.rounded(.down))
    let h = total / 3600, m = (total % 3600) / 60, s = total % 60
    return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
}

/// "3:45" or "1:02:03" → seconds.
func parseDuration(_ text: String) -> Int? {
    let parts = text.trimmingCharacters(in: .whitespaces).split(separator: ":").map { Int($0) }
    guard !parts.isEmpty, parts.count <= 3, parts.allSatisfy({ $0 != nil }) else { return nil }
    return parts.compactMap { $0 }.reduce(0) { $0 * 60 + $1 }
}

enum YouTubeLink {
    /// Extracts an 11-character video id from youtube.com, youtu.be, music.youtube.com, shorts and sonora:// links.
    static func videoID(in text: String) -> String? {
        let pattern = #"(?:[?&]v=|youtu\.be/|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{11})"#
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
              let range = Range(match.range(at: 1), in: text) else { return nil }
        return String(text[range])
    }
}
