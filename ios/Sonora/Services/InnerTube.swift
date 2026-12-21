import Foundation

/// Minimal client for YouTube's internal "InnerTube" API: search, continuation, suggestions and radio.
/// Parsing walks the JSON tree looking for known renderer names, so it survives most layout changes.
enum InnerTube {
    // Client versions and the "songs" filter mirror NewPipeExtractor v0.27.1.
    static let webRemixVersion = "1.20260804.16.00"
    static let webVersion = "2.20260805.01.00"
    static let songsParams = "Eg-KAQwIARAAGAAgACgAMABqChAEEAUQAxAKEAk="
    static let videosParams = "EgIQAQ=="
    static let userAgent =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15"

    struct Page: Sendable {
        let tracks: [Track]
        let continuation: String?
    }

    enum Client: Sendable {
        case music, web
        var host: String { self == .music ? "music.youtube.com" : "www.youtube.com" }
        var name: String { self == .music ? "WEB_REMIX" : "WEB" }
        var nameID: String { self == .music ? "67" : "1" }
        var version: String { self == .music ? InnerTube.webRemixVersion : InnerTube.webVersion }
    }

    // MARK: - Requests

    static func search(_ query: String, scope: SearchScope) async throws -> Page {
        let client: Client = scope == .songs ? .music : .web
        let json = try await post(client, "search", body: [
            "query": query,
            "params": scope == .songs ? songsParams : videosParams,
        ])
        return parseSearch(json, client: client)
    }

    static func searchMore(token: String, scope: SearchScope) async throws -> Page {
        let client: Client = scope == .songs ? .music : .web
        let query = client == .music ? ["ctoken": token, "continuation": token, "type": "next"] : [:]
        let json = try await post(client, "search", body: ["continuation": token], query: query)
        return parseSearch(json, client: client)
    }

    /// YouTube Music "radio" for a track. The first item is usually the seed track itself.
    static func radio(for videoID: String) async throws -> [Track] {
        let json = try await post(.music, "next", body: [
            "videoId": videoID,
            "playlistId": "RDAMVM" + videoID,
            "isAudioOnly": true,
        ])
        return parseRadio(json)
    }

    /// Title and channel for a video id from YouTube's public oEmbed endpoint (one small request).
    /// Used when importing a shared playlist; duration isn't available there.
    static func oembed(_ videoID: String) async -> Track? {
        var comps = URLComponents(string: "https://www.youtube.com/oembed")!
        comps.queryItems = [
            URLQueryItem(name: "format", value: "json"),
            URLQueryItem(name: "url", value: "https://www.youtube.com/watch?v=\(videoID)"),
        ]
        guard let url = comps.url,
              let result = try? await URLSession.shared.data(from: url),
              (result.1 as? HTTPURLResponse)?.statusCode == 200,
              let json = try? JSONSerialization.jsonObject(with: result.0) as? [String: Any],
              let title = json["title"] as? String, !title.isEmpty else { return nil }
        let author = (json["author_name"] as? String ?? "").replacingOccurrences(of: " - Topic", with: "")
        return Track(id: videoID, title: title, artist: author, durationSec: 0,
                     thumbnailURL: URL(string: "https://i.ytimg.com/vi/\(videoID)/hqdefault.jpg"))
    }

