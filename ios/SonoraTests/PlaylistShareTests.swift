import XCTest
@testable import Sonora

/// Same cases as Android's PlaylistShareTest, so both apps read each other's shares.
final class PlaylistShareTests: XCTestCase {
    private func id(_ i: Int) -> String { "vid" + String(repeating: "0", count: 8 - String(i).count) + String(i) }
    private func track(_ i: Int) -> Track { Track(id: id(i), title: "Song \(i)", artist: "Artist \(i)", durationSec: 200, thumbnailURL: nil) }

    func testRoundTripSmallPlaylist() {
        let tracks = (1...12).map(track)
        let msg = PlaylistShare.message(name: "Late Night Drive", tracks: tracks)
        XCTAssertTrue(msg.contains("“Late Night Drive” · 12 songs"))
        XCTAssertTrue(msg.contains("…and 2 more"))
        XCTAssertEqual(msg.components(separatedBy: "watch_videos").count - 1, 1)
        let shared = PlaylistShare.parse(msg)
        XCTAssertEqual(shared?.name, "Late Night Drive")
        XCTAssertEqual(shared?.ids, tracks.map(\.id))
    }

    func testBigPlaylistIsSplitIntoPartsAndMergedBack() {
        let tracks = (1...120).map(track)
        XCTAssertEqual(PlaylistShare.links(name: "Gym", ids: tracks.map(\.id)).count, 3)
        let shared = PlaylistShare.parse("check this out!\n" + PlaylistShare.message(name: "Gym", tracks: tracks))
        XCTAssertEqual(shared?.ids, tracks.map(\.id))
    }

    func testNamesWithSpacesAndOtherScriptsSurvive() {
        for name in ["Dil Diyan Gallan ❤️", "سکون", "Rock & Roll = fun?", "100% Bhangra"] {
            XCTAssertEqual(PlaylistShare.parse(PlaylistShare.links(name: name, ids: [id(1), id(2)])[0])?.name, name)
        }
    }

    func testAndroidStyleLinkParses() {
        // Android encodes spaces as +.
        let shared = PlaylistShare.parse("https://www.youtube.com/watch_videos?video_ids=\(id(1)),\(id(2))&sonora=Road+Trip+%F0%9F%9A%97.")
        XCTAssertEqual(shared?.name, "Road Trip 🚗")
        XCTAssertEqual(shared?.ids, [id(1), id(2)])
    }

    func testDuplicatesAndJunkIdsAreDropped() {
        let shared = PlaylistShare.parse("https://youtube.com/watch_videos?video_ids=\(id(1)),bad,\(id(1)),\(id(2))")
        XCTAssertEqual(shared?.name, "Shared playlist")
        XCTAssertEqual(shared?.ids, [id(1), id(2)])
    }

    func testListOfOrdinaryLinksIsAPlaylistButOneLinkIsNot() {
        let two = "https://youtu.be/\(id(1))?si=x and https://www.youtube.com/watch?v=\(id(2))&t=3"
        XCTAssertEqual(PlaylistShare.parse(two)?.ids, [id(1), id(2)])
        XCTAssertNil(PlaylistShare.parse("https://youtu.be/\(id(1))"))
        XCTAssertNil(PlaylistShare.parse("no links here"))
    }
}
