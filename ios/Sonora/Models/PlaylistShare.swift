import Foundation

/// Playlist sharing without a server; same format as Android. A shared playlist is a normal message
/// with YouTube "watch_videos" links (up to 50 ids each) plus a `sonora=<name>` tag:
///
///   https://www.youtube.com/watch_videos?video_ids=ID1,ID2,…&sonora=Gym
///
/// Sonora reads the ids back and fetches each song's details; without Sonora the link plays on YouTube.
enum PlaylistShare {
    static let maxPerLink = 50
    static let defaultName = "Shared playlist"

    struct Shared: Identifiable, Hashable, Sendable {
        let name: String
        let ids: [String]
        var id: String { name + "|" + ids.joined(separator: ",") }
    }

    /// One link per 50 songs.
    static func links(name: String, ids: [String]) -> [String] {
        var seen = Set<String>()
        let unique = ids.filter { seen.insert($0).inserted }
        return stride(from: 0, to: unique.count, by: maxPerLink).map { start in
            let chunk = unique[start..<min(start + maxPerLink, unique.count)]
            return "https://www.youtube.com/watch_videos?video_ids=\(chunk.joined(separator: ","))&sonora=\(encode(name))"
        }
    }

    /// The text that goes into the share sheet.
    static func message(name: String, tracks: [Track]) -> String {
        var lines = ["🎵 “\(name)” · \(tracks.count) song\(tracks.count == 1 ? "" : "s") · shared from Sonora"]
        for (i, t) in tracks.prefix(10).enumerated() {
            lines.append("\(i + 1). \(t.title)" + (t.artist.isEmpty ? "" : " — \(t.artist)"))
        }
        if tracks.count > 10 { lines.append("…and \(tracks.count - 10) more") }
        lines.append("")
        let all = links(name: name, ids: tracks.map(\.id))
        for (i, link) in all.enumerated() { lines.append(all.count == 1 ? link : "Part \(i + 1): \(link)") }
        lines.append("")
        lines.append("Have Sonora? Copy this message, then Library → Playlists → Import shared playlist. No Sonora? The link plays on YouTube.")
        return lines.joined(separator: "\n")
    }

    /// Finds a shared playlist in any text: Sonora share links (all parts merged, in order), or else
    /// two or more ordinary YouTube links. A single ordinary link is not a playlist (nil).
    static func parse(_ text: String) -> Shared? {
        var name: String?
        var ids: [String] = []
        var seen = Set<String>()
        func add(_ id: String) { if seen.insert(id).inserted { ids.append(id) } }

        for var link in matches(#"https?://(?:www\.|m\.)?youtube\.com/watch_videos\?\S+"#, in: text, group: 0) {
            while let last = link.last, ".,)!?\"'”".contains(last) { link.removeLast() }
            guard let q = link.firstIndex(of: "?") else { continue }
            let query = link[link.index(after: q)...].split(separator: "#", maxSplits: 1).first.map(String.init) ?? ""
            for pair in query.split(separator: "&") {
                let key = pair.split(separator: "=", maxSplits: 1).first.map(String.init) ?? ""
                let value = pair.contains("=") ? decode(String(pair[pair.index(after: pair.firstIndex(of: "=")!)...])) : ""
                switch key {
                case "video_ids":
                    value.split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }.filter(isVideoID).forEach(add)
                case "sonora":
                    let trimmed = value.trimmingCharacters(in: .whitespaces)
                    if name == nil, !trimmed.isEmpty { name = String(trimmed.prefix(80)) }
                default:
                    break
                }
            }
        }
        if ids.isEmpty {
            let single = #"(?:youtube\.com/(?:watch\?(?:\S*?&)?v=|shorts/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})"#
            matches(single, in: text, group: 1).forEach(add)
            guard ids.count >= 2 else { return nil }
        }
        return Shared(name: name ?? defaultName, ids: ids)
    }

    /// Stand-in for a song whose details couldn't be fetched (still playable).
    static func placeholder(_ id: String) -> Track {
        Track(id: id, title: "YouTube video", artist: "", durationSec: 0,
              thumbnailURL: URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg"))
    }

    private static func isVideoID(_ s: String) -> Bool {
        s.count == 11 && s.allSatisfy { $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-" || $0 == "_") }
    }

    private static func matches(_ pattern: String, in text: String, group: Int) -> [String] {
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        return regex.matches(in: text, range: NSRange(text.startIndex..., in: text)).compactMap { m in
            Range(m.range(at: group), in: text).map { String(text[$0]) }
        }
    }

    /// Strict RFC 3986 "unreserved" characters only, so links survive any chat app.
    private static let unreserved = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")

    private static func encode(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: unreserved) ?? s }

    /// Accepts both %20 (iOS) and + (Android) for spaces.
    private static func decode(_ s: String) -> String {
        let spaced = s.replacingOccurrences(of: "+", with: " ")
        return spaced.removingPercentEncoding ?? spaced
    }
}
