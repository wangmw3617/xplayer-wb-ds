package com.xplayer.app.util

import com.xplayer.app.data.hongguo.HongguoFormatters
import com.xplayer.app.data.hongguo.HongguoPreviewMeta
import com.xplayer.app.data.local.HdrType
import com.xplayer.app.data.network.isM3uFile
import com.xplayer.app.data.network.mimeForMediaName
import com.xplayer.app.data.network.normalizeRemotePath
import com.xplayer.app.data.network.parentRemotePath
import com.xplayer.app.data.scanner.MediaFormatUtils
import dev.openhongguo.ContentType
import dev.openhongguo.Episode
import dev.openhongguo.InfoKind
import dev.openhongguo.InfoRow
import dev.openhongguo.Series
import dev.openhongguo.SeriesStatus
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

        assertTrue(HongguoFormatters.isValidSeriesId("7100000000000101"))
        assertFalse(HongguoFormatters.isValidSeriesId("123"))
        assertFalse(HongguoFormatters.isValidSeriesId("abc12345"))

        assertEquals("4102.0万热度", HongguoFormatters.resolveHeatLabel(41_020_000L, ""))
        assertEquals("2550万热度", HongguoFormatters.resolveHeatLabel(41_020_000L, "2550万热度"))
        assertEquals("12.0万热度", HongguoFormatters.resolveHeatLabel(0L, "120000"))
        assertEquals("平台推荐", HongguoFormatters.resolveHeatLabel(0L, "平台推荐"))
    }

    @Test
    fun hongguoPreviewMetaExtractsAndMergesSeriesStats() {
        val series = Series(
            id = "7100000000000101",
            title = "示例短剧",
            category = "都市",
            author = "作者甲",
            episodeCount = 80,
            rightText = "全80集",
            status = SeriesStatus.END,
            contentType = ContentType.SHORT_SERIES,
            heat = 41_020_000L,
            playCount = 120_000_000L,
            followCount = 354_000L,
            diggCount = 186_000L,
            subtitles = listOf("都市", "逆袭"),
            rows = listOf(
                InfoRow(kind = InfoKind.TWO_ACTORS, text = "演员·张三 李四"),
                InfoRow(kind = InfoKind.PLOT_TAG, text = "爽剧"),
            ),
        )
        val fromSeries = HongguoFormatters.fromSeries(series)
        assertEquals("4102.0万热度", fromSeries.displayHeat)
        assertEquals(120_000_000L, fromSeries.playCount)
        assertEquals("演员·张三 李四", fromSeries.actors)
        assertEquals(1, HongguoFormatters.statusBadgeKey(fromSeries.statusCode))
        assertEquals(1, HongguoFormatters.contentTypeKey(fromSeries.contentTypeCode))

        val rankSeed = HongguoPreviewMeta(
            seriesId = "7100000000000101",
            heatLabel = "2550万热度",
            description = "简介A",
        )
        val withSummaryOnly = rankSeed.mergeWith(
            HongguoPreviewMeta(seriesId = "7100000000000101", category = "都市"),
        )
        assertEquals("2550万热度", withSummaryOnly.displayHeat)
        assertEquals("都市", withSummaryOnly.category)

        val merged = rankSeed.mergeWith(fromSeries)
        assertEquals("4102.0万热度", merged.displayHeat)
        assertEquals("简介A", merged.description)
        assertEquals(354_000L, merged.followCount)
        assertTrue("爽剧" in merged.extraTags)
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
