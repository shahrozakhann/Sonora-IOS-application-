import SwiftUI

struct ArtworkView: View {
    let url: URL?
    var size: CGFloat
    var cornerRadius: CGFloat = 8

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: cornerRadius).fill(Color.primary.opacity(0.08))
            Image(systemName: "music.note").foregroundStyle(.secondary)
            AsyncImage(url: url) { phase in
                if let image = phase.image { image.resizable().scaledToFill() }
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: cornerRadius))
    }
}

struct TrackRow: View {
    let track: Track
    var isCurrent = false
    var onTap: () -> Void

    @Environment(PlayerModel.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(DownloadStore.self) private var downloads

    var body: some View {
        HStack(spacing: 12) {
            HStack(spacing: 12) {
                ArtworkView(url: track.thumbnailURL, size: 52)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 4) {
                        if isCurrent { Image(systemName: "waveform").foregroundStyle(Color.accentColor).font(.inter(12)) }
                        Text(track.title).lineLimit(1).foregroundStyle(isCurrent ? Color.accentColor : Color.primary)
                    }
                    HStack(spacing: 4) {
                        switch downloads.state(track.id)?.state {
                        case .done?: Image(systemName: "arrow.down.circle.fill").foregroundStyle(Color.neon)
                        case .downloading?, .queued?:
                            Text("\(Int((downloads.state(track.id)?.progress ?? 0) * 100))% ·").foregroundStyle(Color.neon)
                        default: EmptyView()
                        }
                        Text([track.artist, track.durationSec > 0 ? formatDuration(Double(track.durationSec)) : ""].filter { !$0.isEmpty }.joined(separator: " • "))
                            .foregroundStyle(.secondary)
                    }
                    .font(.inter(12)).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
            .onTapGesture(perform: onTap)

            Menu { TrackMenuItems(track: track) } label: {
                Image(systemName: "ellipsis").frame(width: 32, height: 32).contentShape(Rectangle())
            }
            .foregroundStyle(.secondary)
        }
        .contextMenu { TrackMenuItems(track: track) }
        .swipeActions(edge: .leading) {
            Button { player.playNext(track) } label: { Label("Play next", systemImage: "text.insert") }.tint(.indigo)
        }
        .swipeActions(edge: .trailing) {
            Button { player.addToQueue(track) } label: { Label("Queue", systemImage: "text.append") }.tint(.teal)
        }
    }
}

struct TrackMenuItems: View {
    let track: Track
    @Environment(PlayerModel.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(Sheets.self) private var sheets
    @Environment(DownloadStore.self) private var downloads
    @Environment(MoodStore.self) private var moods

    var body: some View {
        Button { player.playNext(track) } label: { Label("Play next", systemImage: "text.insert") }
        Button { player.playVideo(track); player.showNowPlaying = true } label: { Label("Play video", systemImage: "play.rectangle") }
        Button { player.addToQueue(track) } label: { Label("Add to queue", systemImage: "text.append") }
        Button { sheets.addToPlaylist = track } label: { Label("Add to playlist", systemImage: "text.badge.plus") }
        switch downloads.state(track.id)?.state {
        case .done?:
            Button(role: .destructive) { downloads.remove(track.id) } label: { Label("Remove download", systemImage: "trash") }
        case .downloading?, .queued?:
            Button { downloads.remove(track.id) } label: {
                Label("Cancel download (\(Int((downloads.state(track.id)?.progress ?? 0) * 100))%)", systemImage: "xmark.circle")
            }
        case .failed?:
            Button { downloads.remove(track.id); downloads.download(track) } label: { Label("Retry download", systemImage: "arrow.down.circle") }
        case nil:
            Button { downloads.download(track) } label: { Label("Download", systemImage: "arrow.down.circle") }
        }
        Button { sheets.moodPicker = track } label: {
            if let m = moods.mood(of: track)?.primary {
                Label("Mood: \(m.label) · change", systemImage: m.systemImage)
            } else {
                Label("Set mood", systemImage: "sparkles")
            }
        }
        Button { library.toggleFavorite(track) } label: {
            library.isFavorite(track)
                ? Label("Remove from favourites", systemImage: "heart.slash")
                : Label("Add to favourites", systemImage: "heart")
        }
        ShareLink(item: track.watchURL) { Label("Share", systemImage: "square.and.arrow.up") }
    }
}

struct MiniPlayerView: View {
    @Environment(PlayerModel.self) private var player

    var body: some View {
        if let track = player.current {
            VStack(spacing: 0) {
                GeometryReader { geo in
                    Rectangle().fill(Color.accentColor)
                        .frame(width: geo.size.width * progress)
                }
                .frame(height: 2)
                HStack(spacing: 12) {
                    ArtworkView(url: track.thumbnailURL, size: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(track.title).font(.inter(15, .semibold)).lineLimit(1)
                        Text(track.artist).font(.inter(12)).foregroundStyle(.secondary).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                    Button { player.togglePlayPause() } label: {
                        Group {
                            if player.isLoading { ProgressView() }
                            else { Image(systemName: player.isPlaying ? "pause.fill" : "play.fill") }
                        }
                        .font(.grotesk(20)).frame(width: 40, height: 40)
                    }
                    Button { player.next() } label: {
                        Image(systemName: "forward.fill").font(.grotesk(20)).frame(width: 40, height: 40)
                    }
                }
                .foregroundStyle(.primary)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
            .background(.ultraThinMaterial)
            .contentShape(Rectangle())
            .onTapGesture { player.showNowPlaying = true }
        }
    }

    private var progress: CGFloat {
        if player.isLoading { return CGFloat(player.loadProgress) }
        return player.duration > 0 ? CGFloat(player.position / player.duration) : 0
    }
}

/// A horizontally scrolling row of square cards.
struct CardRow: View {
    let tracks: [Track]
    var onTap: (Int) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: 12) {
                ForEach(Array(tracks.enumerated()), id: \.element.id) { i, t in
                    VStack(alignment: .leading, spacing: 4) {
                        ArtworkView(url: t.thumbnailURL, size: 140, cornerRadius: 12)
                        Text(t.title).font(.inter(15, .medium)).lineLimit(2)
                        Text(t.artist).font(.inter(12)).foregroundStyle(.secondary).lineLimit(1)
                    }
                    .frame(width: 140, alignment: .leading)
                    .contentShape(Rectangle())
                    .onTapGesture { onTap(i) }
                    .contextMenu { TrackMenuItems(track: t) }
                }
            }
            .padding(.horizontal)
        }
    }
}
