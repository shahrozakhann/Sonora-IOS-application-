import XCTest
@testable import Sonora

final class YouTubeAuthAPITests: XCTestCase {
    private func json(_ s: String) -> Any { try! JSONSerialization.jsonObject(with: Data(s.utf8)) }

    func testAuthorizationHeaderMatchesYouTubeFormat() {
        let cookies = YouTubeAuthAPI.parseCookies(
            "PREF=f6=40000000; SAPISID=abcSAPISID/xyz; __Secure-1PAPISID=one1P; __Secure-3PAPISID=three3P; SID=secret"
        )
        XCTAssertEqual(cookies["SAPISID"], "abcSAPISID/xyz")
        XCTAssertEqual(cookies["PREF"], "f6=40000000")
        // Same vectors as the Android test (sha1 computed independently with Python's hashlib).
        XCTAssertEqual(
            YouTubeAuthAPI.authorization(cookies: cookies, origin: "https://www.youtube.com", now: 1_700_000_000),
            "SAPISIDHASH 1700000000_99d6a760ea023b6517d72d8fdd474546caad5db5 " +
            "SAPISID1PHASH 1700000000_a67c22613ca2fcfee698952ab5d16f06122f60e5 " +
            "SAPISID3PHASH 1700000000_05fd428e09adcfbdd59b5ad73375a4b4eb28864d"
        )
        XCTAssertNil(YouTubeAuthAPI.authorization(cookies: ["PREF": "x"], origin: "https://www.youtube.com", now: 1))
    }

    func testSessionCookieDetection() {
        XCTAssertTrue(YouTubeAccount.hasSessionCookie("a=1; SAPISID=x"))
        XCTAssertTrue(YouTubeAccount.hasSessionCookie("__Secure-3PAPISID=y"))
        XCTAssertFalse(YouTubeAccount.hasSessionCookie("PREF=1; VISITOR_INFO1_LIVE=2"))
    }

    func testClassicHistoryPage() {
        let page = YouTubeAuthAPI.parseVideos(json("""
        {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
          {"itemSectionRenderer":{"contents":[
            {"videoRenderer":{"videoId":"AAAAAAAAAAA","title":{"runs":[{"text":"First video"}]},
              "longBylineText":{"runs":[{"text":"Channel One"}]},"lengthText":{"simpleText":"4:05"}}},
            {"videoRenderer":{"videoId":"BBBBBBBBBBB","title":{"runs":[{"text":"Second"}]},
              "ownerText":{"runs":[{"text":"Channel Two"}]},"lengthText":{"simpleText":"1:00:01"}}},
            {"videoRenderer":{"videoId":"AAAAAAAAAAA","title":{"runs":[{"text":"Watched again"}]}}}
          ]}},
          {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT_PAGE"}}}}
        ]}}}}]}}}
        """))
        XCTAssertEqual(page.tracks.map(\.id), ["AAAAAAAAAAA", "BBBBBBBBBBB"])
        XCTAssertEqual(page.tracks[0].artist, "Channel One")
        XCTAssertEqual(page.tracks[0].durationSec, 245)
        XCTAssertEqual(page.tracks[1].durationSec, 3601)
        XCTAssertEqual(page.tracks[0].thumbnailURL?.absoluteString, "https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg")
        XCTAssertEqual(page.continuation, "NEXT_PAGE")
    }

    func testLockupLayoutSkipsNonVideos() {
        let page = YouTubeAuthAPI.parseVideos(json("""
        {"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
          {"lockupViewModel":{"contentId":"CCCCCCCCCCC","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
            "contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailOverlayBadgeViewModel":{"thumbnailBadges":[
              {"thumbnailBadgeViewModel":{"text":"12:34"}}]}}]}},
            "metadata":{"lockupMetadataViewModel":{"title":{"content":"Lockup video"},
              "metadata":{"contentMetadataViewModel":{"metadataRows":[
                {"metadataParts":[{"text":{"content":"Lockup Channel"}}]},
                {"metadataParts":[{"text":{"content":"1M views"}}]}]}}}}}},
          {"lockupViewModel":{"contentId":"PLxyz","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST"}}
        ]}}]}
        """))
        XCTAssertEqual(page.tracks.count, 1)
        XCTAssertEqual(page.tracks[0].title, "Lockup video")
        XCTAssertEqual(page.tracks[0].artist, "Lockup Channel")
        XCTAssertEqual(page.tracks[0].durationSec, 754)
        XCTAssertNil(page.continuation)
    }

    func testLikedPlaylistVideos() {
        let t = YouTubeAuthAPI.parseVideos(json("""
        {"contents":{"playlistVideoListRenderer":{"contents":[
          {"playlistVideoRenderer":{"videoId":"DDDDDDDDDDD","title":{"runs":[{"text":"Liked one"}]},
            "shortBylineText":{"runs":[{"text":"Artist"}]},"lengthSeconds":"215"}}]}}}
        """)).tracks.first
        XCTAssertEqual(t?.title, "Liked one")
        XCTAssertEqual(t?.artist, "Artist")
        XCTAssertEqual(t?.durationSec, 215)
    }

    func testPlaylistsInBothLayouts() {
        let lists = YouTubeAuthAPI.parsePlaylists(json("""
        {"items":[
          {"gridPlaylistRenderer":{"playlistId":"PL111","title":{"runs":[{"text":"Road trip"}]},
            "videoCountShortText":{"simpleText":"42"},
            "thumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/a.jpg"},{"url":"https://i.ytimg.com/b.jpg"}]}}},
          {"lockupViewModel":{"contentId":"PL222","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST",
            "contentImage":{"collectionThumbnailViewModel":{"primaryThumbnail":{"thumbnailViewModel":{"image":{"sources":[
              {"url":"https://i.ytimg.com/small.jpg"},{"url":"https://i.ytimg.com/large.jpg"}]}}}}},
            "metadata":{"lockupMetadataViewModel":{"title":{"content":"Gym"},
              "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Private"}},{"text":{"content":"Playlist"}}]}]}}}}}},
          {"lockupViewModel":{"contentId":"VIDEO","contentType":"LOCKUP_CONTENT_TYPE_VIDEO"}}
        ]}
        """))
        XCTAssertEqual(lists.map(\.id), ["PL111", "PL222"])
        XCTAssertEqual(lists[0].subtitle, "42")
        XCTAssertEqual(lists[0].thumbnailURL?.absoluteString, "https://i.ytimg.com/b.jpg")
        XCTAssertEqual(lists[1].title, "Gym")
        XCTAssertEqual(lists[1].subtitle, "Private • Playlist")
        XCTAssertEqual(lists[1].thumbnailURL?.absoluteString, "https://i.ytimg.com/large.jpg")
    }

    func testProfile() {
        let p = YouTubeAuthAPI.parseProfile(json("""
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
          "accountName":{"simpleText":"Shah K"},"channelHandle":{"simpleText":"@shahk"},
          "accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/s48"},{"url":"https://yt3.ggpht.com/s88"}]}}}}}}}]}
        """))
        XCTAssertEqual(p?.name, "Shah K")
        XCTAssertEqual(p?.handle, "@shahk")
        XCTAssertEqual(p?.avatarURL?.absoluteString, "https://yt3.ggpht.com/s88")
    }
}
