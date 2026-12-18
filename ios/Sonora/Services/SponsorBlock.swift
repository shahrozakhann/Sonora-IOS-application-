import CryptoKit
import Foundation

/// Community-sourced segments (sponsor reads, intros, non-music talking) from sponsor.ajay.app.
/// Uses the hash-prefix endpoint so the server never learns which video is playing.
enum SponsorBlock {
    struct Segment: Hashable, Sendable {
        let start: Double
        let end: Double
        let category: String

        var label: String {
            switch category {
            case "music_offtopic": return "non-music section"
            case "selfpromo": return "self-promotion"
            case "interaction": return "subscribe reminder"
            default: return category
            }
        }
    }

    static let categories = ["music_offtopic", "sponsor", "selfpromo", "interaction", "intro", "outro"]

    static func segments(for videoID: String) async -> [Segment] {
        let hash = SHA256.hash(data: Data(videoID.utf8)).map { String(format: "%02x", $0) }.joined()
        var comps = URLComponents(string: "https://sponsor.ajay.app/api/skipSegments/\(hash.prefix(4))")!
        let categoriesJSON = (try? JSONSerialization.data(withJSONObject: categories)).flatMap { String(data: $0, encoding: .utf8) } ?? "[]"
        comps.queryItems = [URLQueryItem(name: "categories", value: categoriesJSON)]
        guard let url = comps.url,
              let result = try? await URLSession.shared.data(from: url),
              (result.1 as? HTTPURLResponse)?.statusCode == 200 else { return [] }
        return parse(result.0, videoID: videoID)
    }

    static func parse(_ data: Data, videoID: String) -> [Segment] {
        guard let all = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]],
              let entry = all.first(where: { $0["videoID"] as? String == videoID }),
              let segments = entry["segments"] as? [[String: Any]] else { return [] }
        return segments.compactMap { s in
            guard let range = s["segment"] as? [Double], range.count == 2, range[1] - range[0] >= 1 else { return nil }
            return Segment(start: range[0], end: range[1], category: s["category"] as? String ?? "")
        }.sorted { $0.start < $1.start }
    }
}
