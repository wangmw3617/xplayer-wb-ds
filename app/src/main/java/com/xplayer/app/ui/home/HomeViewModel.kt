package com.xplayer.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplayer.app.AppContainer
import com.xplayer.app.data.hongguo.HongguoPreviewMeta
import com.xplayer.app.data.hongguo.HongguoUri
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.StreamUrlEntity
import com.xplayer.app.data.repository.LocalRecommendation
import com.xplayer.app.data.repository.LocalRecommendationEngine
import com.xplayer.app.data.repository.PlaybackRepository
import com.xplayer.app.data.repository.StreamRepository
import com.xplayer.app.data.scanner.ScanState
import com.xplayer.app.util.Formatters
import dev.openhongguo.SeriesSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeRecommendedVideo(
    val recommendation: LocalRecommendation,
    val subtitle: String,
    val durationLabel: String,
    val progress: Float,
    val positionMs: Long,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    val videoCount: StateFlow<Int> = container.videoRepository.count
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val history = container.playbackRepository.history

    val streams: StateFlow<List<StreamUrlEntity>> = container.streamRepository.items
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val scanState: StateFlow<ScanState> = container.mediaScanner.state

    /** 继续观看：最近一条未看完且进度 > 1s 的记录 */
    val continueWatching: StateFlow<PlaybackHistoryEntity?> =
        history.map { list ->
            list.firstOrNull { entry ->
                !entry.completed &&
                    entry.durationMs > 0 &&
                    entry.lastPositionMs > 1_000 &&
                    entry.lastPositionMs < entry.durationMs * PlaybackRepository.COMPLETION_THRESHOLD
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recent: StateFlow<List<PlaybackHistoryEntity>> =
        history.map { it.take(15) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 首页顶部「最近播放」英雄卡：优先未播完记录，否则取最近一次播放 */
    val latestPlayback: StateFlow<PlaybackHistoryEntity?> = combine(
        continueWatching,
        recent,
    ) { cont, recents ->
        cont ?: recents.firstOrNull()
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 首页「本地视频推荐」列表，与媒体库共用 LocalRecommendationEngine */
    val localRecommendations: StateFlow<List<HomeRecommendedVideo>> = combine(
        container.videoRepository.videos,
        history,
    ) { videoList, historyList ->
        LocalRecommendationEngine.recommend(videoList, historyList, limit = 10).map { rec ->
            val res = Formatters.resolutionLabel(rec.video.width, rec.video.height)
            HomeRecommendedVideo(
                recommendation = rec,
                subtitle = listOfNotNull(
                    rec.folderName.takeIf { it.isNotBlank() },
                    res.takeIf { it.isNotEmpty() },
                ).joinToString(" · "),
                durationLabel = Formatters.duration(rec.video.durationMs),
                progress = rec.history?.progress ?: 0f,
                positionMs = rec.history?.lastPositionMs ?: 0L,
            )
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _dramaRecommendations = MutableStateFlow<List<SeriesSummary>>(emptyList())
    val dramaRecommendations: StateFlow<List<SeriesSummary>> = _dramaRecommendations.asStateFlow()

    val dramaPreviewMeta: StateFlow<Map<String, HongguoPreviewMeta>> =
        container.hongguoRepository.previewMeta

    private val _dramaLoading = MutableStateFlow(false)
    val dramaLoading: StateFlow<Boolean> = _dramaLoading.asStateFlow()

    private val _dramaError = MutableStateFlow<String?>(null)
    val dramaError: StateFlow<String?> = _dramaError.asStateFlow()

    val recentThumbnails: StateFlow<Map<String, String?>> = combine(
        recent,
        latestPlayback,
        container.videoRepository.videos,
        _dramaRecommendations,
    ) { recentList, heroItem, videoList, dramas ->
        val dramaCovers = HashMap<String, String>(dramas.size)
        for (d in dramas) {
            if (d.id.isNotBlank() && d.coverUrl.isNotBlank()) {
                dramaCovers[d.id] = d.coverUrl
            }
        }
        val result = HashMap<String, String?>(recentList.size + 1)
        val neededLocal = HashSet<String>(recentList.size + 1)
        fun inspect(entry: PlaybackHistoryEntity?) {
            if (entry == null) return
            val seriesId = HongguoUri.parse(entry.mediaId)?.seriesId
            val freshDramaCover = seriesId?.let { dramaCovers[it] }
            if (freshDramaCover != null) {
                result[entry.mediaId] = freshDramaCover
            } else if (entry.thumbnailPath == null && seriesId == null) {
                neededLocal += entry.mediaId
            }
        }
        inspect(heroItem)
        recentList.forEach { inspect(it) }
        if (neededLocal.isNotEmpty()) {
            for (video in videoList) {
                if (video.path in neededLocal) {
                    result[video.path] = video.thumbnailPath
                    if (result.size >= neededLocal.size) break
                }
            }
        }
        result
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        refreshDramas(forceRefresh = false)
    }

    fun refreshDramas(forceRefresh: Boolean = true) {
        if (_dramaLoading.value) return
        viewModelScope.launch {
            _dramaLoading.value = true
            _dramaError.value = null
            val result = container.hongguoRepository.loadHomeRecommendations(forceRefresh = forceRefresh)
            result.onSuccess { list ->
                _dramaRecommendations.value = list
                if (list.isNotEmpty()) {
                    launch {
                        container.hongguoRepository.prefetchPreviewMeta(list.map { it.id })
                    }
                }
            }.onFailure { err ->
                _dramaError.value = err.message ?: err.javaClass.simpleName
            }
            _dramaLoading.value = false
        }
    }

    fun scan() {
        container.mediaScanner.triggerScan()
    }

    fun removeHistory(entry: PlaybackHistoryEntity) {
        viewModelScope.launch { container.playbackRepository.remove(entry.mediaId, entry.sourceType) }
    }

    fun removeStream(id: Long) {
        viewModelScope.launch { container.streamRepository.delete(id) }
    }

    fun rememberStream(
        url: String,
        title: String?,
        rawHeaders: String? = null,
        overwriteMeta: Boolean = false,
    ) {
        val headersJson = rawHeaders?.let { StreamRepository.encodeHeadersText(it) }
        viewModelScope.launch {
            container.streamRepository.remember(
                url = url,
                title = title,
                headersJson = headersJson,
                overwriteMeta = overwriteMeta,
            )
        }
    }
}
