package com.xplayer.app.ui.videos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplayer.app.AppContainer
import com.xplayer.app.R
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.VideoEntity
import com.xplayer.app.data.repository.LocalRecommendationEngine
import com.xplayer.app.data.repository.RecommendReason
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

    val recommendations: StateFlow<List<RecommendedVideoItem>> = combine(
        videos,
        history,
        selectedFolderPath,
    ) { videoList, historyList, folderPath ->
        LocalRecommendationEngine.recommend(videoList, historyList, folderPathFilter = folderPath)
            .map { rec ->
                RecommendedVideoItem(
                    item = rec.video.toListItem(rec.history),
                    reason = rec.reason,
                    folderName = rec.folderName,
                )
            }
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
