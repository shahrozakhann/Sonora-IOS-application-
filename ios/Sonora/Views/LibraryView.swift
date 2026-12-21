import SwiftUI

struct LibraryView: View {
    @Environment(PlayerModel.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(PlaylistStore.self) private var playlists
    @Environment(DownloadStore.self) private var downloads
    @State private var section: Shelf = .favorites

    enum Shelf: String, CaseIterable, Identifiable {
        case favorites = "Favourites", playlists = "Playlists", moods = "Moods", downloads = "Downloads",
             history = "History", youtube = "YouTube"
        var id: String { rawValue }
    }

    private var tracks: [Track] { section == .favorites ? library.favorites : library.history }

    var body: some View {
        List {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Shelf.allCases) { s in Pill(title: s.rawValue, selected: section == s) { section = s } }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 4)
            }
            .listRowInsets(EdgeInsets())
            .listRowSeparator(.hidden)

            switch section {
            case .youtube: YouTubeLibrarySection()
            case .playlists: PlaylistsSection()
            case .moods: MoodsSection(tracks: moodLibrary(library: library, playlists: playlists, downloads: downloads))
            case .downloads: DownloadsSection()
            case .favorites, .history: trackList
            }
        }
        .listStyle(.plain)
        .navigationTitle("Library")
        .toolbar {
            if section == .history && !library.history.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Clear", role: .destructive) { library.clearHistory() }
                }
            }
        }
    }

    @ViewBuilder private var trackList: some View {
        if tracks.isEmpty {
            Text(section == .favorites
                 ? "Tap ♡ in the player or a song's menu to save favourites."
                 : "Songs you play show up here.")
                .foregroundStyle(.secondary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 32)
                .listRowSeparator(.hidden)
        } else {
            HStack(spacing: 10) {
                Button { player.play(tracks) } label: { Label("Play all", systemImage: "play.fill").font(.inter(15, .semibold)) }
                    .buttonStyle(.borderedProminent).tint(.neonFill).foregroundStyle(.black)
                Button { player.playShuffled(tracks) } label: { Label("Shuffle", systemImage: "shuffle").font(.inter(15, .semibold)) }
                    .buttonStyle(.bordered)
            }
            .listRowSeparator(.hidden)

            ForEach(Array(tracks.enumerated()), id: \.element.id) { i, t in
                TrackRow(track: t, isCurrent: t.id == player.current?.id) { player.play(tracks, startAt: i) }
            }
            .onDelete { offsets in
                if section == .favorites { library.removeFavorites(at: offsets) } else { library.removeHistory(at: offsets) }
            }
        }
    }
}
