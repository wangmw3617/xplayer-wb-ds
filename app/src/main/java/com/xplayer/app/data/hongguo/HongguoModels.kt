package com.xplayer.app.data.hongguo

import android.net.Uri
import com.xplayer.app.data.source.NetworkUrlSource
import dev.openhongguo.ContentType
import dev.openhongguo.Episode
import dev.openhongguo.InfoKind
import dev.openhongguo.Series
import dev.openhongguo.SeriesStatus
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

/**
 * 红果短剧预览补充元数据：聚合榜单/新剧/热搜/作品列表及 `getSeriesBatch` 的热度、播放量、
 * 追剧数、点赞数、完结状态与主创信息，供首页、频道网格与预览弹窗共享展示。
 */
data class HongguoPreviewMeta(
    val seriesId: String,
    val heatScore: Long = 0L,
    val heatLabel: String = "",
    val playCount: Long = 0L,
    val followCount: Long = 0L,
    val diggCount: Long = 0L,
    val statusCode: Int = -1,
    val contentTypeCode: Int = 0,
    val category: String = "",
    val author: String = "",
    val rightText: String = "",
    val episodeCount: Int = 0,
    val description: String = "",
    val actors: String = "",
    val extraTags: List<String> = emptyList(),
) {
    fun mergeWith(incoming: HongguoPreviewMeta): HongguoPreviewMeta = HongguoPreviewMeta(
        seriesId = seriesId,
        heatScore = maxOf(heatScore, incoming.heatScore),
        heatLabel = incoming.heatLabel.ifBlank { heatLabel },
        playCount = maxOf(playCount, incoming.playCount),
        followCount = maxOf(followCount, incoming.followCount),
        diggCount = maxOf(diggCount, incoming.diggCount),
        statusCode = if (incoming.statusCode >= 0) incoming.statusCode else statusCode,
        contentTypeCode = if (incoming.contentTypeCode != 0) incoming.contentTypeCode else contentTypeCode,
        category = incoming.category.ifBlank { category },
        author = incoming.author.ifBlank { author },
        rightText = incoming.rightText.ifBlank { rightText },
        episodeCount = if (incoming.episodeCount > 0) incoming.episodeCount else episodeCount,
        description = incoming.description.ifBlank { description },
        actors = incoming.actors.ifBlank { actors },
        extraTags = (extraTags + incoming.extraTags).filter { it.isNotBlank() }.distinct(),
    )

    val displayHeat: String
        get() = HongguoFormatters.resolveHeatLabel(heatScore, heatLabel)

    val hasDetailedStats: Boolean
        get() = heatScore > 0L || playCount > 0L || followCount > 0L || diggCount > 0L || statusCode >= 0
}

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

    /** 校验是否为合法的红果数字短剧 ID（与 openhongguo SDK `validID` 约束一致，避免 batch 整批报错） */
    fun isValidSeriesId(id: String): Boolean =
        id.length in 4..25 && id.all { it in '0'..'9' }

    fun resolveHeatLabel(heatScore: Long, heatLabel: String): String {
        val clean = heatLabel.trim()
        if (heatScore > 0L) {
            val numericText = compactCount(heatScore)
            if (clean.isNotBlank() && (clean.contains("热度") || clean.contains("推荐") || clean.contains("预约"))) {
                return clean
            }
            return if (numericText.isNotEmpty()) "${numericText}热度" else clean
        }
        if (clean.isBlank()) return ""
        val asLong = clean.toLongOrNull()
        return if (asLong != null && asLong > 0L) {
            "${compactCount(asLong)}热度"
        } else {
            clean
        }
    }

    fun fromSeries(series: Series): HongguoPreviewMeta {
        val actors = series.rows
            .firstOrNull { it.kind == InfoKind.TWO_ACTORS && it.text.isNotBlank() }
            ?.text
            ?.trim()
            .orEmpty()
        val extraTags = series.rows
            .filter {
                it.kind == InfoKind.CATEGORY ||
                    it.kind == InfoKind.TAGS ||
                    it.kind == InfoKind.PLOT_TAG ||
                    it.kind == InfoKind.SCORE ||
                    it.kind == InfoKind.RANK_SCORE
            }
            .map { it.text.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        return HongguoPreviewMeta(
            seriesId = series.id,
            heatScore = series.heat,
            heatLabel = if (series.heat > 0L) "${compactCount(series.heat)}热度" else "",
            playCount = series.playCount,
            followCount = series.followCount,
            diggCount = series.diggCount,
            statusCode = series.status.value,
            contentTypeCode = series.contentType.value,
            category = series.category.trim(),
            author = series.author.trim(),
            rightText = series.rightText.trim(),
            episodeCount = series.episodeCount,
            description = series.description.trim(),
            actors = actors,
            extraTags = (series.subtitles + extraTags).map { it.trim() }.filter { it.isNotBlank() }.distinct(),
        )
    }

    fun statusBadgeKey(statusCode: Int): Int = when (statusCode) {
        SeriesStatus.END.value -> 1
        SeriesStatus.UPDATED_TODAY.value -> 2
        SeriesStatus.UPDATE_STOPPED.value -> 3
        SeriesStatus.UPDATING.value -> 0
        else -> -1
    }

    fun contentTypeKey(contentTypeCode: Int): Int = when (contentTypeCode) {
        ContentType.SHORT_SERIES.value, ContentType.SHORT_PLAY.value -> 1
        ContentType.MOTION_COMIC.value -> 2
        ContentType.MOVIE.value -> 3
        ContentType.TELE_PLAY.value -> 4
        ContentType.UNREAL_SHORT_PLAY.value -> 5
        else -> 0
    }
}
