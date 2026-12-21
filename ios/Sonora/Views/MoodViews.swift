import SwiftUI

/// "All · Peaceful · Party · …" filter pills with counts (moods with no songs hidden).
struct MoodChipsRow: View {
    let tracks: [Track]
    @Binding var selected: Mood?
    @Environment(MoodStore.self) private var moods

    var body: some View {
        let counts = Dictionary(uniqueKeysWithValues: Mood.allCases.map { m in
            (m, tracks.filter { moods.mood(of: $0)?.matches(m) == true }.count)
        })
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Pill(title: "All \(tracks.count)", selected: selected == nil) { selected = nil }
                ForEach(Mood.allCases.filter { (counts[$0] ?? 0) > 0 }) { m in
                    Pill(title: "\(m.label) \(counts[m] ?? 0)", systemImage: m.systemImage, tint: m.tint, selected: selected == m) {
                        selected = selected == m ? nil : m
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 6)
        }
    }
}

/// Progress while sorting, or an offer to sort the songs that aren't sorted yet.
struct MoodBanner: View {
    let tracks: [Track]
    @Environment(MoodAnalyzer.self) private var analyzer

    var body: some View {
        let pending = analyzer.pending(tracks)
        if analyzer.progress != nil || !pending.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    Image(systemName: "sparkles").foregroundStyle(Color.neon)
                    VStack(alignment: .leading, spacing: 2) {
                        if let p = analyzer.progress {
                            Text("Sorting by mood… \(p.done)/\(p.total)").font(.grotesk(15))
                            if let current = p.current { Text(current).font(.inter(12)).foregroundStyle(.secondary).lineLimit(1) }
                        } else {
                            Text("\(pending.count) songs not sorted yet").font(.grotesk(15))
                            Text("Sonora listens to part of each song (about 4 MB each; free for downloaded songs)")
                                .font(.inter(12)).foregroundStyle(.secondary)
                        }
                    }
                    Spacer()
                    if analyzer.progress == nil {
                        Button("Sort") { analyzer.analyze(pending) }.font(.inter(15, .semibold)).foregroundStyle(Color.neon)
                            .buttonStyle(.borderless)
                    }
                }
                if let p = analyzer.progress {
                    ProgressView(value: Double(p.done), total: Double(max(p.total, 1))).tint(.neon)
                }
            }
            .padding(14)
            .background(Color.panel, in: RoundedRectangle(cornerRadius: 18))
        }
    }
}

struct MoodTileView: View {
    let mood: Mood
    let count: Int
    let covers: [URL]

    var body: some View {
        ZStack(alignment: .topLeading) {
            LinearGradient(colors: [mood.tint.opacity(0.95), mood.tint.opacity(0.35), Color.panelHigh],
                           startPoint: .topLeading, endPoint: .bottomTrailing)
            VStack(alignment: .leading, spacing: 2) {
                Text(mood.label).font(.grotesk(20, bold: true))
                Text(count == 0 ? "No songs yet" : "\(count) song\(count == 1 ? "" : "s")").font(.inter(12, .medium)).opacity(0.7)
                Spacer()
                HStack {
                    Image(systemName: mood.systemImage).font(.grotesk(22)).opacity(0.75)
                    Spacer()
                    HStack(spacing: -14) {
                        ForEach(covers.prefix(3), id: \.self) { ArtworkView(url: $0, size: 34, cornerRadius: 17) }
                    }
                }
            }
            .foregroundStyle(.black)
            .padding(14)
        }
        .frame(height: 118)
        .clipShape(RoundedRectangle(cornerRadius: 20))
    }
}

/// Library → Moods (rows meant for a List).
struct MoodsSection: View {
    let tracks: [Track]
    @Environment(MoodStore.self) private var moods

    var body: some View {
        Text("Your songs, sorted by how they feel. Sonora measures each song's tempo, energy and beat, and reads its title.")
            .font(.inter(15)).foregroundStyle(.secondary).listRowSeparator(.hidden)
        MoodBanner(tracks: tracks).listRowSeparator(.hidden)
        if tracks.isEmpty {
            Text("Play, like or download some songs first. Moods are built from your own library.")
                .foregroundStyle(.secondary).listRowSeparator(.hidden)
        }
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            ForEach(Mood.allCases) { m in
                let songs = tracks.filter { moods.mood(of: $0)?.matches(m) == true }
                NavigationLink { MoodMixView(mood: m, tracks: songs) } label: {
                    MoodTileView(mood: m, count: songs.count, covers: songs.compactMap(\.thumbnailURL))
                }
                .buttonStyle(.plain)
                .disabled(songs.isEmpty)
            }
        }
        .listRowSeparator(.hidden)
    }
}

