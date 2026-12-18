import SwiftUI
import WebKit

/// Google's own sign-in page in a private (non-persistent) web view. You type your password into
/// Google, not into Sonora. When Google redirects back to youtube.com, the youtube.com session
/// cookies are handed to `onSession` and the web view's data is thrown away.
struct SignInView: View {
    var onSession: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var host = "accounts.google.com"
    @State private var loading = true

    var body: some View {
        NavigationStack {
            SignInWebView(host: $host, loading: $loading) { header in
                onSession(header)
                dismiss()
            }
            .ignoresSafeArea(edges: .bottom)
            .navigationTitle("Sign in to YouTube")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .principal) {
                    VStack(spacing: 0) {
                        Text("Sign in to YouTube").font(.grotesk(17))
                        Label(host, systemImage: "lock.fill").font(.inter(11)).foregroundStyle(.secondary)
                    }
                }
                ToolbarItem(placement: .confirmationAction) { if loading { ProgressView() } }
            }
        }
    }
}

private struct SignInWebView: UIViewRepresentable {
    @Binding var host: String
    @Binding var loading: Bool
    var onSession: (String) -> Void

    static let signInURL = URL(string:
        "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2F")!

    func makeCoordinator() -> Coordinator { Coordinator(parent: self) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent() // nothing from this session is written to disk
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.load(URLRequest(url: Self.signInURL))
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.parent = self
    }

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate {
        var parent: SignInWebView
        private var finished = false

        init(parent: SignInWebView) { self.parent = parent }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            parent.loading = true
        }

        func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
            parent.host = webView.url?.host ?? parent.host
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            parent.loading = false
            guard !finished, let host = webView.url?.host, host.hasSuffix("youtube.com") else { return }
            webView.configuration.websiteDataStore.httpCookieStore.getAllCookies { cookies in
                let header = cookies
                    .filter { $0.domain.hasSuffix("youtube.com") }
                    .map { "\($0.name)=\($0.value)" }
                    .joined(separator: "; ")
                Task { @MainActor in
                    guard !self.finished, YouTubeAccount.hasSessionCookie(header) else { return }
                    self.finished = true
                    self.parent.onSession(header)
                }
            }
        }
    }
}
