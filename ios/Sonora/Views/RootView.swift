import SwiftUI

struct RootView: View {
    @Environment(PlayerModel.self) private var player
    @Environment(AppSettings.self) private var settings
    @Environment(LibraryStore.self) private var library
    @Environment(PlaylistStore.self) private var playlists
    @Environment(DownloadStore.self) private var downloads
    @Environment(MoodAnalyzer.self) private var analyzer
    @State private var tab: AppTab = .home

    enum AppTab: Hashable { case home, search, library, settings }

    private var moodKey: [String] {
        moodLibrary(library: library, playlists: playlists, downloads: downloads).map(\.id)
            + [settings.autoMood ? "auto" : "off", analyzer.onUnmeteredNetwork ? "wifi" : "cell"]
    }

    var body: some View {
        @Bindable var player = player
        TabView(selection: $tab) {
            NavigationStack { HomeView(goToSearch: { tab = .search }) }
                .withMiniPlayer()
                .tabItem { Label("Home", systemImage: "house.fill") }
                .tag(AppTab.home)
            NavigationStack { SearchView() }
                .withMiniPlayer()
                .tabItem { Label("Search", systemImage: "magnifyingglass") }
                .tag(AppTab.search)
            NavigationStack { LibraryView() }
                .withMiniPlayer()
                .tabItem { Label("Library", systemImage: "music.note.list") }
                .tag(AppTab.library)
            NavigationStack { SettingsView() }
                .withMiniPlayer()
                .tabItem { Label("Settings", systemImage: "gearshape.fill") }
                .tag(AppTab.settings)
        }
        .sheet(isPresented: $player.showNowPlaying) { NowPlayingView() }
        .sonoraSheets(active: !player.showNowPlaying)
        // Sort new songs by mood: downloaded ones anytime (no data), the rest only on Wi-Fi.
        .task(id: moodKey) {
            try? await Task.sleep(for: .seconds(3))
            guard settings.autoMood else { return }
            let pending = analyzer.pending(moodLibrary(library: library, playlists: playlists, downloads: downloads))
            let downloaded = Set(downloads.doneTracks.map(\.id))
            let now = analyzer.onUnmeteredNetwork ? pending : pending.filter { downloaded.contains($0.id) }
            if !now.isEmpty { analyzer.analyze(now) }
        }
        .overlay(alignment: .top) { ToastView(message: $player.message) }
    }
}

private struct MiniPlayerInset: ViewModifier {
    func body(content: Content) -> some View {
        content.safeAreaInset(edge: .bottom, spacing: 0) { MiniPlayerView() }
    }
}

extension View {
    func withMiniPlayer() -> some View { modifier(MiniPlayerInset()) }
}

/// Short-lived banner for player messages ("Added to queue", "Skipped intro", errors).
struct ToastView: View {
    @Binding var message: String?

    var body: some View {
        if let message {
            Text(message)
                .font(.inter(15, .medium))
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(.thinMaterial, in: Capsule())
                .padding(.top, 8)
                .transition(.move(edge: .top).combined(with: .opacity))
                .task(id: message) {
                    try? await Task.sleep(for: .seconds(3))
                    withAnimation { self.message = nil }
                }
                .onTapGesture { withAnimation { self.message = nil } }
        }
    }
}
