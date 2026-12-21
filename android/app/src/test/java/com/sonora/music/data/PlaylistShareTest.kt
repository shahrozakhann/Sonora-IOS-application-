package com.sonora.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistShareTest {
    private fun id(i: Int) = "vid" + i.toString().padStart(8, '0')   // 11 characters
    private fun track(i: Int) = Track(id(i), "Song $i", "Artist $i", 200, null)

    @Test fun roundTripSmallPlaylist() {
        val tracks = (1..12).map(::track)
        val msg = PlaylistShare.message("Late Night Drive", tracks)
        assertTrue(msg.contains("“Late Night Drive” · 12 songs"))
        assertTrue(msg.contains("…and 2 more"))
        assertEquals(1, Regex("watch_videos").findAll(msg).count())
        val shared = PlaylistShare.parse(msg)!!
        assertEquals("Late Night Drive", shared.name)
        assertEquals(tracks.map { it.id }, shared.ids)
    }

    @Test fun bigPlaylistIsSplitIntoPartsAndMergedBack() {
        val tracks = (1..120).map(::track)
        val links = PlaylistShare.links("Gym", tracks.map { it.id })
        assertEquals(3, links.size)
        val shared = PlaylistShare.parse("check this out!\n" + PlaylistShare.message("Gym", tracks))!!
        assertEquals(120, shared.ids.size)
        assertEquals(tracks.map { it.id }, shared.ids)
    }

    @Test fun namesWithSpacesAndOtherScriptsSurvive() {
        for (name in listOf("Dil Diyan Gallan ❤️", "سکون", "Rock & Roll = fun?", "100% Bhangra")) {
            assertEquals(name, PlaylistShare.parse(PlaylistShare.links(name, listOf(id(1), id(2))).first())!!.name)
        }
    }

    @Test fun iosStyleLinkParses() {
        // iOS percent-encodes spaces as %20 instead of +.
        val shared = PlaylistShare.parse("https://www.youtube.com/watch_videos?video_ids=${id(1)},${id(2)}&sonora=Road%20Trip%20%F0%9F%9A%97.")!!
        assertEquals("Road Trip 🚗", shared.name)
        assertEquals(listOf(id(1), id(2)), shared.ids)
    }

    @Test fun duplicatesAndJunkIdsAreDropped() {
        val shared = PlaylistShare.parse("https://youtube.com/watch_videos?video_ids=${id(1)},bad,${id(1)},${id(2)}")!!
        assertEquals("Shared playlist", shared.name)
        assertEquals(listOf(id(1), id(2)), shared.ids)
    }

    @Test fun listOfOrdinaryLinksIsAPlaylistButOneLinkIsNot() {
        val two = "https://youtu.be/${id(1)}?si=x and https://www.youtube.com/watch?v=${id(2)}&t=3"
        assertEquals(listOf(id(1), id(2)), PlaylistShare.parse(two)!!.ids)
        assertNull(PlaylistShare.parse("https://youtu.be/${id(1)}"))
        assertNull(PlaylistShare.parse("no links here"))
    }
}
