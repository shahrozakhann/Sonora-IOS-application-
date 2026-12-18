import Foundation

/// What a track sounds like, measured from ~40 s of audio (all 0...1 except bpm). Same as Android.
struct Features: Codable, Hashable, Sendable {
    var bpm: Float
    var energy: Float
    var pulse: Float
    var brightness: Float
    var bass: Float
    var dynamics: Float
}

/// Pure signal analysis (no Apple frameworks), unit-tested. A line-by-line port of the Android version.
enum AudioFeatures {
    static let targetRate = 11_025
    private static let frame = 1024
    private static let hop = 512
    private static let minHits: Float = 4

    enum AnalysisError: Error { case tooShort }

    static func analyze(_ mono: [Float], sampleRate: Int) throws -> Features {
        let signal = downsample(mono, sampleRate: sampleRate)
        let rate = Float(sampleRate) / Float(max(1, sampleRate / targetRate))
        let frames = (signal.count - frame) / hop + 1
        guard frames >= 32 else { throw AnalysisError.tooShort }

        let window = (0..<frame).map { Float(0.5 - 0.5 * cos(2 * Double.pi * Double($0) / Double(frame - 1))) }
        var re = [Double](repeating: 0, count: frame)
        var im = [Double](repeating: 0, count: frame)
        let bins = frame / 2 + 1
        let binHz = rate / Float(frame)
        var prevLog = [Float](repeating: 0, count: bins)
        var logMag = [Float](repeating: 0, count: bins)
        var flux = [Float](repeating: 0, count: frames)
        var rmsDb = [Float](repeating: 0, count: frames)
        var centroidSum = 0.0, centroidWeight = 0.0, bassSum = 0.0, fullSum = 0.0, powerSum = 0.0, logMagSum = 0.0

        for f in 0..<frames {
            let start = f * hop
            var sq = 0.0
            for i in 0..<frame {
                let s = signal[start + i]
                sq += Double(s * s)
                re[i] = Double(s * window[i])
                im[i] = 0
            }
            powerSum += sq / Double(frame)
            rmsDb[f] = Float(20 * log10(max(sqrt(sq / Double(frame)), 1e-6)))
            fft(&re, &im)

            var magSum = 0.0, weighted = 0.0, bass = 0.0, full = 0.0, fl = 0.0
            for b in 0..<bins {
                let mag = sqrt(re[b] * re[b] + im[b] * im[b])
                let hz = Double(Float(b) * binHz)
                logMag[b] = Float(log(1 + 10 * mag))
                logMagSum += Double(logMag[b])
                magSum += mag
                weighted += mag * hz
                if hz < 150 { bass += mag }
                if hz < 5000 { full += mag }
                if f > 0 { fl += Double(max(0, logMag[b] - prevLog[b])) }
            }
            flux[f] = Float(fl)
            swap(&prevLog, &logMag)
            centroidSum += weighted
            centroidWeight += magSum
            bassSum += bass
            fullSum += full
        }

        let frameRate = rate / Float(hop)
        let onset = onsetEnvelope(flux, frameRate: frameRate)
        let (bpm, peak) = tempo(onset, frameRate: frameRate)
        let onsetMean = onset.reduce(0, +) / Float(onset.count)
        let hits = Double(onsetMean) / max(1e-9, logMagSum / Double(frames)) * 1000
        let pulse = peak * smoothstep(minHits, minHits * 4, Float(hits))

        let meanDb = Float(10 * log10(max(powerSum / Double(frames), 1e-12)))
        let centroid = centroidWeight > 0 ? Float(centroidSum / centroidWeight) : 0
        let bassRatio = fullSum > 0 ? Float(bassSum / fullSum) : 0
        let active = rmsDb.filter { $0 > meanDb - 30 }
        var std: Float = 0
        if active.count > 1 {
            let m = active.reduce(0, +) / Float(active.count)
            std = sqrt(active.map { ($0 - m) * ($0 - m) }.reduce(0, +) / Float(active.count))
        }
        return Features(
            bpm: bpm,
            energy: clamp01((meanDb + 34) / 24),
            pulse: clamp01(pulse / 0.45),
            brightness: clamp01((centroid - 700) / 2300),
            bass: clamp01(bassRatio / 0.30),
            dynamics: clamp01(std / 9)
        )
    }

