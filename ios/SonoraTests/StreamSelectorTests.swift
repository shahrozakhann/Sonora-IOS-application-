import XCTest
@testable import Sonora

final class StreamSelectorTests: XCTestCase {
    private func c(_ itag: Int, _ kbps: Int, aac: Bool) -> AudioCandidate {
        AudioCandidate(url: URL(string: "https://rr1.googlevideo.com/videoplayback?itag=\(itag)")!,
                       itag: itag, bitrateBps: kbps * 1000, isAAC: aac, mimeType: aac ? "audio/mp4" : "audio/webm")
    }

    // What YouTube typically serves for a music video.
    private var typical: [AudioCandidate] {
        [c(249, 50, aac: false), c(250, 70, aac: false), c(251, 160, aac: false), c(139, 48, aac: true), c(140, 128, aac: true)]
    }

    func testBestPicksHighestAAC() {
        XCTAssertEqual(StreamSelector.choose(typical, quality: .best)?.itag, 140)
        XCTAssertEqual(StreamSelector.choose(typical + [c(141, 256, aac: true)], quality: .best)?.itag, 141)
    }

    func testOpusIsNeverChosen() {
        let opusOnly = typical.filter { !$0.isAAC }
        XCTAssertNil(StreamSelector.choose(opusOnly, quality: .best))
    }

    func testBalancedAndDataSaver() {
        XCTAssertEqual(StreamSelector.choose(typical + [c(141, 256, aac: true)], quality: .balanced)?.itag, 140)
        XCTAssertEqual(StreamSelector.choose(typical, quality: .dataSaver)?.itag, 139)
    }

    func testQueryValue() {
        let url = URL(string: "https://x.googlevideo.com/videoplayback?expire=1&itag=140&clen=3456789")!
        XCTAssertEqual(StreamSelector.queryValue("itag", in: url), "140")
        XCTAssertEqual(StreamSelector.queryValue("clen", in: url), "3456789")
    }
}
