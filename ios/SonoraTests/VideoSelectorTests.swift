import XCTest
@testable import Sonora

final class VideoSelectorTests: XCTestCase {
    private func v(_ itag: Int, _ h: Int, h264: Bool = true, audio: Bool = false) -> VideoCandidate {
        VideoCandidate(url: URL(string: "https://v.googlevideo.com/?itag=\(itag)")!, height: h, isH264MP4: h264, hasAudio: audio)
    }
    private let aac = AudioCandidate(url: URL(string: "https://a.googlevideo.com/?itag=140")!, itag: 140, bitrateBps: 128_000, isAAC: true, mimeType: "audio/mp4")
    private let hls = URL(string: "https://manifest.googlevideo.com/hls.m3u8")!

    private var typical: [VideoCandidate] {
        [v(18, 360, audio: true), v(134, 360), v(136, 720), v(137, 1080), v(247, 720, h264: false), v(248, 1080, h264: false)]
    }

    func testHLSComesFirst() {
        let sources = VideoSelector.sources(hls: hls, video: typical, audio: [aac], maxHeight: 720)
        XCTAssertEqual(sources.first, .hls(hls))
        XCTAssertEqual(sources.count, 3)
    }

    func testCompositePicksH264AtOrBelowTarget() {
        let sources = VideoSelector.sources(hls: nil, video: typical, audio: [aac], maxHeight: 720)
        XCTAssertEqual(sources.first, .composite(video: typical[2].url, audio: aac.url, height: 720))
        XCTAssertEqual(sources.last, .muxed(typical[0].url, height: 360))
    }

    func testVP9IsNeverUsed() {
        let vp9Only = typical.filter { !$0.isH264MP4 }
        XCTAssertTrue(VideoSelector.sources(hls: nil, video: vp9Only, audio: [aac], maxHeight: 1080).isEmpty)
    }

    func testNoAudioMeansNoComposite() {
        let sources = VideoSelector.sources(hls: nil, video: typical, audio: [], maxHeight: 1080)
        XCTAssertEqual(sources, [.muxed(typical[0].url, height: 360)])
    }

    func testLowestWhenNothingFits() {
        let hd = [v(136, 720), v(137, 1080)]
        XCTAssertEqual(VideoSelector.sources(hls: nil, video: hd, audio: [aac], maxHeight: 360).first,
                       .composite(video: hd[0].url, audio: aac.url, height: 720))
    }
}
