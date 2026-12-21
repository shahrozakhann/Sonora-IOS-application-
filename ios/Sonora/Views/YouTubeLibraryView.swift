import SwiftUI

/// Library → YouTube: sign-in card when signed out; history, liked videos and playlists when signed in.
/// Meant to be placed inside a List.
struct YouTubeLibrarySection: View {
    @Environment(PlayerModel.self) private var player
    @Environment(YouTubeAccount.self) private var account
    @Environment(YouTubeLibraryModel.self) private var youtube
    @State private var section: YouTubeSection = .history
    @State private var showSignIn = false

    var body: some View {
        Group {
            if account.isSignedIn { signedIn } else { signInCard }
        }
        .sheet(isPresented: $showSignIn) {
            SignInView { cookies in youtube.onSignedIn(cookies: cookies) }
        }
    }

    private var signInCard: some View {
        VStack(spacing: 14) {
            Image(systemName: "person.crop.circle.badge.checkmark").font(.system(size: 52)).foregroundStyle(Color.accentColor)
            Text("Connect your YouTube account").font(.grotesk(21, bold: true))
            Text("See your YouTube watch history, liked videos and playlists here, and play them without ads.")
                .multilineTextAlignment(.center).foregroundStyle(.secondary)
            Button("Sign in with Google") { showSignIn = true }
                .buttonStyle(.borderedProminent)
                .frame(maxWidth: .infinity)
            Label {
                Text("You sign in on Google's own page; Sonora never sees your password. Only the session is kept, in this iPhone's Keychain (not synced or backed up), and it's only sent to youtube.com. Sign out any time to delete it.")
                    .font(.inter(12))
            } icon: { Image(systemName: "lock.fill").foregroundStyle(Color.sonoraTeal) }
            .padding(12)
            .background(Color.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: 12))
        }
        .padding(.vertical, 24)
        .listRowSeparator(.hidden)
    }

    @ViewBuilder private var signedIn: some View {
        HStack(spacing: 12) {
            AsyncImage(url: account.profile?.avatarURL) { phase in
                if let image = phase.image { image.resizable().scaledToFill() }
                else { Image(systemName: "person.crop.circle.fill").resizable().foregroundStyle(.secondary) }
            }
            .frame(width: 36, height: 36)
            .clipShape(Circle())
            VStack(alignment: .leading) {
                Text(account.profile?.name ?? "Signed in to YouTube").font(.inter(15, .semibold)).lineLimit(1)
                if let handle = account.profile?.handle { Text(handle).font(.inter(12)).foregroundStyle(.secondary) }
            }
            Spacer()
            Button { youtube.load(section, force: true) } label: { Image(systemName: "arrow.clockwise") }
                .buttonStyle(.borderless)
            Button("Sign out", role: .destructive) { youtube.signOut() }
                .buttonStyle(.borderless)
                .font(.inter(15))
        }
        .listRowSeparator(.hidden)

        Picker("YouTube", selection: $section) {
            ForEach(YouTubeSection.allCases) { Text($0.rawValue).tag($0) }
        }
        .pickerStyle(.segmented)
        .listRowSeparator(.hidden)
        .onAppear { youtube.load(section) }
        .onChange(of: section) { youtube.load(section) }

        switch section {
        case .history: TrackListRows(list: youtube.history) { youtube.loadMore(.history) }
        case .liked: TrackListRows(list: youtube.liked) { youtube.loadMore(.liked) }
        case .playlists: playlistRows
        }
    }

    @ViewBuilder private var playlistRows: some View {
        if youtube.playlistsLoading || !youtube.playlistsLoaded {
            ProgressView().frame(maxWidth: .infinity).listRowSeparator(.hidden)
        } else if let error = youtube.playlistsError {
            ErrorRow(message: error, onSignIn: { showSignIn = true })
        } else if youtube.playlists.isEmpty {
            Text("No playlists").foregroundStyle(.secondary).frame(maxWidth: .infinity).listRowSeparator(.hidden)
        } else {
            ForEach(youtube.playlists) { p in
                NavigationLink {
                    PlaylistDetailView(playlist: p)
                } label: {
                    HStack(spacing: 12) {
                        ArtworkView(url: p.thumbnailURL, size: 56)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(p.title).lineLimit(1)
                            if !p.subtitle.isEmpty { Text(p.subtitle).font(.inter(12)).foregroundStyle(.secondary).lineLimit(1) }
                        }
                    }
                }
            }
        }
    }
}

/// Rows for a RemoteList: Play all / Shuffle, tracks, endless scrolling.
struct TrackListRows: View {
    let list: RemoteList
    var onLoadMore: () -> Void
    @Environment(PlayerModel.self) private var player

    var body: some View {
        if list.loading || !list.loaded {
            ProgressView().frame(maxWidth: .infinity).listRowSeparator(.hidden)
        } else if let error = list.error {
            ErrorRow(message: error, onSignIn: nil)
        } else if list.tracks.isEmpty {
            Text("Nothing here yet").foregroundStyle(.secondary).frame(maxWidth: .infinity).listRowSeparator(.hidden)
        } else {
            HStack {
                Button { player.play(list.tracks) } label: { Label("Play all", systemImage: "play.fill") }.buttonStyle(.bordered)
                Button { player.playShuffled(list.tracks) } label: { Label("Shuffle", systemImage: "shuffle") }.buttonStyle(.bordered)
            }
            .listRowSeparator(.hidden)
            ForEach(Array(list.tracks.enumerated()), id: \.element.id) { i, t in
                TrackRow(track: t, isCurrent: t.id == player.current?.id) { player.play(list.tracks, startAt: i) }
                    .onAppear { if i >= list.tracks.count - 5, list.continuation != nil { onLoadMore() } }
            }
            if list.loadingMore { ProgressView().frame(maxWidth: .infinity) }
        }
    }
}

struct PlaylistDetailView: View {
    let playlist: YouTubeAuthAPI.Playlist
    @Environment(YouTubeLibraryModel.self) private var youtube

    var body: some View {
        List {
            TrackListRows(list: youtube.openPlaylists[playlist.id] ?? RemoteList(loading: true)) {
                youtube.loadMorePlaylist(playlist.id)
            }
        }
        .listStyle(.plain)
        .navigationTitle(playlist.title)
        .navigationBarTitleDisplayMode(.inline)
        .withMiniPlayer()
        .task { youtube.openPlaylist(playlist.id) }
    }
}

private struct ErrorRow: View {
    let message: String
    var onSignIn: (() -> Void)?
    @Environment(YouTubeLibraryModel.self) private var youtube
    @State private var showSignIn = false

    var body: some View {
        VStack(spacing: 8) {
            Text("Couldn't load from YouTube").font(.grotesk(17))
            Text(message).font(.inter(12)).foregroundStyle(.secondary).multilineTextAlignment(.center)
            if message.localizedCaseInsensitiveContains("sign in") {
                Button("Sign in again") { showSignIn = true }.buttonStyle(.borderedProminent)
            }
        }
        .frame(maxWidth: .infinity)
        .listRowSeparator(.hidden)
        .sheet(isPresented: $showSignIn) {
            SignInView { cookies in youtube.onSignedIn(cookies: cookies) }
        }
    }
}
