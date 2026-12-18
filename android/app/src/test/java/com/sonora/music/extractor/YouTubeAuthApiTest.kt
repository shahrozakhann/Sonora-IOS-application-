package com.sonora.music.extractor

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeAuthApiTest {

    @Test fun authorizationHeaderMatchesYouTubeFormat() {
        val cookies = YouTubeAuthApi.parseCookies(
            "PREF=f6=40000000; SAPISID=abcSAPISID/xyz; __Secure-1PAPISID=one1P; __Secure-3PAPISID=three3P; SID=secret"
        )
        assertEquals("abcSAPISID/xyz", cookies["SAPISID"])
        val header = YouTubeAuthApi.authorization(cookies, "https://www.youtube.com", 1_700_000_000)
        // sha1("<ts> <sid> <origin>") vectors computed independently with Python's hashlib.
        assertEquals(
            "SAPISIDHASH 1700000000_99d6a760ea023b6517d72d8fdd474546caad5db5 " +
                "SAPISID1PHASH 1700000000_a67c22613ca2fcfee698952ab5d16f06122f60e5 " +
                "SAPISID3PHASH 1700000000_05fd428e09adcfbdd59b5ad73375a4b4eb28864d",
            header,
        )
    }

    @Test fun noAuthorizationWithoutSessionCookies() {
        assertNull(YouTubeAuthApi.authorization(mapOf("PREF" to "x"), "https://www.youtube.com", 1))
    }

    @Test fun parsesClassicHistoryPage() {
        val json = JSONObject("""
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
        """)
        val page = YouTubeAuthApi.parseVideos(json)
        assertEquals(listOf("AAAAAAAAAAA", "BBBBBBBBBBB"), page.tracks.map { it.id })
        assertEquals("First video", page.tracks[0].title)
        assertEquals("Channel One", page.tracks[0].artist)
        assertEquals(245L, page.tracks[0].durationSec)
        assertEquals("Channel Two", page.tracks[1].artist)
        assertEquals(3601L, page.tracks[1].durationSec)
        assertEquals("https://i.ytimg.com/vi/AAAAAAAAAAA/hqdefault.jpg", page.tracks[0].thumbnailUrl)
        assertEquals("NEXT_PAGE", page.continuation)
    }

    @Test fun parsesNewLockupLayoutAndSkipsNonVideos() {
        val json = JSONObject("""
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
        """)
        val page = YouTubeAuthApi.parseVideos(json)
        assertEquals(1, page.tracks.size)
        val t = page.tracks[0]
        assertEquals("CCCCCCCCCCC", t.id)
        assertEquals("Lockup video", t.title)
        assertEquals("Lockup Channel", t.artist)
        assertEquals(754L, t.durationSec)
        assertNull(page.continuation)
    }

    @Test fun parsesLikedPlaylistVideos() {
        val json = JSONObject("""
        {"contents":{"playlistVideoListRenderer":{"contents":[
          {"playlistVideoRenderer":{"videoId":"DDDDDDDDDDD","title":{"runs":[{"text":"Liked one"}]},
            "shortBylineText":{"runs":[{"text":"Artist"}]},"lengthSeconds":"215"}}
        ]}}}
        """)
        val t = YouTubeAuthApi.parseVideos(json).tracks.single()
        assertEquals("Liked one", t.title)
        assertEquals("Artist", t.artist)
        assertEquals(215L, t.durationSec)
    }

    @Test fun parsesPlaylistsInBothLayouts() {
        val json = JSONObject("""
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
        """)
        val lists = YouTubeAuthApi.parsePlaylists(json)
        assertEquals(listOf("PL111", "PL222"), lists.map { it.id })
        assertEquals("Road trip", lists[0].title)
        assertEquals("42", lists[0].subtitle)
        assertEquals("https://i.ytimg.com/b.jpg", lists[0].thumbnailUrl)
        assertEquals("Gym", lists[1].title)
        assertEquals("Private • Playlist", lists[1].subtitle)
        assertEquals("https://i.ytimg.com/large.jpg", lists[1].thumbnailUrl)
    }

    @Test fun parsesProfile() {
        val json = JSONObject("""
        {"actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"header":{"activeAccountHeaderRenderer":{
          "accountName":{"simpleText":"Shah K"},"channelHandle":{"simpleText":"@shahk"},
          "accountPhoto":{"thumbnails":[{"url":"https://yt3.ggpht.com/s48"},{"url":"https://yt3.ggpht.com/s88"}]}}}}}}}]}
        """)
        val p = YouTubeAuthApi.parseProfile(json)!!
        assertEquals("Shah K", p.name)
        assertEquals("@shahk", p.handle)
        assertEquals("https://yt3.ggpht.com/s88", p.avatarUrl)
    }
}
