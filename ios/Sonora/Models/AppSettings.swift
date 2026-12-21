import Foundation
import Observation

enum AudioQuality: String, CaseIterable, Identifiable, Sendable {
    case best, balanced, dataSaver
    var id: String { rawValue }
    var label: String {
        switch self {
        case .best: return "Highest available"
        case .balanced: return "Balanced"
        case .dataSaver: return "Data saver"
        }
    }
    var detail: String {
        switch self {
        case .best: return "Highest-bitrate AAC stream (usually 128 kbps, 256 kbps when YouTube offers it)"
        case .balanced: return "Best stream at or below ~130 kbps"
        case .dataSaver: return "Lowest bitrate (~48 kbps HE-AAC), for mobile data"
        }
    }
}

enum SearchScope: String, CaseIterable, Identifiable, Sendable {
    case songs, videos
    var id: String { rawValue }
    var label: String { self == .songs ? "Songs" : "All videos" }
}

enum VideoQuality: Int, CaseIterable, Identifiable, Sendable {
    case p360 = 360, p480 = 480, p720 = 720, p1080 = 1080
    var id: Int { rawValue }
    var label: String {
        switch self {
        case .p360: return "360p (data saver)"
        case .p480: return "480p"
        case .p720: return "720p HD"
        case .p1080: return "1080p Full HD"
        }
    }
}

/// App look: follow the phone, or always dark / always light.
enum Appearance: String, CaseIterable, Identifiable, Sendable {
    case system, dark, light
    var id: String { rawValue }
    var label: String {
        switch self {
        case .system: return "System"
        case .dark: return "Dark"
        case .light: return "Light"
        }
    }
    var systemImage: String {
        switch self {
        case .system: return "circle.lefthalf.filled"
        case .dark: return "moon.fill"
        case .light: return "sun.max.fill"
        }
    }
}

@MainActor
@Observable
final class AppSettings {
    static let shared = AppSettings()
    @ObservationIgnored private let defaults = UserDefaults.standard

    var quality: AudioQuality { didSet { defaults.set(quality.rawValue, forKey: "quality") } }
    var sponsorBlock: Bool { didSet { defaults.set(sponsorBlock, forKey: "sponsorBlock") } }
    var autoplayRelated: Bool { didSet { defaults.set(autoplayRelated, forKey: "autoplayRelated") } }
    var matchSampleRate: Bool { didSet { defaults.set(matchSampleRate, forKey: "matchSampleRate") } }
    var remoteFallback: Bool { didSet { defaults.set(remoteFallback, forKey: "remoteFallback") } }
    var searchScope: SearchScope { didSet { defaults.set(searchScope.rawValue, forKey: "searchScope") } }
    var videoQuality: VideoQuality { didSet { defaults.set(videoQuality.rawValue, forKey: "videoQuality") } }
    /// Sort new songs by mood automatically on Wi-Fi.
    var autoMood: Bool { didSet { defaults.set(autoMood, forKey: "autoMood") } }
    var appearance: Appearance { didSet { defaults.set(appearance.rawValue, forKey: "appearance") } }

    private init() {
        let d = UserDefaults.standard
        quality = AudioQuality(rawValue: d.string(forKey: "quality") ?? "") ?? .best
        sponsorBlock = d.object(forKey: "sponsorBlock") as? Bool ?? true
        autoplayRelated = d.object(forKey: "autoplayRelated") as? Bool ?? true
        matchSampleRate = d.object(forKey: "matchSampleRate") as? Bool ?? true
        remoteFallback = d.object(forKey: "remoteFallback") as? Bool ?? false
        searchScope = SearchScope(rawValue: d.string(forKey: "searchScope") ?? "") ?? .songs
        videoQuality = VideoQuality(rawValue: d.integer(forKey: "videoQuality")) ?? .p720
        autoMood = d.object(forKey: "autoMood") as? Bool ?? true
        appearance = Appearance(rawValue: d.string(forKey: "appearance") ?? "") ?? .dark
    }
}
