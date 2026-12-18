package com.sonora.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PlaylistOpsTest {
    private fun t(id: String) = Track(id, "Title $id", "Artist", 180, null)
    private val p = Playlist("p1", "Gym", listOf(t("a"), t("b"), t("c")), 1L)

    @Test fun addSkipsDuplicates() {
        assertEquals(listOf("a", "b", "c", "d"), PlaylistOps.add(p, t("d")).tracks.map { it.id })
        assertSame(p, PlaylistOps.add(p, t("b")))
    }

    @Test fun removeAndMove() {
        assertEquals(listOf("a", "c"), PlaylistOps.removeAt(p, 1).tracks.map { it.id })
        assertSame(p, PlaylistOps.removeAt(p, 9))
        assertEquals(listOf("c", "a", "b"), PlaylistOps.move(p, 2, 0).tracks.map { it.id })
        assertEquals(listOf("b", "a", "c"), PlaylistOps.move(p, 0, 1).tracks.map { it.id })
        assertSame(p, PlaylistOps.move(p, 0, 5))
    }

    @Test fun namesAreCleaned() {
        assertEquals("Road trip", PlaylistOps.cleanName("  Road trip  "))
        assertEquals("My playlist", PlaylistOps.cleanName("   "))
        assertEquals(80, PlaylistOps.cleanName("x".repeat(200)).length)
    }

    @Test fun jsonRoundTrip() {
        val back = PlaylistOps.fromJson(PlaylistOps.toJson(listOf(p, p.copy(id = "p2", name = "Empty", tracks = emptyList()))))
        assertEquals(listOf("p1", "p2"), back.map { it.id })
        assertEquals(p.tracks, back[0].tracks)
        assertEquals("Empty", back[1].name)
        assertEquals(540L, back[0].totalSec)
    }
}
