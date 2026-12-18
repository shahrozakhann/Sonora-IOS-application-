import AVFoundation

/// File-based playback graph:
/// player → time/pitch (speed) → 10-band EQ → peak limiter → main mixer → output.
/// AVAudioEngine runs in 32-bit float end to end at the file's native sample rate.
@MainActor
final class AudioEngine {
    let engine = AVAudioEngine()
    private let player = AVAudioPlayerNode()
    private let timePitch = AVAudioUnitTimePitch()
    private let eq = AVAudioUnitEQ(numberOfBands: EQSettings.frequencies.count)
    private let limiter: AVAudioUnitEffect

    private(set) var file: AVAudioFile?
    private var connectedFormat: AVAudioFormat?
    private var segmentStart: AVAudioFramePosition = 0
    private var pausedFrame: AVAudioFramePosition = 0
    private var scheduled = false
    private var generation = 0

    /// Called on the main actor when the current file finishes playing.
    var onFinished: (@MainActor () -> Void)?

    var rate: Float {
        get { timePitch.rate }
        set { timePitch.rate = newValue }
    }

    init() {
        limiter = AVAudioUnitEffect(audioComponentDescription: AudioComponentDescription(
            componentType: kAudioUnitType_Effect,
            componentSubType: kAudioUnitSubType_PeakLimiter,
            componentManufacturer: kAudioUnitManufacturer_Apple,
            componentFlags: 0,
            componentFlagsMask: 0
        ))
        let nodes: [AVAudioNode] = [player, timePitch, eq, limiter]
        nodes.forEach { engine.attach($0) }

        let last = eq.bands.count - 1
        for (i, band) in eq.bands.enumerated() {
            band.frequency = EQSettings.frequencies[i]
            band.filterType = i == 0 ? .lowShelf : (i == last ? .highShelf : .parametric)
            band.bandwidth = 1.0 // octaves
            band.gain = 0
            band.bypass = false
        }
        if let standard = AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 2) {
            connect(format: standard)
        }
    }

    // MARK: - Transport

    var isPlaying: Bool { player.isPlaying }

    var duration: Double {
        guard let f = file else { return 0 }
        return Double(f.length) / f.processingFormat.sampleRate
    }

    var currentTime: Double {
        guard let f = file else { return 0 }
        return Double(currentFrame) / f.processingFormat.sampleRate
    }

    private var currentFrame: AVAudioFramePosition {
        guard player.isPlaying,
              let nodeTime = player.lastRenderTime,
              let playerTime = player.playerTime(forNodeTime: nodeTime) else { return pausedFrame }
        return min(segmentStart + playerTime.sampleTime, file?.length ?? 0)
    }

    func load(url: URL) throws {
        stop()
        let f = try AVAudioFile(forReading: url)
        let format = f.processingFormat
        if connectedFormat?.sampleRate != format.sampleRate || connectedFormat?.channelCount != format.channelCount {
            if engine.isRunning { engine.stop() }
            connect(format: format)
        }
        file = f
        segmentStart = 0
        pausedFrame = 0
        scheduled = false
    }

    func play() throws {
        guard file != nil else { return }
        if !engine.isRunning {
            engine.prepare()
            try engine.start()
        }
        if !scheduled { schedule(from: pausedFrame) }
        player.play()
    }

    func pause() {
        pausedFrame = currentFrame
        player.pause()
    }

    func stop() {
        generation += 1
        player.stop()
        scheduled = false
        segmentStart = 0
        pausedFrame = 0
    }

    func seek(to seconds: Double) {
        guard let f = file else { return }
        let wasPlaying = player.isPlaying
        let frame = AVAudioFramePosition(max(0, seconds) * f.processingFormat.sampleRate)
        pausedFrame = min(frame, f.length)
        schedule(from: pausedFrame)
        if wasPlaying { player.play() }
    }

    /// After a route or sample-rate change the engine stops; rebuild and continue from `seconds`.
    func recover(at seconds: Double, resume: Bool) {
        guard let f = file else { return }
        if let format = connectedFormat { connect(format: format) }
        generation += 1
        scheduled = false
        pausedFrame = min(AVAudioFramePosition(max(0, seconds) * f.processingFormat.sampleRate), f.length)
        if resume { try? play() }
    }

    private func schedule(from frame: AVAudioFramePosition) {
        guard let f = file else { return }
        generation += 1
        let gen = generation
        player.stop() // fires the old segment's completion, which is ignored via `generation`
        segmentStart = frame
        let remaining = f.length - frame
        guard remaining > 0 else { scheduled = false; return }
        player.scheduleSegment(f, startingFrame: frame, frameCount: AVAudioFrameCount(remaining), at: nil,
                               completionCallbackType: .dataPlayedBack) { [weak self] _ in
            guard let self else { return }
            Task { @MainActor in
                guard self.generation == gen else { return }
                self.scheduled = false
                self.pausedFrame = 0
                self.onFinished?()
            }
        }
        scheduled = true
    }

    private func connect(format: AVAudioFormat) {
        let nodes: [AVAudioNode] = [player, timePitch, eq, limiter]
        nodes.forEach { engine.disconnectNodeOutput($0) }
        engine.connect(player, to: timePitch, format: format)
        engine.connect(timePitch, to: eq, format: format)
        engine.connect(eq, to: limiter, format: format)
        engine.connect(limiter, to: engine.mainMixerNode, format: format)
        connectedFormat = format
    }

    // MARK: - Effects & info

    func apply(_ settings: EQSettings) {
        eq.bypass = !settings.enabled
        for (i, band) in eq.bands.enumerated() where i < settings.gains.count {
            band.gain = settings.gains[i]
        }
        eq.globalGain = settings.enabled ? settings.effectivePreamp : 0
        limiter.bypass = !settings.clipProtection
    }

    /// e.g. "AAC · 44.1 kHz · 2 ch → 32-bit float"
    var sourceDescription: String? {
        guard let f = file else { return nil }
        let rate = String(format: "%.1f", f.fileFormat.sampleRate / 1000)
        let depth = f.processingFormat.commonFormat == .pcmFormatFloat32 ? "32-bit float" : "PCM"
        return "\(rate) kHz · \(f.fileFormat.channelCount) ch → \(depth)"
    }
}
