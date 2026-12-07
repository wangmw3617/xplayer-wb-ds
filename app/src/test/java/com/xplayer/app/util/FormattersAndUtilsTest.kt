package com.xplayer.app.util

import com.xplayer.app.data.hongguo.HongguoFormatters
import com.xplayer.app.data.local.HdrType
import com.xplayer.app.data.network.isM3uFile
import com.xplayer.app.data.network.mimeForMediaName
import com.xplayer.app.data.network.normalizeRemotePath
import com.xplayer.app.data.network.parentRemotePath
import com.xplayer.app.data.scanner.MediaFormatUtils
import dev.openhongguo.Episode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersAndUtilsTest {

    @Test
    fun durationFormattingHandlesMinutesHoursAndNonPositive() {
        assertEquals("00:00", Formatters.duration(0L))
        assertEquals("00:00", Formatters.duration(-100L))
        assertEquals("01:05", Formatters.duration(65_000L))
        assertEquals("1:01:05", Formatters.duration(3_665_000L))
    }

    @Test
    fun speedAndResolutionFormattingMatchDisplayRules() {
        assertEquals("1", Formatters.speed(1.0f))
        assertEquals("1.25", Formatters.speed(1.25f))
        assertEquals("2.5", Formatters.speed(2.50f))

        assertEquals("4K", Formatters.resolutionLabel(3840, 2160))
        assertEquals("4K", Formatters.resolutionLabel(2160, 3840))
        assertEquals("1080P", Formatters.resolutionLabel(1920, 800))
        assertEquals("640×360", Formatters.resolutionLabel(640, 360))
        assertEquals("", Formatters.resolutionLabel(0, 1080))
    }

    @Test
    fun codecAndHdrLabelsAreNormalized() {
        assertEquals("HEVC", Formatters.videoCodecLabel("video/hevc"))
        assertEquals("AV1", Formatters.videoCodecLabel("video/av01"))
        assertEquals("Dolby Vision", Formatters.codecLabel("video/dolby-vision", compact = false))
        assertEquals("DV", Formatters.codecLabel("video/dolby-vision", compact = true))
        assertEquals("HDR10+", Formatters.hdrShortBadge(HdrType.HDR10_PLUS))
    }

    @Test
    fun mediaFormatUtilsIdentifiesAssAndDolbyVision() {
        assertTrue(MediaFormatUtils.isAssMime("text/x-ass"))
        assertTrue(MediaFormatUtils.isAssMime("APPLICATION/X-SSA"))
        assertFalse(MediaFormatUtils.isAssMime("application/x-subrip"))

        assertTrue(MediaFormatUtils.isSubtitleMime("text/vtt"))
        assertTrue(MediaFormatUtils.isSubtitleMime("application/pgs"))
        assertFalse(MediaFormatUtils.isSubtitleMime("video/mp4"))

        assertTrue(MediaFormatUtils.isDolbyVisionMime("dvhe.05.06"))
        assertFalse(MediaFormatUtils.isDolbyVisionMime("video/hevc"))
    }

    @Test
    fun hongguoFormattersFormatEpisodeTitlesAndCounts() {
        val epNumOnly = HongguoFormatters.episodeDisplayTitle(
            seriesTitle = "示例短剧",
            episode = Episode(id = "e1", number = 12, title = "第12集"),
        )
        assertEquals("示例短剧 · 第12集", epNumOnly)

        val epNamed = HongguoFormatters.episodeDisplayTitle(
            seriesTitle = "示例短剧",
            episode = Episode(id = "e2", number = 3, title = "反转"),
        )
        assertEquals("示例短剧 · 第3集 · 反转", epNamed)

        assertEquals("", HongguoFormatters.compactCount(0L))
        assertEquals("999", HongguoFormatters.compactCount(999L))
        assertEquals("2.5万", HongguoFormatters.compactCount(25_000L))
        assertEquals("1.2亿", HongguoFormatters.compactCount(120_000_000L))
    }

    @Test
    fun networkPathAndMimeHelpersNormalizeCorrectly() {
        assertEquals("/", normalizeRemotePath(""))
        assertEquals("/", normalizeRemotePath("///"))
        assertEquals("/Movies/4K", normalizeRemotePath("Movies\\4K\\"))
        assertEquals("/Movies", parentRemotePath("/Movies/4K"))
        assertEquals("/", parentRemotePath("/Movies"))

        assertTrue(isM3uFile("live.M3U8"))
        assertTrue(isM3uFile("iptv.m3u"))
        assertFalse(isM3uFile("movie.mkv"))

        assertEquals("video/x-matroska", mimeForMediaName("demo.MKV"))
        assertEquals("application/vnd.apple.mpegurl", mimeForMediaName("stream.m3u8"))
    }
}