    static func downsample(_ mono: [Float], sampleRate: Int) -> [Float] {
        let k = max(1, sampleRate / targetRate)
        guard k > 1 else { return mono }
        var out = [Float](repeating: 0, count: mono.count / k)
        for i in 0..<out.count {
            var s: Float = 0
            for j in 0..<k { s += mono[i * k + j] }
            out[i] = s / Float(k)
        }
        return out
    }

    private static func onsetEnvelope(_ flux: [Float], frameRate: Float) -> [Float] {
        let half = max(2, Int(frameRate / 2))
        var out = [Float](repeating: 0, count: flux.count)
        var sum = 0.0, count = 0, lo = 0, hi = -1
        for i in 0..<flux.count {
            while hi < min(flux.count - 1, i + half) { hi += 1; sum += Double(flux[hi]); count += 1 }
            while lo < i - half { sum -= Double(flux[lo]); lo += 1; count -= 1 }
            out[i] = max(0, flux[i] - Float(sum / Double(count)))
        }
        return out
    }

    private static func tempo(_ onset: [Float], frameRate: Float) -> (Float, Float) {
        let n = onset.count
        let mean = onset.reduce(0, +) / Float(n)
        let x = onset.map { $0 - mean }
        var r0 = x.reduce(0.0) { $0 + Double($1 * $1) }
        guard r0 > 1e-9 else { return (0, 0) }
        r0 /= Double(n)

        let minLag = max(1, Int(frameRate * 60 / 190))
        let maxLag = min(n - 2, Int(frameRate * 60 / 60) + 1)
        guard maxLag > minLag + 1 else { return (0, 0) }
        func autocorr(_ lag: Int) -> Double {
            guard lag > 0, lag < n else { return 0 }
            var s = 0.0
            for i in 0..<(n - lag) { s += Double(x[i] * x[i + lag]) }
            return s / Double(n - lag) / r0
        }
        var raw = [Double](repeating: 0, count: maxLag + 2)
        for lag in max(1, minLag - 1)...(maxLag + 1) where lag < n { raw[lag] = autocorr(lag) }
        var best = -1
        var bestScore = -Double.infinity
        for lag in minLag...maxLag {
            let bpm = 60 * Double(frameRate) / Double(lag)
            let octave = log2(bpm / 120)
            let score = raw[lag] * exp(-0.5 * octave * octave)
            if score > bestScore { bestScore = score; best = lag }
        }
        guard best > 0 else { return (0, 0) }
        let a = raw[best - 1], b = raw[best], c = raw[best + 1]
        let denom = a - 2 * b + c
        let offset = abs(denom) > 1e-12 ? min(0.5, max(-0.5, 0.5 * (a - c) / denom)) : 0
        let bpm = Float(60 * Double(frameRate) / (Double(best) + offset))
        let off = max(2, Int(Double(best) * 0.2))
        let neighbours = [best - off, best - off / 2 - 1, best + off / 2 + 1, best + off]
            .filter { $0 >= 1 && $0 < raw.count }
            .map { $0 >= minLag - 1 ? raw[$0] : autocorr($0) }
        let peakiness = b - (neighbours.isEmpty ? 0 : neighbours.reduce(0, +) / Double(neighbours.count))
        return (bpm, Float(max(0, peakiness)))
    }

    /// In-place iterative radix-2 FFT.
    static func fft(_ re: inout [Double], _ im: inout [Double]) {
        let n = re.count
        var j = 0
        for i in 1..<n {
            var bit = n >> 1
            while j & bit != 0 { j ^= bit; bit >>= 1 }
            j ^= bit
            if i < j { re.swapAt(i, j); im.swapAt(i, j) }
        }
        var len = 2
        while len <= n {
            let ang = -2 * Double.pi / Double(len)
            let wr = cos(ang), wi = sin(ang)
            var i = 0
            while i < n {
                var cr = 1.0, ci = 0.0
                for k in 0..<(len / 2) {
                    let ur = re[i + k], ui = im[i + k]
                    let xr = re[i + k + len / 2], xi = im[i + k + len / 2]
                    let vr = xr * cr - xi * ci
                    let vi = xr * ci + xi * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    let nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len <<= 1
        }
    }

    private static func clamp01(_ v: Float) -> Float { min(1, max(0, v)) }

    private static func smoothstep(_ lo: Float, _ hi: Float, _ x: Float) -> Float {
        let t = min(1, max(0, (x - lo) / (hi - lo)))
        return t * t * (3 - 2 * t)
    }
}
