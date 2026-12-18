import SwiftUI

@main
struct SonoraApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @State private var player = PlayerModel()
    @State private var youtube = YouTubeLibraryModel()
    @State private var sheets = Sheets()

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
                .environment(sheets)
                .preferredColorScheme(.dark)
                .tint(.neon)
                .font(.inter(17))
                // sonora://play?v=VIDEO_ID, or any YouTube link handed to the app (e.g. from a Shortcut).
                .onOpenURL { url in player.playFromLink(url.absoluteString) }
        }
    }
}
