import SwiftUI

/// Library → Playlists (rows meant for a List).
struct PlaylistsSection: View {
    @Environment(PlaylistStore.self) private var playlists
    @Environment(Sheets.self) private var sheets
    @Environment(PlayerModel.self) private var player
    @State private var naming = false
    @State private var newName = ""

    var body: some View {
        Button { newName = ""; naming = true } label: {
            HStack(spacing: 14) {
                RoundedRectangle(cornerRadius: 12).fill(Color.neonFill).frame(width: 52, height: 52)
                    .overlay(Image(systemName: "plus").font(.grotesk(22, bold: true)).foregroundStyle(.black))
                VStack(alignment: .leading, spacing: 2) {
                    Text("New playlist").font(.grotesk(17))
                    Text("Collect songs in your own order").font(.inter(12)).foregroundStyle(.secondary)
                }
            }
        }
        .buttonStyle(.plain)
        .listRowSeparator(.hidden)
        .alert("New playlist", isPresented: $naming) {
            TextField("Playlist name", text: $newName)
            Button("Create") { playlists.create(newName) }
            Button("Cancel", role: .cancel) {}
        }

        // Receive a playlist a friend shared: copy their message, then Paste (no clipboard prompt).
        HStack(spacing: 14) {
            RoundedRectangle(cornerRadius: 12).fill(Color.panelHigh).frame(width: 52, height: 52)
                .overlay(Image(systemName: "doc.on.clipboard").foregroundStyle(Color.neon))
            VStack(alignment: .leading, spacing: 2) {
                Text("Import shared playlist").font(.grotesk(17))
                Text("Copy the message a friend shared, then tap Paste").font(.inter(12)).foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            PasteButton(payloadType: String.self) { strings in
                let shared = strings.first.flatMap(PlaylistShare.parse)
                Task { @MainActor in
                    if let shared { sheets.importPlaylist = shared } else { player.message = "That doesn't look like a shared playlist" }
                }
            }
            .labelStyle(.iconOnly)
            .buttonBorderShape(.capsule)
            .tint(.neon)
        }
        .listRowSeparator(.hidden)

        if playlists.all.isEmpty {
            Text("Make a playlist here, or use \"Add to playlist\" in any song's menu.")
                .foregroundStyle(.secondary).listRowSeparator(.hidden).padding(.vertical, 8)
        }
        ForEach(playlists.all) { p in
            NavigationLink { MyPlaylistView(playlistID: p.id) } label: {
                HStack(spacing: 14) {
                    ArtworkView(url: p.coverURL, size: 56, cornerRadius: 12)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(p.name).font(.grotesk(17)).lineLimit(1)
                        Text(p.summary).font(.inter(12)).foregroundStyle(.secondary)
                    }
                }
            }
        }
    }
}

struct MyPlaylistView: View {
    let playlistID: String
    var initialMood: Mood? = nil
    @Environment(PlayerModel.self) private var player
    @Environment(PlaylistStore.self) private var playlists
    @Environment(DownloadStore.self) private var downloads
    @Environment(MoodStore.self) private var moods
    @Environment(\.dismiss) private var dismiss
    @State private var moodFilter: Mood?
    @State private var renaming = false
    @State private var newName = ""
    @State private var confirmDelete = false
    @State private var editMode: EditMode = .inactive