    static func suggestions(_ query: String) async -> [String] {
        let q = query.trimmingCharacters(in: .whitespaces)
        guard !q.isEmpty else { return [] }
        var comps = URLComponents(string: "https://suggestqueries.google.com/complete/search")!
        comps.queryItems = [
            URLQueryItem(name: "client", value: "firefox"),
            URLQueryItem(name: "ds", value: "yt"),
            URLQueryItem(name: "hl", value: language),
            URLQueryItem(name: "q", value: q),
        ]
        guard let url = comps.url, let result = try? await URLSession.shared.data(from: url) else { return [] }
        let data = result.0
        let utf8 = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1) ?? ""
        guard let array = try? JSONSerialization.jsonObject(with: Data(utf8.utf8)) as? [Any],
              array.count > 1, let list = array[1] as? [String] else { return [] }
        return Array(list.prefix(10))
    }

    private static var language: String { Locale.current.language.languageCode?.identifier ?? "en" }
    private static var region: String { Locale.current.region?.identifier ?? "US" }

    private static func post(_ client: Client, _ endpoint: String, body: [String: Any], query: [String: String] = [:]) async throws -> Any {
        var comps = URLComponents(string: "https://\(client.host)/youtubei/v1/\(endpoint)")!
        comps.queryItems = [URLQueryItem(name: "prettyPrint", value: "false")]
            + query.map { URLQueryItem(name: $0.key, value: $0.value) }
        var request = URLRequest(url: comps.url!)
        request.httpMethod = "POST"
        var payload = body
        payload["context"] = ["client": [
            "clientName": client.name,
            "clientVersion": client.version,
            "hl": language,
            "gl": region,
        ]]
        request.httpBody = try JSONSerialization.data(withJSONObject: payload)
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue("https://\(client.host)", forHTTPHeaderField: "Origin")
        request.setValue("https://\(client.host)/", forHTTPHeaderField: "Referer")
        request.setValue(client.nameID, forHTTPHeaderField: "X-YouTube-Client-Name")
        request.setValue(client.version, forHTTPHeaderField: "X-YouTube-Client-Version")
        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw SonoraError.badResponse }
        guard http.statusCode == 200 else { throw SonoraError.http(http.statusCode) }
        return try JSONSerialization.jsonObject(with: data)
    }

    // MARK: - Parsing (pure; unit-tested)

    static func parseSearch(_ json: Any, client: Client) -> Page {
        let tracks: [Track]
        switch client {
        case .music: tracks = JSON.collect("musicResponsiveListItemRenderer", in: json).compactMap(parseMusicItem)
        case .web: tracks = JSON.collect("videoRenderer", in: json).compactMap(parseVideo)
        }
        let token = (JSON.collect("nextContinuationData", in: json).first?["continuation"] as? String)
            ?? (JSON.collect("continuationCommand", in: json).first?["token"] as? String)
        return Page(tracks: dedupe(tracks), continuation: token)
    }

    static func parseRadio(_ json: Any) -> [Track] {
        dedupe(JSON.collect("playlistPanelVideoRenderer", in: json).compactMap { r in
            guard let id = r["videoId"] as? String else { return nil }
            let groups = splitRuns(JSON.path(r, "longBylineText", "runs"))
            return Track(
                id: id,
                title: JSON.text(r["title"]) ?? "",
                artist: groups.first ?? "",
                durationSec: JSON.text(r["lengthText"]).flatMap(parseDuration) ?? 0,
                thumbnailURL: bestThumbnail(JSON.path(r, "thumbnail", "thumbnails"), videoID: id)
            )
        })
    }

    static func parseMusicItem(_ r: [String: Any]) -> Track? {
        guard let id = (JSON.path(r, "playlistItemData", "videoId") as? String)
                ?? (JSON.collect("watchEndpoint", in: r).first?["videoId"] as? String) else { return nil }
        let columns = r["flexColumns"] as? [Any] ?? []
        func column(_ i: Int) -> Any? {
            i < columns.count ? JSON.path(columns[i], "musicResponsiveListItemFlexColumnRenderer", "text") : nil
        }
        let title = JSON.text(column(0)) ?? ""
        let groups = splitRuns(JSON.path(column(1), "runs"))
        let kinds: Set<String> = ["Song", "Video", "Single", "EP", "Episode"]
        let artist = groups.first { !kinds.contains($0) && parseDuration($0) == nil } ?? ""
        let duration = groups.last.flatMap(parseDuration)
            ?? (JSON.text(JSON.path(r, "fixedColumns", 0, "musicResponsiveListItemFixedColumnRenderer", "text")).flatMap(parseDuration))
            ?? 0
        return Track(
            id: id, title: title, artist: artist, durationSec: duration,
            thumbnailURL: bestThumbnail(JSON.path(r, "thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails"), videoID: id)
        )
    }

    static func parseVideo(_ r: [String: Any]) -> Track? {
        guard let id = r["videoId"] as? String,
              let length = JSON.text(r["lengthText"]), let duration = parseDuration(length) else { return nil } // no length = live
        return Track(
            id: id,
            title: JSON.text(r["title"]) ?? "",
            artist: JSON.text(r["ownerText"]) ?? JSON.text(r["longBylineText"]) ?? "",
            durationSec: duration,
            thumbnailURL: bestThumbnail(JSON.path(r, "thumbnail", "thumbnails"), videoID: id)
        )
    }

    /// Splits runs on " • " separators: ["Artist A", " & ", "Artist B", " • ", "Album", " • ", "3:12"] → ["Artist A & Artist B", "Album", "3:12"].
    static func splitRuns(_ runs: Any?) -> [String] {
        let texts = (runs as? [[String: Any]] ?? []).compactMap { $0["text"] as? String }
        var groups: [String] = [], current = ""
        for t in texts {
            if t.trimmingCharacters(in: .whitespaces) == "•" {
                if !current.isEmpty { groups.append(current.trimmingCharacters(in: .whitespaces)) }
                current = ""
            } else { current += t }
        }
        if !current.isEmpty { groups.append(current.trimmingCharacters(in: .whitespaces)) }
        return groups
    }

    /// Largest thumbnail; YouTube Music artwork is upscaled to 544 px, video thumbnails use hqdefault.
    static func bestThumbnail(_ thumbs: Any?, videoID: String) -> URL? {
        let list = thumbs as? [[String: Any]] ?? []
        let best = list.max { ($0["width"] as? Int ?? 0) < ($1["width"] as? Int ?? 0) }
        guard var url = best?["url"] as? String else {
            return URL(string: "https://i.ytimg.com/vi/\(videoID)/hqdefault.jpg")
        }
        if url.hasPrefix("//") { url = "https:" + url }
        if url.contains("i.ytimg.com/vi") { return URL(string: "https://i.ytimg.com/vi/\(videoID)/hqdefault.jpg") }
        if let r = url.range(of: #"=w\d+-h\d+.*$"#, options: .regularExpression) {
            url.replaceSubrange(r, with: "=w544-h544-l90-rj")
        }
        return URL(string: url)
    }

    private static func dedupe(_ tracks: [Track]) -> [Track] {
        var seen = Set<String>()
        return tracks.filter { seen.insert($0.id).inserted }
    }
}

