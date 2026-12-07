package com.xplayer.app.data.repository

import com.xplayer.app.data.local.HdrType
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.SourceType
import com.xplayer.app.data.local.VideoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRecommendationEngineTest {

    @Test
    fun returnsEmptyWhenNoVideos() {
        val result = LocalRecommendationEngine.recommend(
            videos = emptyList(),
            history = emptyList(),
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun prioritizesContinueWatchingThenNextUpThenHighSpecThenRecent() {
        val folder = "/storage/emulated/0/Shows/Drama"
        val ep1 = VideoEntity(
            path = "$folder/ep01.mkv",
            folderPath = folder,
            title = "ep01",
            durationMs = 1_800_000L,
            dateModified = 100L,
        )
        val ep2 = VideoEntity(
            path = "$folder/ep02.mkv",
            folderPath = folder,
            title = "ep02",
            durationMs = 1_800_000L,
            dateModified = 200L,
        )
        val inProgress = VideoEntity(
            path = "/storage/emulated/0/Movies/movie.mp4",
            folderPath = "/storage/emulated/0/Movies",
            title = "movie",
            durationMs = 3_600_000L,
            dateModified = 150L,
        )
        val hdr4k = VideoEntity(
            path = "/storage/emulated/0/4K/demo.mkv",
            folderPath = "/storage/emulated/0/4K",
            title = "demo",
            durationMs = 600_000L,
            width = 3840,
            height = 2160,
            hdrType = HdrType.DOLBY_VISION,
            dateModified = 120L,
        )
        val freshClip = VideoEntity(
            path = "/storage/emulated/0/Clips/clip.mp4",
            folderPath = "/storage/emulated/0/Clips",
            title = "clip",
            durationMs = 120_000L,
            dateModified = 500L,
        )

        val history = listOf(
            PlaybackHistoryEntity(
                mediaId = ep1.path,
                sourceType = SourceType.LOCAL,
                title = ep1.title,
                folderPath = folder,
                lastPositionMs = 1_780_000L,
                durationMs = 1_800_000L,
                completed = true,
                lastPlayedAt = 2_000L,
            ),
            PlaybackHistoryEntity(
                mediaId = inProgress.path,
                sourceType = SourceType.LOCAL,
                title = inProgress.title,
                folderPath = inProgress.folderPath,
                lastPositionMs = 900_000L,
                durationMs = 3_600_000L,
                completed = false,
                lastPlayedAt = 1_000L,
            ),
        )

        val result = LocalRecommendationEngine.recommend(
            videos = listOf(ep1, ep2, inProgress, hdr4k, freshClip),
            history = history,
            limit = 10,
        )

        assertEquals(listOf(inProgress.path, ep2.path, hdr4k.path, freshClip.path), result.map { it.video.path })
        assertEquals(
            listOf(
                RecommendReason.CONTINUE,
                RecommendReason.NEXT_UP,
                RecommendReason.HIGH_SPEC,
                RecommendReason.RECENT,
            ),
            result.map { it.reason },
        )
    }

    @Test
    fun filtersByFolderPathAndRespectsLimit() {
        val folderA = "/Movies/A"
        val folderB = "/Movies/B"
        val v1 = VideoEntity(path = "$folderA/1.mp4", folderPath = folderA, title = "1", dateModified = 30L)
        val v2 = VideoEntity(path = "$folderA/2.mp4", folderPath = folderA, title = "2", dateModified = 20L)
        val v3 = VideoEntity(path = "$folderA/3.mp4", folderPath = folderA, title = "3", dateModified = 10L)
        val other = VideoEntity(path = "$folderB/other.mp4", folderPath = folderB, title = "other", dateModified = 99L)

        val scoped = LocalRecommendationEngine.recommend(
            videos = listOf(v1, v2, v3, other),
            history = emptyList(),
            folderPathFilter = folderA,
            limit = 2,
        )

        assertEquals(2, scoped.size)
        assertTrue(scoped.all { it.video.folderPath == folderA })
    }
}