    var body: some View {
        if let p = playlists.playlist(playlistID) {
            let visible = moodFilter.map { m in p.tracks.filter { moods.mood(of: $0)?.matches(m) == true } } ?? p.tracks
            // Reordering only makes sense on the full, unfiltered playlist.
            let mover: ((IndexSet, Int) -> Void)? = moodFilter == nil ? { from, to in playlists.move(from: from, to: to, in: p.id) } : nil
            List {
                header(p, visible: visible)
                if p.tracks.isEmpty {
                    Text("Empty for now. Use \"Add to playlist\" in a song's menu or in the player.")
                        .foregroundStyle(.secondary).listRowSeparator(.hidden)
                }
                ForEach(Array(visible.enumerated()), id: \.element.id) { i, t in
                    TrackRow(track: t, isCurrent: t.id == player.current?.id) { player.play(visible, startAt: i) }
                }
                .onDelete { offsets in
                    // Map filtered rows back to the playlist's own positions.
                    let ids = offsets.map { visible[$0].id }
                    playlists.remove(at: IndexSet(ids.compactMap { id in p.tracks.firstIndex { $0.id == id } }), from: p.id)
                }
                .onMove(perform: mover)
            }
            .listStyle(.plain)
            .environment(\.editMode, $editMode)
            .navigationTitle(p.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    // Share the whole playlist as a message; friends import it in Sonora (or play it on YouTube).
                    ShareLink(item: PlaylistShare.message(name: p.name, tracks: p.tracks), subject: Text(p.name)) {
                        Image(systemName: "square.and.arrow.up")
                    }
                    .disabled(p.tracks.isEmpty)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button { editMode = editMode.isEditing ? .inactive : .active } label: {
                            Label(editMode.isEditing ? "Done" : "Reorder", systemImage: "arrow.up.arrow.down")
                        }
                        .disabled(moodFilter != nil)
                        Button { newName = p.name; renaming = true } label: { Label("Rename", systemImage: "pencil") }
                        Button(role: .destructive) { confirmDelete = true } label: { Label("Delete playlist", systemImage: "trash") }
                    } label: { Image(systemName: "ellipsis.circle") }
                }
            }
            .alert("Rename playlist", isPresented: $renaming) {
                TextField("Playlist name", text: $newName)
                Button("Save") { playlists.rename(p.id, to: newName) }
                Button("Cancel", role: .cancel) {}
            }
            .confirmationDialog("Delete “\(p.name)”?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Delete playlist", role: .destructive) { playlists.delete(p.id); dismiss() }
            } message: { Text("Downloads and favourites are kept.") }
            .withMiniPlayer()
            .onAppear { if moodFilter == nil { moodFilter = initialMood } }
        } else {
            Text("This playlist was deleted.").foregroundStyle(.secondary)
        }
    }

    @ViewBuilder
    private func header(_ p: Playlist, visible: [Track]) -> some View {
        HStack(spacing: 16) {
            ArtworkView(url: p.coverURL, size: 112, cornerRadius: 18)
            VStack(alignment: .leading, spacing: 4) {
                Text("PLAYLIST").font(.inter(11, .semibold)).foregroundStyle(Color.neon)
                Text(p.name).font(.grotesk(26, bold: true)).lineLimit(2)
                Text(p.summary).font(.inter(12)).foregroundStyle(.secondary)
            }
        }
        .listRowSeparator(.hidden)

        HStack(spacing: 10) {
            Button { player.play(visible) } label: { Label("Play", systemImage: "play.fill").font(.inter(15, .semibold)) }
                .buttonStyle(.borderedProminent).tint(.neonFill).foregroundStyle(.black)
                .disabled(visible.isEmpty)
            Button { player.playShuffled(visible) } label: { Label("Shuffle", systemImage: "shuffle").font(.inter(15, .semibold)) }
                .buttonStyle(.bordered)
                .disabled(visible.isEmpty)
            Button { downloads.downloadAll(p.tracks) } label: { Image(systemName: "arrow.down.circle") }
                .buttonStyle(.bordered)
                .disabled(p.tracks.isEmpty)
                .accessibilityLabel("Download all")
        }
        .listRowSeparator(.hidden)

        if !p.tracks.isEmpty {
            MoodChipsRow(tracks: p.tracks, selected: $moodFilter)
                .listRowInsets(EdgeInsets())
                .listRowSeparator(.hidden)
            MoodBanner(tracks: p.tracks)
                .listRowSeparator(.hidden)
        }
    }
}

/// Pick a playlist for a song, or make a new one with it.
struct AddToPlaylistSheet: View {
    let track: Track
    @Environment(PlaylistStore.self) private var playlists
    @Environment(PlayerModel.self) private var player
    @Environment(\.dismiss) private var dismiss
    @State private var naming = false
    @State private var newName = ""