/// Helpers for walking untyped JSON.
enum JSON {
    /// All objects stored under `key`, anywhere in the tree, in document order for arrays.
    static func collect(_ key: String, in object: Any) -> [[String: Any]] {
        var out: [[String: Any]] = []
        walk(object, key, &out)
        return out
    }

    private static func walk(_ object: Any, _ key: String, _ out: inout [[String: Any]]) {
        if let dict = object as? [String: Any] {
            if let match = dict[key] as? [String: Any] { out.append(match) }
            for (k, v) in dict where k != key { walk(v, key, &out) }
        } else if let array = object as? [Any] {
            for v in array { walk(v, key, &out) }
        }
    }

    /// Like `collect`, for several keys at once, returning which key matched. Array order is kept;
    /// sibling keys in one object have no defined order.
    static func collectTagged(_ keys: Set<String>, in object: Any) -> [(key: String, value: [String: Any])] {
        var out: [(key: String, value: [String: Any])] = []
        walkTagged(object, keys, &out)
        return out
    }

    private static func walkTagged(_ object: Any, _ keys: Set<String>, _ out: inout [(key: String, value: [String: Any])]) {
        if let dict = object as? [String: Any] {
            for (k, v) in dict {
                if keys.contains(k), let match = v as? [String: Any] { out.append((k, match)) } else { walkTagged(v, keys, &out) }
            }
        } else if let array = object as? [Any] {
            for v in array { walkTagged(v, keys, &out) }
        }
    }

    /// Follows a path of dictionary keys (String) and array indices (Int).
    static func path(_ object: Any?, _ components: Any...) -> Any? {
        var current = object
        for c in components {
            if let key = c as? String { current = (current as? [String: Any])?[key] }
            else if let index = c as? Int, let array = current as? [Any], index < array.count { current = array[index] }
            else { return nil }
        }
        return current
    }

    /// Text of a `{simpleText}` or `{runs: [{text}]}` object.
    static func text(_ object: Any?) -> String? {
        guard let dict = object as? [String: Any] else { return nil }
        if let simple = dict["simpleText"] as? String { return simple }
        if let content = dict["content"] as? String { return content }
        let runs = (dict["runs"] as? [[String: Any]] ?? []).compactMap { $0["text"] as? String }
        return runs.isEmpty ? nil : runs.joined()
    }
}
