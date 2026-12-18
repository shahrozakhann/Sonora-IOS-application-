import XCTest
@testable import Sonora

final class MiscTests: XCTestCase {
    func testVideoIDFromLinks() {
        XCTAssertEqual(YouTubeLink.videoID(in: "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10"), "dQw4w9WgXcQ")
        XCTAssertEqual(YouTubeLink.videoID(in: "check this https://youtu.be/dQw4w9WgXcQ?si=abc"), "dQw4w9WgXcQ")
        XCTAssertEqual(YouTubeLink.videoID(in: "https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD"), "dQw4w9WgXcQ")
        XCTAssertEqual(YouTubeLink.videoID(in: "https://www.youtube.com/shorts/dQw4w9WgXcQ"), "dQw4w9WgXcQ")
        XCTAssertEqual(YouTubeLink.videoID(in: "sonora://play?v=dQw4w9WgXcQ"), "dQw4w9WgXcQ")
        XCTAssertNil(YouTubeLink.videoID(in: "daft punk"))
    }

    func testDurations() {
        XCTAssertEqual(parseDuration("4:04"), 244)
        XCTAssertEqual(parseDuration("1:02:03"), 3723)
        XCTAssertNil(parseDuration("Song"))
        XCTAssertEqual(formatDuration(244), "4:04")
        XCTAssertEqual(formatDuration(3723), "1:02:03")
        XCTAssertEqual(formatDuration(0), "--:--")
    }

    func testSponsorBlockParsing() {
        let data = Data("""
        [{"videoID":"other000001","segments":[{"segment":[1,20],"category":"sponsor"}]},
         {"videoID":"dQw4w9WgXcQ","segments":[
            {"segment":[200.5,230.0],"category":"music_offtopic"},
            {"segment":[0.0,12.0],"category":"intro"},
            {"segment":[50.0,50.4],"category":"sponsor"}]}]
        """.utf8)
        let segs = SponsorBlock.parse(data, videoID: "dQw4w9WgXcQ")
        XCTAssertEqual(segs.map(\.category), ["intro", "music_offtopic"]) // sorted, sub-second segment dropped
        XCTAssertEqual(segs.last?.label, "non-music section")
    }

    func testSplitRuns() {
        let runs: [[String: Any]] = [["text": "A"], ["text": " & "], ["text": "B"], ["text": " • "], ["text": "Album"]]
        XCTAssertEqual(InnerTube.splitRuns(runs), ["A & B", "Album"])
    }
}
