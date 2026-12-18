import AVFoundation

/// AVPlayer for video mode. Keeps playing (as audio) when the app is in the background or the
/// screen is locked, and supports picture-in-picture and AirPlay through AVPlayerViewController.
@MainActor
final class VideoEngine {
    let player = AVPlayer()
    /// Called when the current item plays to the end.
    var onFinished: (@MainActor () -> Void)?
    private var endObserver: NSObjectProtocol?

    init() {
        player.audiovisualBackgroundPlaybackPolicy = .continuesIfPossible
        player.allowsExternalPlayback = true
        endObserver = NotificationCenter.default.addObserver(
            forName: AVPlayerItem.didPlayToEndTimeNotification, object: nil, queue: .main
        ) { [weak self] note in
            let finished = (note.object as AnyObject?).map(ObjectIdentifier.init)
            guard let self else { return }
            Task { @MainActor in
                if let finished, self.player.currentItem.map(ObjectIdentifier.init) == finished { self.onFinished?() }
            }
        }
    }

    var hasItem: Bool { player.currentItem != nil }

    /// True while playing or waiting to play (buffering) — also reflects taps on the native controls.
    var isPlaying: Bool { player.timeControlStatus != .paused }

    var currentTime: Double {
        let t = player.currentTime().seconds
        return t.isFinite ? max(0, t) : 0
    }

    var duration: Double? {
        guard let d = player.currentItem?.duration.seconds, d.isFinite, d > 0 else { return nil }
        return d
    }

    var errorDescription: String? { player.currentItem?.error?.localizedDescription }

    func replace(with item: AVPlayerItem?) {
        player.replaceCurrentItem(with: item)
    }

    func play(rate: Float) {
        player.playImmediately(atRate: rate)
    }

    func pause() { player.pause() }

    func seek(to seconds: Double) {
        player.seek(to: CMTime(seconds: max(0, seconds), preferredTimescale: 600),
                    toleranceBefore: .zero, toleranceAfter: CMTime(seconds: 0.5, preferredTimescale: 600))
    }

    func stop() {
        player.pause()
        player.replaceCurrentItem(with: nil)
    }

    /// Waits for the current item to become playable. Returns false if it fails or times out.
    func waitUntilReady(timeout: Double) async -> Bool {
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline, !Task.isCancelled {
            guard let item = player.currentItem else { return false }
            switch item.status {
            case .readyToPlay: return true
            case .failed: return false
            default: try? await Task.sleep(for: .milliseconds(100))
            }
        }
        return false
    }
}
