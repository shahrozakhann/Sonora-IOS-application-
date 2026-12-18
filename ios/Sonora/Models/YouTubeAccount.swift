import Foundation
import Observation
import Security

/// The signed-in YouTube account. The session cookies from Google's sign-in page are the only
/// credential kept: in the iOS Keychain, readable only on this device (not synced to iCloud, not in
/// backups), and only ever sent to youtube.com.
@MainActor
@Observable
final class YouTubeAccount {
    static let shared = YouTubeAccount()

    struct Profile: Codable, Equatable, Sendable {
        let name: String
        let handle: String?
        let avatarURL: URL?
    }

    private(set) var isSignedIn: Bool
    private(set) var profile: Profile?
    /// The Cookie header for youtube.com requests, or nil when signed out.
    @ObservationIgnored private(set) var cookieHeader: String?

    private static let keychainKey = "youtube.session"
    private static let profileKey = "youtube.profile"

    private init() {
        let header = Keychain.read(Self.keychainKey).flatMap { String(data: $0, encoding: .utf8) }
        cookieHeader = header.flatMap { Self.hasSessionCookie($0) ? $0 : nil }
        isSignedIn = cookieHeader != nil
        profile = isSignedIn
            ? UserDefaults.standard.data(forKey: Self.profileKey).flatMap { try? JSONDecoder().decode(Profile.self, from: $0) }
            : nil
    }

    nonisolated static func hasSessionCookie(_ header: String) -> Bool {
        header.contains("SAPISID=") || header.contains("__Secure-3PAPISID=")
    }

    func saveSession(_ header: String) {
        guard Self.hasSessionCookie(header), Keychain.write(Data(header.utf8), for: Self.keychainKey) else { return }
        cookieHeader = header
        isSignedIn = true
        profile = nil
        UserDefaults.standard.removeObject(forKey: Self.profileKey)
    }

    func saveProfile(_ profile: Profile) {
        guard isSignedIn else { return }
        self.profile = profile
        UserDefaults.standard.set(try? JSONEncoder().encode(profile), forKey: Self.profileKey)
    }

    func signOut() {
        Keychain.delete(Self.keychainKey)
        UserDefaults.standard.removeObject(forKey: Self.profileKey)
        cookieHeader = nil
        profile = nil
        isSignedIn = false
    }
}

/// Minimal generic-password Keychain wrapper.
enum Keychain {
    private static let service = "com.sonora.music"

    private static func query(_ key: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: service,
         kSecAttrAccount as String: key]
    }

    @discardableResult
    static func write(_ data: Data, for key: String) -> Bool {
        SecItemDelete(query(key) as CFDictionary)
        var attributes = query(key)
        attributes[kSecValueData as String] = data
        attributes[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(attributes as CFDictionary, nil) == errSecSuccess
    }

    static func read(_ key: String) -> Data? {
        var q = query(key)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &result) == errSecSuccess else { return nil }
        return result as? Data
    }

    static func delete(_ key: String) {
        SecItemDelete(query(key) as CFDictionary)
    }
}
