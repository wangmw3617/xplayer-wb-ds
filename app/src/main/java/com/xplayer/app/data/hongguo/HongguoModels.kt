package com.xplayer.app.data.hongguo

import android.net.Uri
import com.xplayer.app.data.source.NetworkUrlSource
import dev.openhongguo.Episode
import dev.openhongguo.Series
import java.util.Locale

object HongguoUri {
    private const val SCHEME = "hongguo"

    data class Parsed(
        val seriesId: String,
        val episodeId: String,
        val episodeNumber: Int = 0,
        val seriesTitle: String = "",
        val episodeTitle: String = "",
        val coverUrl: String = "",
    )

    fun build(
        seriesId: String,
        episodeId: String,
        episodeNumber: Int = 0,
        seriesTitle: String = "",
        episodeTitle: String = "",
        coverUrl: String = "",
    ): String {
        val b = Uri.Builder()
            .scheme(SCHEME)
            .authority(seriesId)
            .appendPath(episodeId)
        if (episodeNumber > 0) b.appendQueryParameter("ep", episodeNumber.toString())
        if (seriesTitle.isNotBlank()) b.appendQueryParameter("st", seriesTitle)
        if (episodeTitle.isNotBlank()) b.appendQueryParameter("et", episodeTitle)
        if (coverUrl.isNotBlank()) b.appendQueryParameter("cov", coverUrl)
        return b.build().toString()
    }

    fun parse(raw: String): Parsed? {
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        if (!SCHEME.equals(uri.scheme, ignoreCase = true)) return null
        val seriesId = uri.authority?.takeIf { it.isNotBlank() } ?: return null
        val episodeId = uri.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        return Parsed(
            seriesId = seriesId,
            episodeId = episodeId,
            episodeNumber = uri.getQueryParameter("ep")?.toIntOrNull() ?: 0,
            seriesTitle = uri.getQueryParameter("st").orEmpty(),
            episodeTitle = uri.getQueryParameter("et").orEmpty(),
            coverUrl = uri.getQueryParameter("cov").orEmpty(),
        )
    }

    fun isHongguoKey(raw: String): Boolean =
        raw.startsWith("$SCHEME://", ignoreCase = true)
}

data class PreparedHongguoPlayback(
    val current: NetworkUrlSource,
    val playlist: List<NetworkUrlSource>,
    val playlistIndex: Int,
)

data class HongguoSeriesDetailBundle(
    val series: Series,
    val episodes: List<Episode>,
)

object HongguoFormatters {

    val DISCOVER_CHANNELS = listOf("推荐", "真人剧", "漫剧", "电影", "找剧", "经典", "大视听")

    val SEARCH_FILTER_OPTIONS = listOf(
        "真人剧" to "content_type_short_play",
        "漫剧" to "content_type_dynamic_comic",
        "AI剧" to "content_type_ai_dynamic_comic",
        "影视剧" to "content_type_long_video",
        "未看过" to "search_range_unread",
    )

    val SEARCH_TABS = listOf("综合", "剧集", "视频", "小说", "讨论")

    fun episodeDisplayTitle(seriesTitle: String, episode: Episode): String {
        val numTag = if (episode.number > 0) "第${episode.number}集" else episode.title
        val cleanEp = episode.title.trim()
        val tail = if (cleanEp.isNotBlank() && cleanEp != numTag && !cleanEp.contains("第${episode.number}集")) {
            "$numTag · $cleanEp"
        } else {
            numTag
        }
        return if (seriesTitle.isNotBlank()) "$seriesTitle · $tail" else tail
    }

    fun compactCount(value: Long): String = when {
        value <= 0L -> ""
        value >= 100_000_000L -> String.format(Locale.US, "%.1f亿", value / 100_000_000.0)
        value >= 10_000L -> String.format(Locale.US, "%.1f万", value / 10_000.0)
        else -> value.toString()
    }
}
