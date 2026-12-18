import XCTest
@testable import Sonora

final class InnerTubeParserTests: XCTestCase {
    private func json(_ s: String) -> Any { try! JSONSerialization.jsonObject(with: Data(s.utf8)) }

    func testMusicSearch() {
        let response = json("""
        {"contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
          {"musicShelfRenderer":{"contents":[
            {"musicResponsiveListItemRenderer":{
              "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[
                {"url":"https://lh3.googleusercontent.com/abc=w60-h60-l90-rj","width":60,"height":60},
                {"url":"https://lh3.googleusercontent.com/abc=w120-h120-l90-rj","width":120,"height":120}]}}},
              "flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Midnight City"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                  {"text":"M83"},{"text":" • "},{"text":"Hurry Up, We're Dreaming"},{"text":" • "},{"text":"4:04"}]}}}],
              "playlistItemData":{"videoId":"dX3k_QDnzHE"}}},
            {"musicResponsiveListItemRenderer":{
              "flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song Two"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
                  {"text":"Song"},{"text":" • "},{"text":"Artist A"},{"text":" & "},{"text":"Artist B"},{"text":" • "},{"text":"1:02:03"}]}}}],
              "overlay":{"musicItemThumbnailOverlayRenderer":{"content":{"musicPlayButtonRenderer":{"playNavigationEndpoint":{"watchEndpoint":{"videoId":"abcdefghijk"}}}}}}}}
          ],"continuations":[{"nextContinuationData":{"continuation":"TOKEN123"}}]}}
        ]}}}}]}}}
        """)
        let page = InnerTube.parseSearch(response, client: .music)
        XCTAssertEqual(page.tracks.count, 2)
        XCTAssertEqual(page.continuation, "TOKEN123")

        let first = page.tracks[0]
        XCTAssertEqual(first.id, "dX3k_QDnzHE")
        XCTAssertEqual(first.title, "Midnight City")
        XCTAssertEqual(first.artist, "M83")
        XCTAssertEqual(first.durationSec, 244)
        XCTAssertEqual(first.thumbnailURL?.absoluteString, "https://lh3.googleusercontent.com/abc=w544-h544-l90-rj")

        let second = page.tracks[1]
        XCTAssertEqual(second.id, "abcdefghijk")
        XCTAssertEqual(second.artist, "Artist A & Artist B")
        XCTAssertEqual(second.durationSec, 3723)
    }

    func testVideoSearchSkipsLiveStreams() {
        let response = json("""
        {"contents":{"twoColumnSearchResultsRenderer":{"primaryContents":{"sectionListRenderer":{"contents":[
          {"itemSectionRenderer":{"contents":[
            {"videoRenderer":{"videoId":"VIDEO000001","title":{"runs":[{"text":"A video"}]},
              "ownerText":{"runs":[{"text":"Some Channel"}]},"lengthText":{"simpleText":"3:30"},
              "thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/VIDEO000001/hq720.jpg","width":720}]}}},
            {"videoRenderer":{"videoId":"LIVE0000001","title":{"runs":[{"text":"Live now"}]}}}
          ]}},
          {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT"}}}}
        ]}}}}}
        """)
        let page = InnerTube.parseSearch(response, client: .web)
        XCTAssertEqual(page.tracks.map(\.id), ["VIDEO000001"])
        XCTAssertEqual(page.tracks.first?.artist, "Some Channel")
        XCTAssertEqual(page.tracks.first?.durationSec, 210)
        XCTAssertEqual(page.tracks.first?.thumbnailURL?.absoluteString, "https://i.ytimg.com/vi/VIDEO000001/hqdefault.jpg")
        XCTAssertEqual(page.continuation, "NEXT")
    }

    func testRadio() {
        let response = json("""
        {"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"musicQueueRenderer":{"content":{"playlistPanelRenderer":{"contents":[
          {"playlistPanelVideoRenderer":{"videoId":"SEED0000001","title":{"runs":[{"text":"Seed"}]},
            "longBylineText":{"runs":[{"text":"Artist"},{"text":" • "},{"text":"Album"},{"text":" • "},{"text":"2024"}]},
            "lengthText":{"runs":[{"text":"3:00"}]}}},
          {"playlistPanelVideoRenderer":{"videoId":"NEXT0000001","title":{"runs":[{"text":"Next"}]},
            "longBylineText":{"runs":[{"text":"Other"}]},"lengthText":{"runs":[{"text":"2:15"}]}}},
          {"playlistPanelVideoRenderer":{"videoId":"SEED0000001","title":{"runs":[{"text":"Duplicate"}]}}}
        ]}}}}}}]}}}}}
        """)
        let tracks = InnerTube.parseRadio(response)
        XCTAssertEqual(tracks.map(\.id), ["SEED0000001", "NEXT0000001"])
        XCTAssertEqual(tracks[0].artist, "Artist")
        XCTAssertEqual(tracks[0].durationSec, 180)
        XCTAssertEqual(tracks[1].durationSec, 135)
    }
}
