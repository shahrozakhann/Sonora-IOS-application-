import Foundation
import Observation

/// A paged list loaded from the signed-in YouTube account.
struct RemoteList: Sendable {
    var tracks: [Track] = []
    var loading = false
    var loadingMore = false
    var error: String?
    var continuation: String?
    var loaded = false
}

enum YouTubeSection: String, CaseIterable, Identifiable {
    case history = "History", liked = "Liked", playlists = "Playlists"
    var id: String { rawValue }
}

@MainActor
@Observable
final class YouTubeLibraryModel {
    var history = RemoteList()
    var liked = RemoteList()
    var playlists: [YouTubeAuthAPI.Playlist] = []
    var playlistsLoading = false
    var playlistsError: String?
    var playlistsLoaded = false
    var openPlaylists: [String: RemoteList] = [:]

    @ObservationIgnored private let account: YouTubeAccount

    init() {
        account = YouTubeAccount.shared
        if account.isSignedIn {
            load(.history)
            if account.profile == nil { refreshProfile() }
        }
    }

    func onSignedIn(cookies: String) {
        account.saveSession(cookies)
        history = RemoteList(); liked = RemoteList()
        playlists = []; playlistsLoaded = false; playlistsError = nil; openPlaylists = [:]
        refreshProfile()
        load(.history)
    }

    func signOut() {
        account.signOut()
        history = RemoteList(); liked = RemoteList()
        playlists = []; playlistsLoaded = false; playlistsError = nil; openPlaylists = [:]
    }

    private func refreshProfile() {
        guard let cookies = account.cookieHeader else { return }
        Task {
            if let profile = try? await YouTubeAuthAPI.profile(cookies: cookies) { account.saveProfile(profile) }
        }
    }

    /// Loads a section the first time it's shown, or again with `force`.
    func load(_ section: YouTubeSection, force: Bool = false) {
        guard let cookies = account.cookieHeader else { return }
        switch section {
        case .history:
            guard !history.loading, force || !history.loaded else { return }
            history.loading = true; history.error = nil
            Task {
                do {
                    let page = try await YouTubeAuthAPI.history(cookies: cookies)
                    history = RemoteList(tracks: page.tracks, continuation: page.continuation, loaded: true)
                } catch { history = RemoteList(error: error.localizedDescription, loaded: true) }
            }
        case .liked:
            guard !liked.loading, force || !liked.loaded else { return }
            liked.loading = true; liked.error = nil
            Task {
                do {
                    let page = try await YouTubeAuthAPI.liked(cookies: cookies)
                    liked = RemoteList(tracks: page.tracks, continuation: page.continuation, loaded: true)
                } catch { liked = RemoteList(error: error.localizedDescription, loaded: true) }
            }
        case .playlists:
            guard !playlistsLoading, force || !playlistsLoaded else { return }
            playlistsLoading = true; playlistsError = nil
            Task {
                do { playlists = try await YouTubeAuthAPI.playlists(cookies: cookies) }
                catch { playlistsError = error.localizedDescription }
                playlistsLoading = false
                playlistsLoaded = true
            }
        }
    }

    func loadMore(_ section: YouTubeSection) {
        guard let cookies = account.cookieHeader else { return }
        switch section {
        case .history:
            guard let token = history.continuation, !history.loadingMore else { return }
            history.loadingMore = true
            Task {
                let page = try? await YouTubeAuthAPI.history(cookies: cookies, continuation: token)
                history = merged(history, with: page)
            }
        case .liked:
            guard let token = liked.continuation, !liked.loadingMore else { return }
            liked.loadingMore = true
            Task {
                let page = try? await YouTubeAuthAPI.liked(cookies: cookies, continuation: token)
                liked = merged(liked, with: page)
            }
        case .playlists:
            break
        }
    }

    func openPlaylist(_ id: String) {
        guard let cookies = account.cookieHeader, openPlaylists[id]?.loaded != true else { return }
        openPlaylists[id] = RemoteList(loading: true)
        Task {
            do {
                let page = try await YouTubeAuthAPI.playlist(id, cookies: cookies)
                openPlaylists[id] = RemoteList(tracks: page.tracks, continuation: page.continuation, loaded: true)
            } catch { openPlaylists[id] = RemoteList(error: error.localizedDescription, loaded: true) }
        }
    }

    func loadMorePlaylist(_ id: String) {
        guard let cookies = account.cookieHeader, var list = openPlaylists[id],
              let token = list.continuation, !list.loadingMore else { return }
        list.loadingMore = true
        openPlaylists[id] = list
        Task {
            let page = try? await YouTubeAuthAPI.playlist(id, cookies: cookies, continuation: token)
            if let current = openPlaylists[id] { openPlaylists[id] = merged(current, with: page) }
        }
    }

    private func merged(_ list: RemoteList, with page: YouTubeAuthAPI.Page?) -> RemoteList {
        var out = list
        out.loadingMore = false
        guard let page else { out.continuation = nil; return out }
        let known = Set(list.tracks.map(\.id))
        let fresh = page.tracks.filter { !known.contains($0.id) }
        out.tracks += fresh
        out.continuation = fresh.isEmpty ? nil : page.continuation
        return out
    }
}
