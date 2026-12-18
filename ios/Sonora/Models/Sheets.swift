import Foundation
import Observation
import SwiftUI

/// App-wide sheets that any track menu can open.
@MainActor
@Observable
final class Sheets {
    var addToPlaylist: Track?
    var moodPicker: Track?
}

/// Presents the shared sheets. Applied on the root and on Now Playing; only the topmost one is active,
/// because SwiftUI shows one sheet per presenter.
struct SheetsModifier: ViewModifier {
    let active: Bool
    @Environment(Sheets.self) private var sheets

    func body(content: Content) -> some View {
        content
            .sheet(item: Binding(get: { active ? sheets.addToPlaylist : nil }, set: { sheets.addToPlaylist = $0 })) {
                AddToPlaylistSheet(track: $0)
            }
            .sheet(item: Binding(get: { active ? sheets.moodPicker : nil }, set: { sheets.moodPicker = $0 })) {
                MoodPickerSheet(track: $0)
            }
    }
}

extension View {
    func sonoraSheets(active: Bool) -> some View { modifier(SheetsModifier(active: active)) }
}

/// Your library for mood mixes: favourites, your playlists, downloads and what you've played here.
@MainActor
func moodLibrary(library: LibraryStore, playlists: PlaylistStore, downloads: DownloadStore) -> [Track] {
    var seen = Set<String>()
    return (library.favorites + playlists.all.flatMap(\.tracks) + downloads.doneTracks + library.history)
        .filter { seen.insert($0.id).inserted }
}
