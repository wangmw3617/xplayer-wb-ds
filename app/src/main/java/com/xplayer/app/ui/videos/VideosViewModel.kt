package com.xplayer.app.ui.videos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplayer.app.AppContainer
import com.xplayer.app.R
import com.xplayer.app.data.local.HdrType
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.SourceType
import com.xplayer.app.data.local.VideoEntity
import com.xplayer.app.data.repository.PlaybackRepository
import com.xplayer.app.data.scanner.ScanState
import com.xplayer.app.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class VideoSort { DATE, NAME, SIZE, DURATION }

enum class RecommendReason {
    CONTINUE,
    NEXT_UP,
    HIGH_SPEC,
    RECENT,
}

data class FolderItem(
    val path: String,
    val name: String,
    val videoCount: Int,
    val totalSize: Long,
    val formattedSize: String,
    val latestThumbnail: String?,
    val videos: List<VideoEntity>,
)

data class VideoListItem(
    val video: VideoEntity,
    val positionMs: Long,
    val progress: Float,
    val durationLabel: String,
    val sizeLabel: String,
    val resolutionLabel: String,
    val codecBadge: String?,
)

data class RecommendedVideoItem(
    val item: VideoListItem,
    val reason: RecommendReason,
    val folderName: String,
)

class VideosViewModel(private val container: AppContainer) : ViewModel() {

    private val videos = container.videoRepository.videos
    private val history = container.playbackRepository.history

    val scanState: StateFlow<ScanState> = container.mediaScanner.state
    val query = MutableStateFlow("")
    val sort = MutableStateFlow(VideoSort.DATE)
    val grid = MutableStateFlow(true)
    val selectedFolderPath = MutableStateFlow<String?>(null)

