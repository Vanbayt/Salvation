package org.akanework.gramophone.logic.utils

import org.akanework.gramophone.logic.api.TrackAudioFeature
import org.akanework.gramophone.logic.stats.AffinityProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShuffleUtilsTest {

    private data class TestTrack(
        val id: String,
        val title: String,
        val artist: String,
        val album: String
    )

    private fun buildLibrary1391(): List<TestTrack> {
        val list = ArrayList<TestTrack>(1391)
        var idCounter = 1
        // Heavy artist #1: 40 Behemoth tracks across 4 albums
        for (i in 0 until 40) {
            val alb = "Album ${(i % 4) + 1} (2018 Remaster)"
            val featSuffix = if (i % 5 == 0) " feat. Guest Artist" else ""
            list.add(TestTrack((idCounter++).toString(), "Behemoth Song $i", "Behemoth$featSuffix", alb))
        }
        // Heavy artist #2: 30 Iron Maiden tracks across 3 albums
        for (i in 0 until 30) {
            list.add(TestTrack((idCounter++).toString(), "Maiden Song $i", "Iron Maiden", "Maiden Album ${(i % 3) + 1}"))
        }
        // Remaining 1321 tracks spread across 330 artists
        while (list.size < 1391) {
            val artistIdx = (idCounter % 330) + 1
            list.add(
                TestTrack(
                    id = (idCounter++).toString(),
                    title = "Track $idCounter",
                    artist = "Artist $artistIdx",
                    album = "Album ${artistIdx}_A"
                )
            )
        }
        return list
    }

    @Test
    fun uniformShufflePreservesAll1391UniqueTracksAndDispersesArtists() {
        val lib = buildLibrary1391()
        val res = ShuffleUtils.smartShuffle(
            items = lib,
            getArtist = { it.artist },
            getAlbum = { it.album },
            getId = { it.id },
            getTitle = { it.title },
            collectionKey = "test_lib_1391"
        )

        assertEquals(1391, res.size)
        assertEquals(lib.map { it.id }.toSet(), res.map { it.id }.toSet())

        // Verify zero back-to-back primary-artist collisions
        var adjacentSameArtist = 0
        for (i in 0 until res.size - 1) {
            val a1 = ShuffleUtils.extractPrimaryArtist(res[i].artist)
            val a2 = ShuffleUtils.extractPrimaryArtist(res[i + 1].artist)
            if (a1 == a2) adjacentSameArtist++
        }
        assertEquals("Expected zero adjacent primary-artist collisions", 0, adjacentSameArtist)

        // Verify Behemoth (40 tracks) is dispersed fairly (not clustered in top 50)
        val behemothInTop50 = res.take(50).count { ShuffleUtils.extractPrimaryArtist(it.artist) == "behemoth" }
        assertTrue("Behemoth tracks in top 50 should be <= 5, got $behemothInTop50", behemothInTop50 <= 5)
    }

    @Test
    fun uniformShuffleDoesNotLockTopAcrossRuns() {
        val lib = buildLibrary1391()
        val firstTracks = HashSet<String>()
        for (run in 0 until 8) {
            val res = ShuffleUtils.smartShuffle(
                items = lib,
                getArtist = { it.artist },
                getAlbum = { it.album },
                getId = { it.id },
                collectionKey = "test_fairness"
            )
            firstTracks.add(res.first().id)
        }
        assertTrue("Expected distinct starting tracks across runs, got ${firstTracks.size}", firstTracks.size >= 6)
    }

    @Test
    fun recentlyPlayedCooldownPushesPlayedTracksLater() {
        val lib = buildLibrary1391()
        val recentlyPlayed = (1..100).map { it.toString() }.toSet()
        val res = ShuffleUtils.smartShuffle(
            items = lib,
            getArtist = { it.artist },
            getAlbum = { it.album },
            getId = { it.id },
            collectionKey = "test_cooldown",
            recentlyPlayedIds = recentlyPlayed
        )

        assertEquals(1391, res.size)
        val recentInTop200 = res.take(200).count { it.id in recentlyPlayed }
        assertTrue("Expected few or zero recently played tracks in top 200, got $recentInTop200", recentInTop200 <= 10)
    }

    @Test
    fun myMixWeightedShuffleBoostsAffinityWithoutClusteringArtist() {
        val lib = buildLibrary1391()
        val megaIds = (1..25).map { it.toString() }.toSet() // All Behemoth tracks 1..25
        val affinity = AffinityProfile(
            megaRepeatTrackIds = megaIds,
            hotArtists = setOf("iron maiden")
        )

        val res = ShuffleUtils.smartShuffle(
            items = lib,
            getArtist = { it.artist },
            getAlbum = { it.album },
            getId = { it.id },
            collectionKey = "test_mymix",
            affinityProfile = affinity
        )

        assertEquals(1391, res.size)
        assertEquals(lib.map { it.id }.toSet(), res.map { it.id }.toSet())

        // Even with all 25 mega-repeats belonging to Behemoth, zero adjacent collisions should occur
        var adjacentSameArtist = 0
        for (i in 0 until res.size - 1) {
            val a1 = ShuffleUtils.extractPrimaryArtist(res[i].artist)
            val a2 = ShuffleUtils.extractPrimaryArtist(res[i + 1].artist)
            if (a1 == a2) adjacentSameArtist++
        }
        assertEquals("Expected zero adjacent artist collisions even in My Mix", 0, adjacentSameArtist)
    }

    @Test
    fun canonicalTitleDedupSeparatesStudioLiveAndRemasterEditions() {
        assertEquals("fear of the dark", ShuffleUtils.normalizeTitleKey("Fear of the Dark (2015 Remaster)"))
        assertEquals("fear of the dark", ShuffleUtils.normalizeTitleKey("Fear of the Dark - Live at Rock in Rio"))
        assertEquals("fear of the dark", ShuffleUtils.normalizeTitleKey("Fear of the Dark (Live)"))

        val lib = buildLibrary1391().toMutableList()
        // Add 4 variants of the same song across different artist names so artist window isn't masking title dedup
        lib[10] = TestTrack("t_v1", "Fear of the Dark", "Artist X1", "Alb 1")
        lib[11] = TestTrack("t_v2", "Fear of the Dark (2015 Remaster)", "Artist X2", "Alb 2")
        lib[12] = TestTrack("t_v3", "Fear of the Dark (Live at Rock in Rio)", "Artist X3", "Alb 3")
        lib[13] = TestTrack("t_v4", "Fear of the Dark - Acoustic", "Artist X4", "Alb 4")

        val res = ShuffleUtils.smartShuffle(
            items = lib,
            getArtist = { it.artist },
            getAlbum = { it.album },
            getId = { it.id },
            getTitle = { it.title },
            collectionKey = "test_title_dedup"
        )

        val positions = res.mapIndexedNotNull { idx, t ->
            if (ShuffleUtils.normalizeTitleKey(t.title) == "fear of the dark") idx else null
        }
        assertEquals(4, positions.size)
        for (k in 0 until positions.size - 1) {
            val gap = positions[k + 1] - positions[k]
            assertTrue("Expected canonical title gap >= 20, got $gap at ${positions}", gap >= 20)
        }
    }

    @Test
    fun smoothRecencyAndMicroFlowPreserveAllTracksAndDispersion() {
        val lib = buildLibrary1391()
        val now = System.currentTimeMillis()
        val lastPlayedMap = HashMap<String, Long>()
        // IDs 1..60 played < 2h ago
        for (i in 1..60) {
            lastPlayedMap[i.toString()] = now - 2L * 3600L * 1000L
        }
        // IDs 200..260 played 45 days ago (Forgotten Gems)
        for (i in 200..260) {
            lastPlayedMap[i.toString()] = now - 45L * 24L * 3600L * 1000L
        }
        val features = lib.associate { t ->
            val n = t.id.toInt()
            t.id to TrackAudioFeature(
                trackId = n.toLong(),
                bpm = 90.0 + (n % 60),
                energy = 0.2 + (n % 8) * 0.1,
                tags = listOf(if (n % 2 == 0) "metal" else "rock")
            )
        }

        val res = ShuffleUtils.smartShuffle(
            items = lib,
            getArtist = { it.artist },
            getAlbum = { it.album },
            getId = { it.id },
            getTitle = { it.title },
            collectionKey = "test_recency_flow",
            lastPlayedMsMap = lastPlayedMap,
            audioFeatures = features
        )

        assertEquals(1391, res.size)
        assertEquals(lib.map { it.id }.toSet(), res.map { it.id }.toSet())
        val freshRecentInTop150 = res.take(150).count { (it.id.toIntOrNull() ?: 0) in 1..60 }
        assertTrue("Recently played tracks (<6h) should rarely appear in top 150, got $freshRecentInTop150", freshRecentInTop150 <= 10)
    }
}
