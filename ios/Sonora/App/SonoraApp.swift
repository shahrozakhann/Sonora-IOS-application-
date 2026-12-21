import SwiftUI

@main
struct SonoraApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var player = PlayerModel()
    @State private var youtube = YouTubeLibraryModel()

    init() { Theme.applyAppearance() }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(player)
                .environment(AppSettings.shared)
                .environment(LibraryStore.shared)
                .environment(EQSettings.shared)
                .environment(YouTubeAccount.shared)
                .environment(youtube)
                .environment(PlaylistStore.shared)
                .environment(DownloadStore.shared)
                .environment(MoodStore.shared)
                .environment(MoodAnalyzer.shared)
                .environment(Sheets.shared)
                .modifier(FollowAppearance())
                .tint(.neon)
                .font(.inter(17))
                // sonora://play?v=VIDEO_ID, or any YouTube link handed to the app (e.g. from a Shortcut).
                .onOpenURL { url in player.playFromLink(url.absoluteString) }
        }
    }
}

/// Dark, light or follow the phone, as chosen in Settings → Appearance.
@MainActor
private struct FollowAppearance: ViewModifier {
    func body(content: Content) -> some View {
        let appearance = AppSettings.shared.appearance
        return content
            .preferredColorScheme(appearance.colorScheme)
            .onAppear { Theme.apply(appearance) }
            .onChange(of: appearance) { _, new in Theme.apply(new) }
    }
}
