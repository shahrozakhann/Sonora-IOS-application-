import SwiftUI

@MainActor
@Observable
final class SearchModel {
    var query = ""
    var suggestions: [String] = []
    var results: [Track] = []
    var loading = false
    var loadingMore = false
    var error: String?
    var submitted = false
    @ObservationIgnored private var continuation: String?
    @ObservationIgnored private var scope: SearchScope = .songs
    @ObservationIgnored private var suggestTask: Task<Void, Never>?

    func queryChanged() {
        submitted = false
        suggestTask?.cancel()
        let q = query
        suggestTask = Task {
            try? await Task.sleep(for: .milliseconds(200))
            guard !Task.isCancelled else { return }
            let s = await InnerTube.suggestions(q)
            if self.query == q { self.suggestions = s }
        }
    }

    func search(scope: SearchScope) async {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return }
        self.scope = scope
        submitted = true
        loading = true
        error = nil
        results = []
        do {
            let page = try await InnerTube.search(q, scope: scope)
            results = page.tracks
            continuation = page.continuation
        } catch {
            self.error = error.localizedDescription
        }
        loading = false
    }

    func loadMore() async {
        guard !loadingMore, let token = continuation else { return }
        loadingMore = true
        defer { loadingMore = false }
        guard let page = try? await InnerTube.searchMore(token: token, scope: scope) else { continuation = nil; return }
        let known = Set(results.map(\.id))
        results += page.tracks.filter { !known.contains($0.id) }
        continuation = page.tracks.isEmpty ? nil : page.continuation
    }
}

struct SearchView: View {
    @Environment(PlayerModel.self) private var player
    @Environment(LibraryStore.self) private var library
    @Environment(AppSettings.self) private var settings
    @State private var model = SearchModel()

    var body: some View {
        @Bindable var model = model
        @Bindable var settings = settings
        List {
            Picker("Search in", selection: $settings.searchScope) {
                ForEach(SearchScope.allCases) { Text($0.label).tag($0) }
            }
            .pickerStyle(.segmented)
            .listRowSeparator(.hidden)

            if !model.submitted {
                ForEach(library.searchHistory, id: \.self) { q in
                    Label(q, systemImage: "clock.arrow.circlepath")
                        .contentShape(Rectangle())
                        .onTapGesture { model.query = q; submit() }
                        .swipeActions { Button("Remove", role: .destructive) { library.removeSearch(q) } }
                }
            } else if model.loading {
                ProgressView().frame(maxWidth: .infinity).listRowSeparator(.hidden)
            } else if let error = model.error {
                VStack(spacing: 8) {
                    Text("Search failed").font(.grotesk(17))
                    Text(error).font(.inter(12)).foregroundStyle(.secondary).multilineTextAlignment(.center)
                    Button("Retry") { submit() }
                }
                .frame(maxWidth: .infinity)
                .listRowSeparator(.hidden)
            } else if model.results.isEmpty {
                Text("No results").foregroundStyle(.secondary).frame(maxWidth: .infinity).listRowSeparator(.hidden)
            } else {
                ForEach(Array(model.results.enumerated()), id: \.element.id) { i, t in
                    TrackRow(track: t, isCurrent: t.id == player.current?.id) { player.play(model.results, startAt: i) }
                        .onAppear {
                            if i >= model.results.count - 5 { Task { await model.loadMore() } }
                        }
                }
                if model.loadingMore { ProgressView().frame(maxWidth: .infinity) }
            }
        }
        .listStyle(.plain)
        .navigationTitle("Search")
        .searchable(text: $model.query, placement: .navigationBarDrawer(displayMode: .always),
                    prompt: "Songs, artists, or a YouTube link")
        .searchSuggestions {
            ForEach(model.suggestions, id: \.self) { s in
                Label(s, systemImage: "magnifyingglass").searchCompletion(s)
            }
        }
        .onSubmit(of: .search) { submit() }
        .onChange(of: model.query) { model.queryChanged() }
        .onChange(of: settings.searchScope) { if model.submitted { submit() } }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                // Pasting a copied YouTube / YouTube Music link plays it directly (no paste prompt).
                PasteButton(payloadType: String.self) { strings in
                    guard let text = strings.first else { return }
                    Task { @MainActor in player.playFromLink(text) }
                }
                .labelStyle(.iconOnly)
                .buttonBorderShape(.capsule)
            }
        }
    }

    private func submit() {
        if YouTubeLink.videoID(in: model.query) != nil {
            player.playFromLink(model.query)
            return
        }
        library.addSearch(model.query)
        let scope = settings.searchScope
        Task { await model.search(scope: scope) }
    }
}