    val hiddenFolders: StateFlow<List<String>> = container.folderRepository.blacklisted
        .map { list -> list.map { it.folderPath } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    val folders: StateFlow<List<FolderItem>> = combine(videos, query) { videoList, rawQuery ->
        val keyword = rawQuery.trim()
        videoList.groupBy { it.folderPath }
            .mapNotNull { (path, list) ->
                val folderName = File(path).name.ifBlank { path }
                if (keyword.isNotEmpty() && !folderName.contains(keyword, ignoreCase = true) &&
                    !path.contains(keyword, ignoreCase = true)
                ) {
                    return@mapNotNull null
                }
                val sorted = list.sortedByDescending { it.dateModified }
                val totalSize = list.sumOf { it.sizeBytes }
                FolderItem(
                    path = path,
                    name = folderName,
                    videoCount = list.size,
                    totalSize = totalSize,
                    formattedSize = Formatters.size(totalSize),
                    latestThumbnail = sorted.firstOrNull { it.thumbnailPath != null }?.thumbnailPath,
                    videos = sorted,
                )
            }
            .sortedWith(
                compareByDescending<FolderItem> { it.videos.firstOrNull()?.dateModified ?: 0L }
                    .thenByDescending { it.videoCount },
            )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedFolder: StateFlow<FolderItem?> = combine(
        videos,
        selectedFolderPath,
    ) { videoList, folderPath ->
        val target = folderPath ?: return@combine null
        val list = videoList.filter { it.folderPath == target }
        if (list.isEmpty()) return@combine null
        val sorted = list.sortedByDescending { it.dateModified }
        val totalSize = list.sumOf { it.sizeBytes }
        FolderItem(
            path = target,
            name = File(target).name.ifBlank { target },
            videoCount = list.size,
            totalSize = totalSize,
            formattedSize = Formatters.size(totalSize),
            latestThumbnail = sorted.firstOrNull { it.thumbnailPath != null }?.thumbnailPath,
            videos = sorted,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val items: StateFlow<List<VideoListItem>> = combine(
        videos,
        history,
        query,
        sort,
        selectedFolderPath,
    ) { videoList, historyList, rawQuery, sortMode, folderPath ->
        val progressMap = historyList.associateBy { it.mediaId }
        val keyword = rawQuery.trim()
        videoList.asSequence()
            .filter { folderPath == null || it.folderPath == folderPath }
            .filter { keyword.isEmpty() || it.title.contains(keyword, ignoreCase = true) }
            .map { video -> video.toListItem(progressMap[video.path]) }
            .sortedWith(
                when (sortMode) {
                    VideoSort.DATE -> compareByDescending { it.video.dateModified }
                    VideoSort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.video.title }
                    VideoSort.SIZE -> compareByDescending { it.video.sizeBytes }
                    VideoSort.DURATION -> compareByDescending { it.video.durationMs }
                },
            )
            .toList()
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 智能推荐视频：
     * 1. 未看完的续播视频；
     * 2. 根据最近播放记录自动定位同文件夹的“下一集”；
     * 3. 杜比视界 / HDR / 4K 高规格未播精品；
     * 4. 最近新增的未看视频。
     */
    val recommendations: StateFlow<List<RecommendedVideoItem>> = combine(
        videos,
        history,
        selectedFolderPath,
    ) { videoList, historyList, folderPath ->
        val scoped = if (folderPath != null) {
            videoList.filter { it.folderPath == folderPath }
        } else {
            videoList
        }
        if (scoped.isEmpty()) return@combine emptyList()

        val progressMap = historyList
            .filter { it.sourceType == SourceType.LOCAL }
            .associateBy { it.mediaId }
        val byFolder = scoped.groupBy { it.folderPath }
        val picked = LinkedHashMap<String, RecommendedVideoItem>(10)

        fun addPick(video: VideoEntity, reason: RecommendReason) {
            if (picked.size >= 10 || video.path in picked) return
            val entry = progressMap[video.path]
            val folderName = File(video.folderPath).name.ifBlank { video.folderPath }
            picked[video.path] = RecommendedVideoItem(
                item = video.toListItem(entry),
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
        historyList.asSequence()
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
            .take(10)
            .forEach { video -> addPick(video, RecommendReason.RECENT) }

        picked.values.toList()
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun openFolder(path: String) {
        selectedFolderPath.value = path
    }

    fun closeFolder() {
        selectedFolderPath.value = null
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setSort(value: VideoSort) {
        sort.value = value
    }

    fun toggleView() {
        grid.value = !grid.value
    }

    fun hideFolder(path: String) {
        viewModelScope.launch {
            if (selectedFolderPath.value == path) {
                selectedFolderPath.value = null
            }
            container.folderRepository.hide(path)
            container.videoRepository.deleteInFolder(path)
        }
    }

    fun unhideFolder(path: String) {
        viewModelScope.launch {
            container.folderRepository.unhide(path)
            container.mediaScanner.triggerScan()
        }
    }

    fun rename(video: VideoEntity, newName: String) {
        viewModelScope.launch {
            val result = container.videoRepository.rename(video, newName)
            val msg = when {
                result.isSuccess -> R.string.videos_renamed
                result.exceptionOrNull() is IllegalArgumentException -> R.string.videos_rename_invalid
                result.exceptionOrNull()?.message == "exists" -> R.string.videos_rename_exists
                else -> R.string.videos_operation_failed
            }
            _messages.emit(msg)
        }
    }

    fun delete(video: VideoEntity) {
        viewModelScope.launch {
            val result = container.videoRepository.delete(video)
            _messages.emit(if (result.isSuccess) R.string.videos_deleted else R.string.videos_operation_failed)
        }
    }

    fun scan() {
        container.mediaScanner.triggerScan()
    }

    private fun VideoEntity.toListItem(entry: PlaybackHistoryEntity?): VideoListItem {
        val codec = Formatters.videoCodecLabel(videoCodec)
        return VideoListItem(
            video = this,
            positionMs = entry?.lastPositionMs ?: 0L,
            progress = entry?.progress ?: 0f,
            durationLabel = Formatters.duration(durationMs),
            sizeLabel = Formatters.size(sizeBytes),
            resolutionLabel = Formatters.resolutionLabel(width, height),
            codecBadge = codec?.takeIf { it == "HEVC" || it == "AV1" },
        )
    }
}
