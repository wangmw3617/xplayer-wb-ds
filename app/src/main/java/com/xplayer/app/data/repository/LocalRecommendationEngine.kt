package com.xplayer.app.data.repository

import com.xplayer.app.data.local.HdrType
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.SourceType
import com.xplayer.app.data.local.VideoEntity
import java.io.File

enum class RecommendReason {
    CONTINUE,
    NEXT_UP,
    HIGH_SPEC,
    RECENT,
}

data class LocalRecommendation(
    val video: VideoEntity,
    val history: PlaybackHistoryEntity?,
    val reason: RecommendReason,
    val folderName: String,
)

/**
 * 本地视频智能推荐引擎（供首页与媒体库共用）：
 * 1. 未看完的续播视频；
 * 2. 基于最近观看记录自动定位同目录的下一集；
 * 3. 杜比视界 / HDR / 4K 高规格未播精选；
 * 4. 最近新增的未看视频。
 */
object LocalRecommendationEngine {

    fun recommend(
        videos: List<VideoEntity>,
        history: List<PlaybackHistoryEntity>,
        folderPathFilter: String? = null,
        limit: Int = 10,
    ): List<LocalRecommendation> {
        val scoped = if (folderPathFilter != null) {
            videos.filter { it.folderPath == folderPathFilter }
        } else {
            videos
        }
        if (scoped.isEmpty()) return emptyList()

        val progressMap = history
            .filter { it.sourceType == SourceType.LOCAL }
            .associateBy { it.mediaId }
        val byFolder = scoped.groupBy { it.folderPath }
        val picked = LinkedHashMap<String, LocalRecommendation>(limit)

        fun addPick(video: VideoEntity, reason: RecommendReason) {
            if (picked.size >= limit || video.path in picked) return
            val folderName = File(video.folderPath).name.ifBlank { video.folderPath }
            picked[video.path] = LocalRecommendation(
                video = video,
                history = progressMap[video.path],
                reason = reason,
                folderName = folderName,
            )
        }

        // 1. 进行中的视频优先推荐
        scoped.asSequence()
            .mapNotNull { video ->
                val h = progressMap[video.path] ?: return@mapNotNull null
                if (!h.completed && h.lastPositionMs > 1_000L &&
                    h.progress < PlaybackRepository.COMPLETION_THRESHOLD
                ) {
                    video to h.lastPlayedAt
                } else {
                    null
                }
            }
            .sortedByDescending { it.second }
            .take(3)
            .forEach { (video, _) -> addPick(video, RecommendReason.CONTINUE) }

        // 2. 基于最近观看定位同目录下一集
        history.asSequence()
            .filter { it.sourceType == SourceType.LOCAL }
            .take(6)
            .forEach { entry ->
                val fPath = entry.folderPath ?: return@forEach
                val folderVideos = byFolder[fPath]?.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
                    ?: return@forEach
                val idx = folderVideos.indexOfFirst { it.path == entry.mediaId }
                if (idx in 0 until folderVideos.lastIndex) {
                    val nextVideo = folderVideos[idx + 1]
                    val nextHist = progressMap[nextVideo.path]
                    if (nextHist == null || !nextHist.completed) {
                        addPick(nextVideo, RecommendReason.NEXT_UP)
                    }
                }
            }

        // 3. 高画质精选（Dolby Vision / HDR10+ / HDR10 / HLG / 4K）
        scoped.asSequence()
            .filter { video ->
                val done = progressMap[video.path]?.completed == true
                !done && (video.hdrType != HdrType.NONE || video.height >= 2160 || video.width >= 3840)
            }
            .sortedWith(
                compareByDescending<VideoEntity> { it.hdrType != HdrType.NONE }
                    .thenByDescending { it.height }
                    .thenByDescending { it.dateModified },
            )
            .take(4)
            .forEach { video -> addPick(video, RecommendReason.HIGH_SPEC) }

        // 4. 最新未看 / 补足展示
        scoped.asSequence()
            .filter { progressMap[it.path]?.completed != true }
            .sortedByDescending { it.dateModified }
            .take(limit)
            .forEach { video -> addPick(video, RecommendReason.RECENT) }

        return picked.values.toList()
    }
}