    var body: some View {
        NavigationStack {
            List {
                Button { newName = ""; naming = true } label: {
                    HStack(spacing: 14) {
                        RoundedRectangle(cornerRadius: 10).fill(Color.neonFill).frame(width: 48, height: 48)
                            .overlay(Image(systemName: "text.badge.plus").foregroundStyle(.black))
                        Text("New playlist").font(.grotesk(17))
                    }
                }
                .buttonStyle(.plain)
                ForEach(playlists.all) { p in
                    let already = p.tracks.contains { $0.id == track.id }
                    Button {
                        playlists.add(track, to: p.id)
                        player.message = "Added to \(p.name)"
                        dismiss()
                    } label: {
                        HStack(spacing: 14) {
                            ArtworkView(url: p.coverURL, size: 48, cornerRadius: 10)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(p.name).font(.grotesk(17)).lineLimit(1)
                                Text(p.summary).font(.inter(12)).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if already { Image(systemName: "checkmark").foregroundStyle(Color.neon) }
                        }
                    }
                    .buttonStyle(.plain)
                    .disabled(already)
                }
            }
            .listStyle(.plain)
            .navigationTitle("Add to playlist")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .alert("New playlist", isPresented: $naming) {
                TextField("Playlist name", text: $newName)
                Button("Create") {
                    let p = playlists.create(newName, tracks: [track])
                    player.message = "Created “\(p.name)”"
                    dismiss()
                }
                Button("Cancel", role: .cancel) {}
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Library → Downloads (rows meant for a List).
struct DownloadsSection: View {
    @Environment(PlayerModel.self) private var player
    @Environment(DownloadStore.self) private var downloads
    @State private var confirm = false

    var body: some View {
        let done = downloads.doneTracks
        if downloads.list.isEmpty {
            VStack(spacing: 10) {
                Image(systemName: "arrow.down.circle").font(.system(size: 48)).foregroundStyle(Color.neon)
                Text("No downloads yet").font(.grotesk(20, bold: true))
                Text("Tap ⋯ → Download on any song (or the download button in the player) to listen without internet.")
                    .multilineTextAlignment(.center).foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity).padding(.vertical, 32).listRowSeparator(.hidden)
        } else {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(done.count) downloaded").font(.grotesk(17))
                    Text("\(ByteCountFormatter.string(fromByteCount: downloads.bytesUsed, countStyle: .file)) on this iPhone · plays offline")
                        .font(.inter(12)).foregroundStyle(.secondary)
                }
                Spacer()
                Button(role: .destructive) { confirm = true } label: { Image(systemName: "trash") }.buttonStyle(.borderless)
            }
            .listRowSeparator(.hidden)
            .confirmationDialog("Delete all downloads?", isPresented: $confirm, titleVisibility: .visible) {
                Button("Delete all", role: .destructive) { downloads.removeAll() }
            } message: { Text("Songs stay in your playlists and favourites and will stream again.") }

            HStack(spacing: 10) {
                Button { player.play(done) } label: { Label("Play all", systemImage: "play.fill").font(.inter(15, .semibold)) }
                    .buttonStyle(.borderedProminent).tint(.neonFill).foregroundStyle(.black).disabled(done.isEmpty)
                Button { player.playShuffled(done) } label: { Label("Shuffle", systemImage: "shuffle").font(.inter(15, .semibold)) }
                    .buttonStyle(.bordered).disabled(done.isEmpty)
            }
            .listRowSeparator(.hidden)

            ForEach(downloads.list) { item in
                TrackRow(track: item.track, isCurrent: item.id == player.current?.id) {
                    if let i = done.firstIndex(where: { $0.id == item.id }) { player.play(done, startAt: i) } else { player.play([item.track]) }
                }
            }
            .onDelete { offsets in offsets.map { downloads.list[$0].id }.forEach(downloads.remove) }
        }
    }
}

/// Preview of a shared playlist: songs fill in as their details load; save it or just play it.
struct ImportPlaylistSheet: View {
    let shared: PlaylistShare.Shared
    @Environment(PlaylistStore.self) private var playlists
    @Environment(PlayerModel.self) private var player
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var loaded: [Int: Track] = [:]

    private var resolved: [Track] {
        shared.ids.enumerated().map { i, id in loaded[i] ?? PlaylistShare.placeholder(id) }
    }

    var body: some View {
        NavigationStack {
            List {
                VStack(alignment: .leading, spacing: 10) {
                    Text("SHARED WITH YOU").font(.inter(11, .semibold)).foregroundStyle(Color.neon)
                    TextField("Playlist name", text: $name)
                        .font(.grotesk(22, bold: true))
                        .textFieldStyle(.plain)
                    Text(loaded.count < shared.ids.count
                         ? "\(shared.ids.count) songs · loading details \(loaded.count)/\(shared.ids.count)"
                         : "\(shared.ids.count) songs")
                        .font(.inter(12)).foregroundStyle(.secondary)
                    HStack(spacing: 10) {
                        Button {
                            let p = playlists.create(name, tracks: resolved)
                            player.message = "Saved “\(p.name)” to your playlists"
                            dismiss()
                        } label: { Label("Save playlist", systemImage: "text.badge.plus").font(.inter(15, .semibold)) }
                            .buttonStyle(.borderedProminent).tint(.neonFill).foregroundStyle(.black)
                            .disabled(name.trimmingCharacters(in: .whitespaces).isEmpty)
                        Button {
                            player.play(resolved)
                            dismiss()
                            player.showNowPlaying = true
                        } label: { Label("Play", systemImage: "play.fill").font(.inter(15, .semibold)) }
                            .buttonStyle(.bordered)
                    }
                }
                .listRowSeparator(.hidden)

                ForEach(Array(shared.ids.enumerated()), id: \.offset) { i, _ in
                    HStack(spacing: 12) {
                        ArtworkView(url: (loaded[i] ?? PlaylistShare.placeholder(shared.ids[i])).thumbnailURL, size: 44)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(loaded[i]?.title ?? "Loading…").lineLimit(1)
                                .foregroundStyle(loaded[i] == nil ? Color.secondary : Color.primary)
                            if let artist = loaded[i]?.artist, !artist.isEmpty {
                                Text(artist).font(.inter(12)).foregroundStyle(.secondary).lineLimit(1)
                            }
                        }
                        Spacer(minLength: 0)
                        Text("\(i + 1)").font(.inter(11)).foregroundStyle(.secondary)
                    }
                }
            }
            .listStyle(.plain)
            .navigationTitle("Shared playlist")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .onAppear { if name.isEmpty { name = shared.name } }
            .task { await loadDetails() }
        }
        .presentationDetents([.large])
    }

    /// Four lookups at a time.
    private func loadDetails() async {
        let ids = shared.ids
        await withTaskGroup(of: (Int, Track?).self) { group in
            var next = 0
            while next < min(4, ids.count) {
                let i = next, id = ids[i]
                group.addTask { (i, await InnerTube.oembed(id)) }
                next += 1
            }
            while let (i, track) = await group.next() {
                loaded[i] = track ?? PlaylistShare.placeholder(ids[i])
                if next < ids.count {
                    let j = next, id = ids[j]
                    group.addTask { (j, await InnerTube.oembed(id)) }
                    next += 1
                }
            }
        }
    }
}
