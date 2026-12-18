import CryptoKit
import Foundation

/// Signed-in requests to YouTube's web API (the same calls youtube.com makes) for your watch
/// history, liked videos and playlists. The session cookies are only attached to www.youtube.com.
enum YouTubeAuthAPI {
    static let origin = "https://www.youtube.com"

    struct Page: Sendable {
        let tracks: [Track]
        let continuation: String?
    }

    struct Playlist: Identifiable, Hashable, Sendable {
        let id: String
        let title: String
        let subtitle: String
        let thumbnailURL: URL?
    }

    // MARK: - Requests

    static func history(cookies: String, continuation: String? = nil) async throws -> Page {
        parseVideos(try await browse("FEhistory", continuation: continuation, cookies: cookies))
    }

    static func liked(cookies: String, continuation: String? = nil) async throws -> Page {
        parseVideos(try await browse("VLLL", continuation: continuation, cookies: cookies))
    }

    static func playlist(_ id: String, cookies: String, continuation: String? = nil) async throws -> Page {
        parseVideos(try await browse("VL" + id, continuation: continuation, cookies: cookies))
    }

    static func playlists(cookies: String) async throws -> [Playlist] {
        let lists = parsePlaylists(try await browse("FEplaylist_aggregation", continuation: nil, cookies: cookies))
        if !lists.isEmpty { return lists }
        return parsePlaylists(try await browse("FElibrary", continuation: nil, cookies: cookies))
    }

    static func profile(cookies: String) async throws -> YouTubeAccount.Profile? {
        parseProfile(try await post("account/account_menu", body: [:], cookies: cookies))
    }

    private static func browse(_ browseID: String, continuation: String?, cookies: String) async throws -> Any {
        let body: [String: Any] = continuation.map { ["continuation": $0] } ?? ["browseId": browseID]
        let json = try await post("browse", body: body, cookies: cookies)
        if JSON.path(json, "responseContext", "mainAppWebResponseContext", "loggedOut") as? Bool == true {
            throw SonoraError.sessionExpired
        }
        return json
    }

    private static func post(_ endpoint: String, body: [String: Any], cookies: String) async throws -> Any {
        var request = URLRequest(url: URL(string: "\(origin)/youtubei/v1/\(endpoint)?prettyPrint=false")!)
        request.httpMethod = "POST"
        var payload = body
        payload["context"] = ["client": [
            "clientName": "WEB",
            "clientVersion": InnerTube.webVersion,
            "hl": Locale.current.language.languageCode?.identifier ?? "en",
            "gl": Locale.current.region?.identifier ?? "US",
        ]]
        request.httpBody = try JSONSerialization.data(withJSONObject: payload)
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(InnerTube.userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(cookies, forHTTPHeaderField: "Cookie")
        request.setValue(origin, forHTTPHeaderField: "Origin")
        request.setValue(origin, forHTTPHeaderField: "X-Origin")
        request.setValue(origin + "/", forHTTPHeaderField: "Referer")
        request.setValue("0", forHTTPHeaderField: "X-Goog-AuthUser")
        request.setValue("1", forHTTPHeaderField: "X-YouTube-Client-Name")
        request.setValue(InnerTube.webVersion, forHTTPHeaderField: "X-YouTube-Client-Version")
        if let auth = authorization(cookies: parseCookies(cookies), origin: origin, now: Int(Date().timeIntervalSince1970)) {
            request.setValue(auth, forHTTPHeaderField: "Authorization")
        }
        // Our own cookie header only; don't mix in anything from the shared cookie store.
        request.httpShouldHandleCookies = false
        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw SonoraError.badResponse }
        if http.statusCode == 401 || http.statusCode == 403 { throw SonoraError.sessionExpired }
        guard http.statusCode == 200 else { throw SonoraError.http(http.statusCode) }
        return try JSONSerialization.jsonObject(with: data)
    }

    // MARK: - Auth (pure, unit-tested)

    static func parseCookies(_ header: String) -> [String: String] {
        var out: [String: String] = [:]
        for part in header.split(separator: ";") {
            guard let eq = part.firstIndex(of: "="), eq != part.startIndex else { continue }
            out[part[..<eq].trimmingCharacters(in: .whitespaces)] = part[part.index(after: eq)...].trimmingCharacters(in: .whitespaces)
        }
        return out
    }

    /// The SAPISIDHASH Authorization header youtube.com sends: `SAPISIDHASH <ts>_<sha1("ts sid origin")>`, etc.
    static func authorization(cookies: [String: String], origin: String, now: Int) -> String? {
        func hash(_ sid: String) -> String {
            Insecure.SHA1.hash(data: Data("\(now) \(sid) \(origin)".utf8)).map { String(format: "%02x", $0) }.joined()
        }
        var parts: [String] = []
        if let sid = cookies["SAPISID"] ?? cookies["__Secure-3PAPISID"] { parts.append("SAPISIDHASH \(now)_\(hash(sid))") }
        if let sid = cookies["__Secure-1PAPISID"] { parts.append("SAPISID1PHASH \(now)_\(hash(sid))") }
        if let sid = cookies["__Secure-3PAPISID"] { parts.append("SAPISID3PHASH \(now)_\(hash(sid))") }
        return parts.isEmpty ? nil : parts.joined(separator: " ")
    }