struct MoodMixView: View {
    let mood: Mood
    let tracks: [Track]
    @Environment(PlayerModel.self) private var player
    @Environment(PlaylistStore.self) private var playlists
    @State private var saved = false

    var body: some View {
        List {
            ZStack(alignment: .topTrailing) {
                LinearGradient(colors: [mood.tint, mood.tint.opacity(0.72)], startPoint: .top, endPoint: .bottom)
                Image(systemName: mood.systemImage).font(.system(size: 64)).foregroundStyle(.black.opacity(0.25)).padding(16)
                VStack(alignment: .leading, spacing: 4) {
                    Text("MOOD MIX").font(.inter(11, .semibold)).opacity(0.7)
                    Text(mood.label).font(.grotesk(36, bold: true))
                    Text("\(mood.blurb) · \(tracks.count) songs").font(.inter(14)).opacity(0.75)
                }
                .foregroundStyle(.black)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(18)
                .padding(.top, 24)
            }
            .clipShape(RoundedRectangle(cornerRadius: 24))
            .listRowSeparator(.hidden)

            HStack(spacing: 10) {
                Button { player.play(tracks) } label: { Label("Play", systemImage: "play.fill").font(.inter(15, .semibold)) }
                    .buttonStyle(.borderedProminent).tint(.neonFill).foregroundStyle(.black)
                Button { player.playShuffled(tracks) } label: { Label("Shuffle", systemImage: "shuffle").font(.inter(15, .semibold)) }
                    .buttonStyle(.bordered)
                Button {
                    playlists.create("\(mood.label) mix", tracks: tracks)
                    player.message = "Saved “\(mood.label) mix”"
                    saved = true
                } label: { Image(systemName: saved ? "checkmark" : "text.badge.plus") }
                    .buttonStyle(.bordered)
                    .disabled(saved || tracks.isEmpty)
                    .accessibilityLabel("Save as playlist")
            }
            .listRowSeparator(.hidden)

            ForEach(Array(tracks.enumerated()), id: \.element.id) { i, t in
                TrackRow(track: t, isCurrent: t.id == player.current?.id) { player.play(tracks, startAt: i) }
            }
        }
        .listStyle(.plain)
        .navigationTitle(mood.label)
        .navigationBarTitleDisplayMode(.inline)
        .withMiniPlayer()
    }
}

private struct MoodMix: Identifiable {
    let mood: Mood
    let songs: [Track]
    var id: Mood { mood }
}

/// Home: one tile per mood that has songs; tapping plays that mood shuffled.
struct HomeMoodRow: View {
    let tracks: [Track]
    @Environment(MoodStore.self) private var moods
    @Environment(PlayerModel.self) private var player

    var body: some View {
        let mixes = Mood.allCases.map { m in MoodMix(mood: m, songs: tracks.filter { moods.mood(of: $0)?.matches(m) == true }) }
            .filter { !$0.songs.isEmpty }
        if !mixes.isEmpty {
            Section {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(mixes) { mix in
                            Button {
                                player.playShuffled(mix.songs)
                                player.message = "Playing your \(mix.mood.label) mix"
                            } label: {
                                MoodTileView(mood: mix.mood, count: mix.songs.count, covers: mix.songs.compactMap(\.thumbnailURL)).frame(width: 150)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal)
                }
                .listRowInsets(EdgeInsets())
                .listRowSeparator(.hidden)
            } header: { NeonHeader("Your moods") }
        }
    }
}

/// Pick or clear a song's mood by hand.
struct MoodPickerSheet: View {
    let track: Track
    @Environment(MoodStore.self) private var moods
    @Environment(PlayerModel.self) private var player
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(Mood.allCases) { m in
                    Button {
                        moods.setOverride(track.id, m)
                        player.message = "Mood set to \(m.label)"
                        dismiss()
                    } label: {
                        HStack(spacing: 14) {
                            Image(systemName: m.systemImage).foregroundStyle(m.tint).frame(width: 28)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(m.label).font(.grotesk(17))
                                Text(m.blurb).font(.inter(12)).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if moods.mood(of: track)?.primary == m { Image(systemName: "checkmark").foregroundStyle(Color.neon) }
                        }
                    }
                    .buttonStyle(.plain)
                }
                if moods.entries[track.id]?.override != nil {
                    Button("Use automatic mood") {
                        moods.setOverride(track.id, nil)
                        player.message = "Mood set to automatic"
                        dismiss()
                    }
                }
            }
            .listStyle(.plain)
            .navigationTitle(track.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
    }
}
