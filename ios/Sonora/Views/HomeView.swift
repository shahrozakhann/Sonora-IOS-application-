import SwiftUI

struct HomeView: View {
    var goToSearch: () -> Void
    @Environment(PlayerModel.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(YouTubeAccount.self) private var account
    @Environment(YouTubeLibraryModel.self) private var youtube
    @Environment(PlaylistStore.self) private var playlists
    @Environment(DownloadStore.self) private var downloads
    @State private var quickPicks: [Track] = []

    var body: some View {
        List {
            Text("NO ADS · BACKGROUND · OFFLINE")
                .font(.inter(11, .semibold))
                .foregroundStyle(Color.neon)
                .padding(.horizontal, 10).padding(.vertical, 4)
                .overlay(Capsule().stroke(Color.neon, lineWidth: 1))
                .listRowSeparator(.hidden)

            if library.history.isEmpty && library.favorites.isEmpty && youtubeHistory.isEmpty {
                VStack(spacing: 12) {
                    Image(systemName: "waveform").font(.system(size: 44)).foregroundStyle(Color.accentColor)
                    Text("Nothing played yet").font(.grotesk(17))
                    Text("Search for a song, or copy a YouTube link and paste it in Search.")
                        .multilineTextAlignment(.center).foregroundStyle(.secondary)
                    Button("Search", systemImage: "magnifyingglass", action: goToSearch).buttonStyle(.borderedProminent)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 32)
                .listRowSeparator(.hidden)
            }

            if !library.history.isEmpty {
                Section {
                    CardRow(tracks: Array(library.history.prefix(15))) { i in
                        player.play(Array(library.history.prefix(15)), startAt: i)
                    }
                    .listRowInsets(EdgeInsets())
                    .listRowSeparator(.hidden)
                } header: { SectionTitle("Recently played") }
            }

            if !youtubeHistory.isEmpty {
                Section {
                    CardRow(tracks: Array(youtubeHistory.prefix(15))) { i in player.play(youtubeHistory, startAt: i) }
                        .listRowInsets(EdgeInsets())
                        .listRowSeparator(.hidden)
                } header: { SectionTitle("From your YouTube history") }
            }

            HomeMoodRow(tracks: moodLibrary(library: library, playlists: playlists, downloads: downloads))

            if !quickPicks.isEmpty {
                Section {
                    ForEach(Array(quickPicks.enumerated()), id: \.element.id) { i, t in
                        TrackRow(track: t, isCurrent: t.id == player.current?.id) { player.play(quickPicks, startAt: i) }
                    }
                } header: { SectionTitle("Quick picks") }
            }

            if !library.favorites.isEmpty {
                Section {
                    CardRow(tracks: Array(library.favorites.prefix(15))) { i in
                        player.play(library.favorites, startAt: i)
                    }
                    .listRowInsets(EdgeInsets())
                    .listRowSeparator(.hidden)
                } header: { SectionTitle("Favourites") }
            }
        }
        .listStyle(.plain)
        .navigationTitle(greeting)
        .task(id: library.history.first?.id) { await loadQuickPicks() }
        .refreshable { await loadQuickPicks() }
    }

    private var youtubeHistory: [Track] { account.isSignedIn ? youtube.history.tracks : [] }

    private var greeting: String {
        switch Calendar.current.component(.hour, from: Date()) {
        case 5..<12: return "Good morning"
        case 12..<18: return "Good afternoon"
        default: return "Good evening"
        }
    }

    private func loadQuickPicks() async {
        guard let seed = library.history.first ?? library.favorites.first else { return }
        let radio = (try? await InnerTube.radio(for: seed.id)) ?? []
        quickPicks = Array(radio.filter { $0.id != seed.id }.prefix(20))
    }
}

struct SectionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View {
        NeonHeader(text)
    }
}