    // MARK: - Parsing (pure, unit-tested)

    private static let videoRenderers: Set<String> = [
        "videoRenderer", "compactVideoRenderer", "gridVideoRenderer", "playlistVideoRenderer", "lockupViewModel",
    ]
    private static let playlistRenderers: Set<String> = ["gridPlaylistRenderer", "playlistRenderer", "lockupViewModel"]

    static func parseVideos(_ json: Any) -> Page {
        var seen = Set<String>()
        let tracks = JSON.collectTagged(videoRenderers, in: json).compactMap { kind, r in
            kind == "lockupViewModel" ? parseLockupVideo(r) : parseVideoRenderer(r)
        }.filter { seen.insert($0.id).inserted }
        let token = JSON.collect("continuationItemRenderer", in: json).last
            .flatMap { JSON.path($0, "continuationEndpoint", "continuationCommand", "token") as? String }
        return Page(tracks: tracks, continuation: token)
    }

    private static func parseVideoRenderer(_ r: [String: Any]) -> Track? {
        guard let id = r["videoId"] as? String, !id.isEmpty else { return nil }
        let duration = (r["lengthSeconds"] as? String).flatMap { Int($0) }
            ?? JSON.text(r["lengthText"]).flatMap(parseDuration)
            ?? 0
        return Track(
            id: id,
            title: JSON.text(r["title"]) ?? "",
            artist: JSON.text(r["shortBylineText"]) ?? JSON.text(r["ownerText"]) ?? JSON.text(r["longBylineText"]) ?? "",
            durationSec: duration,
            thumbnailURL: URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg")
        )
    }

    private static func parseLockupVideo(_ r: [String: Any]) -> Track? {
        guard r["contentType"] as? String == "LOCKUP_CONTENT_TYPE_VIDEO",
              let id = r["contentId"] as? String, !id.isEmpty else { return nil }
        let meta = JSON.path(r, "metadata", "lockupMetadataViewModel")
        let artist = JSON.path(meta, "metadata", "contentMetadataViewModel", "metadataRows", 0, "metadataParts", 0, "text", "content") as? String
        let duration = JSON.collect("thumbnailBadgeViewModel", in: r)
            .lazy.compactMap { ($0["text"] as? String).flatMap(parseDuration) }.first ?? 0
        return Track(
            id: id,
            title: JSON.path(meta, "title", "content") as? String ?? "",
            artist: artist ?? "",
            durationSec: duration,
            thumbnailURL: URL(string: "https://i.ytimg.com/vi/\(id)/hqdefault.jpg")
        )
    }

    static func parsePlaylists(_ json: Any) -> [Playlist] {
        var seen = Set<String>()
        return JSON.collectTagged(playlistRenderers, in: json).compactMap { kind, r -> Playlist? in
            if kind == "lockupViewModel" {
                guard r["contentType"] as? String == "LOCKUP_CONTENT_TYPE_PLAYLIST",
                      let id = r["contentId"] as? String, !id.isEmpty else { return nil }
                let meta = JSON.path(r, "metadata", "lockupMetadataViewModel")
                let rows = JSON.path(meta, "metadata", "contentMetadataViewModel", "metadataRows") as? [Any] ?? []
                let subtitle = rows.flatMap { row -> [String] in
                    (JSON.path(row, "metadataParts") as? [Any] ?? []).compactMap { JSON.path($0, "text", "content") as? String }
                }.joined(separator: " • ")
                let sources = JSON.collect("image", in: r["contentImage"] as Any).first?["sources"] as? [[String: Any]]
                return Playlist(
                    id: id,
                    title: JSON.path(meta, "title", "content") as? String ?? "",
                    subtitle: subtitle,
                    thumbnailURL: (sources?.last?["url"] as? String).flatMap(URL.init(string:))
                )
            }
            guard let id = r["playlistId"] as? String, !id.isEmpty else { return nil }
            let thumbs = (JSON.path(r, "thumbnail", "thumbnails") ?? JSON.path(r, "thumbnails", 0, "thumbnails")) as? [[String: Any]]
            return Playlist(
                id: id,
                title: JSON.text(r["title"]) ?? "",
                subtitle: JSON.text(r["videoCountText"]) ?? JSON.text(r["videoCountShortText"]) ?? "",
                thumbnailURL: (thumbs?.last?["url"] as? String).flatMap(URL.init(string:))
            )
        }.filter { seen.insert($0.id).inserted }
    }

    static func parseProfile(_ json: Any) -> YouTubeAccount.Profile? {
        guard let header = JSON.collect("activeAccountHeaderRenderer", in: json).first,
              let name = JSON.text(header["accountName"]) else { return nil }
        let photos = JSON.path(header, "accountPhoto", "thumbnails") as? [[String: Any]]
        return YouTubeAccount.Profile(
            name: name,
            handle: JSON.text(header["channelHandle"]),
            avatarURL: (photos?.last?["url"] as? String).flatMap(URL.init(string:))
        )
    }
}
