package com.xplayer.app.data.hongguo

import android.content.Context
import android.util.LruCache
import com.xplayer.app.data.source.NetworkUrlSource
import dev.openhongguo.DiscoverOptions
import dev.openhongguo.Episode
import dev.openhongguo.EpisodeOptions
import dev.openhongguo.ErrorCode
import dev.openhongguo.FilterRow
import dev.openhongguo.HotSearch
import dev.openhongguo.NewReleasePage
import dev.openhongguo.NewReleaseQuery
import dev.openhongguo.OpenhongguoClient
import dev.openhongguo.OpenhongguoException
import dev.openhongguo.PlaybackResult
import dev.openhongguo.Page
import dev.openhongguo.Person
import dev.openhongguo.SearchOptions
import dev.openhongguo.Series
import dev.openhongguo.SeriesSummary
import dev.openhongguo.ShortFilterPage
import dev.openhongguo.ShortFilterQuery
import dev.openhongguo.ShortRankQuery
import dev.openhongguo.ShortRanking
import dev.openhongguo.Stream
import dev.openhongguo.Suggestion
import dev.openhongguo.WorkPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

/**
 * 红果短剧仓库：封装 `openhongguo` Android SDK 的匿名设备管理、首页推荐缓存、
 * 搜索/热榜/筛选/上新日历、剧集详情与懒加载单集播放地址解析。
 */
class HongguoRepository(context: Context) {

    private val appContext = context.applicationContext

    private val client: OpenhongguoClient by lazy {
        OpenhongguoClient.create(appContext)
    }

    private data class TimedCache<T>(val value: T, val cachedAtMs: Long)

    private val homeCacheLock = Any()
    private var cachedHomeList: TimedCache<List<SeriesSummary>>? = null
    private val detailCache = LruCache<String, TimedCache<HongguoSeriesDetailBundle>>(32)

    private val previewMetaLock = Any()
    private val previewMetaStore = object : LinkedHashMap<String, HongguoPreviewMeta>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, HongguoPreviewMeta>): Boolean =
            size > MAX_PREVIEW_META_CACHE
    }
    private val inflightBatchIds = HashSet<String>()
    private val _previewMeta = MutableStateFlow<Map<String, HongguoPreviewMeta>>(emptyMap())
    val previewMeta: StateFlow<Map<String, HongguoPreviewMeta>> = _previewMeta.asStateFlow()

    private fun recordPreviewMeta(entries: Collection<HongguoPreviewMeta>) {
        if (entries.isEmpty()) return
        synchronized(previewMetaLock) {
            var changed = false
            for (entry in entries) {
                if (entry.seriesId.isBlank()) continue
                val existing = previewMetaStore[entry.seriesId]
                val merged = existing?.mergeWith(entry) ?: entry
                if (merged != existing) {
                    previewMetaStore[entry.seriesId] = merged
                    changed = true
                }
            }
            if (changed) {
                _previewMeta.value = HashMap(previewMetaStore)
            }
        }
    }

    /**
     * 后台轻量补充列表卡片的热度、播放量、追剧数与完结状态等详情摘要：
     * 利用 `openhongguo` 原生 `getSeriesBatch`（底层 `multi_video_detail` 批量接口）避免逐项请求触发限流。
     */
    suspend fun prefetchPreviewMeta(seriesIds: Collection<String>) = withContext(Dispatchers.IO) {
        val pending = synchronized(previewMetaLock) {
            seriesIds.asSequence()
                .map { it.trim() }
                .filter { HongguoFormatters.isValidSeriesId(it) }
                .distinct()
                .filter { id ->
                    previewMetaStore[id]?.hasDetailedStats != true && id !in inflightBatchIds
                }
                .take(MAX_PREFETCH_BATCH_COUNT)
                .toList()
                .also { inflightBatchIds.addAll(it) }
        }
        if (pending.isEmpty()) return@withContext
        try {
            val details = runCatching { client.getSeriesBatch(pending) }.getOrNull().orEmpty()
            val mapped = details.mapNotNull { dt ->
                dt.series?.takeIf { it.id.isNotBlank() }?.let { HongguoFormatters.fromSeries(it) }
            }
            recordPreviewMeta(mapped)
        } finally {
            synchronized(previewMetaLock) {
                inflightBatchIds.removeAll(pending.toSet())
            }
        }
    }

    suspend fun loadHomeRecommendations(forceRefresh: Boolean = false): Result<List<SeriesSummary>> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                synchronized(homeCacheLock) {
                    val c = cachedHomeList
                    if (c != null && System.currentTimeMillis() - c.cachedAtMs < HOME_CACHE_TTL_MS) {
                        return@withContext Result.success(c.value)
                    }
                }
            }
            runCatching {
                coroutineScope {
                    val discoverDeferred = async {
                        runCatching { client.discover(DiscoverOptions(channel = "推荐")) }.getOrNull()
                    }
                    val rankDeferred = async {
                        runCatching { client.shortRank(ShortRankQuery()) }.getOrNull()
                    }
                    val primary = discoverDeferred.await()
                        ?.items
                        .orEmpty()
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                    val rankItems = rankDeferred.await()?.items.orEmpty()
                    if (rankItems.isNotEmpty()) {
                        recordPreviewMeta(
                            rankItems.mapNotNull { r ->
                                r.seriesId.takeIf { it.isNotBlank() }?.let { id ->
                                    HongguoPreviewMeta(
                                        seriesId = id,
                                        heatLabel = r.score.trim(),
                                        episodeCount = r.episodeCount,
                                        author = r.actor.trim(),
                                        description = r.intro.trim(),
                                        extraTags = r.details,
                                    )
                                }
                            },
                        )
                    }

                    val items = if (primary.size >= 8) {
                        primary.take(18)
                    } else {
                        val rankFallback = rankItems
                            .filter { it.seriesId.isNotBlank() && it.title.isNotBlank() }
                            .map { rank ->
                                SeriesSummary(
                                    id = rank.seriesId,
                                    title = rank.title,
                                    description = rank.intro,
                                    coverUrl = rank.coverUrl,
                                    episodeCount = rank.episodeCount,
                                    author = rank.actor,
                                    category = rank.score.ifBlank { "热播" },
                                )
                            }
                        (primary + rankFallback).distinctBy { it.id }.take(18)
                    }

                    if (items.isNotEmpty()) {
                        recordPreviewMeta(
                            items.map {
                                HongguoPreviewMeta(
                                    seriesId = it.id,
                                    category = it.category.trim(),
                                    author = it.author.trim(),
                                    episodeCount = it.episodeCount,
                                    description = it.description.trim(),
                                )
                            },
                        )
                        synchronized(homeCacheLock) {
                            cachedHomeList = TimedCache(items, System.currentTimeMillis())
                        }
                    }
                    items
                }
            }
        }

    suspend fun discover(channel: String? = null, cursor: String? = null): Result<Page<SeriesSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                client.discover(DiscoverOptions(cursor = cursor?.takeIf { it.isNotBlank() }, channel = channel)).also { page ->
                    recordPreviewMeta(
                        page.items.map {
                            HongguoPreviewMeta(
                                seriesId = it.id,
                                category = it.category.trim(),
                                author = it.author.trim(),
                                episodeCount = it.episodeCount,
                                description = it.description.trim(),
                            )
                        },
                    )
                }
            }
        }

    suspend fun search(
        query: String,
        tab: String? = null,
        filters: List<String>? = null,
        cursor: String? = null,
    ): Result<Page<SeriesSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            client.search(
                query = query.trim(),
                options = SearchOptions(
                    cursor = cursor?.takeIf { it.isNotBlank() },
                    tab = tab?.takeIf { it.isNotBlank() && it != "综合" },
                    filters = filters?.takeIf { it.isNotEmpty() },
                ),
            ).also { page ->
                recordPreviewMeta(
                    page.items.map {
                        HongguoPreviewMeta(
                            seriesId = it.id,
                            category = it.category.trim(),
                            author = it.author.trim(),
                            episodeCount = it.episodeCount,
                            description = it.description.trim(),
                        )
                    },
                )
            }
        }
    }

    suspend fun suggest(prefix: String): Result<List<Suggestion>> = withContext(Dispatchers.IO) {
        runCatching {
            if (prefix.isBlank()) emptyList() else client.suggest(prefix.trim())
        }
    }

    suspend fun hotSearch(): Result<HotSearch> = withContext(Dispatchers.IO) {
        runCatching {
            client.hotSearch().also { hs ->
                val allHot = hs.guesses + hs.boards.flatMap { it.items }
                recordPreviewMeta(
                    allHot.mapNotNull { item ->
                        item.seriesId.takeIf { it.isNotBlank() }?.let { id ->
                            HongguoPreviewMeta(
                                seriesId = id,
                                heatLabel = item.heat.ifBlank { item.searchScore }.trim(),
                                episodeCount = item.episodeCount,
                                extraTags = listOfNotNull(item.tag.takeIf { it.isNotBlank() }),
                            )
                        }
                    },
                )
            }
        }
    }

    suspend fun searchCues(): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching { client.searchCues() }
    }

    suspend fun shortRank(
        content: String? = null,
        board: String? = null,
        cursor: String? = null,
    ): Result<ShortRanking> = withContext(Dispatchers.IO) {
        runCatching {
            client.shortRank(
                ShortRankQuery(
                    content = content?.takeIf { it.isNotBlank() },
                    board = board?.takeIf { it.isNotBlank() },
                    cursor = cursor?.takeIf { it.isNotBlank() },
                ),
            ).also { ranking ->
                recordPreviewMeta(
                    ranking.items.mapNotNull { r ->
                        r.seriesId.takeIf { it.isNotBlank() }?.let { id ->
                            HongguoPreviewMeta(
                                seriesId = id,
                                heatLabel = r.score.trim(),
                                episodeCount = r.episodeCount,
                                author = r.actor.trim(),
                                description = r.intro.trim(),
                                extraTags = r.details,
                            )
                        }
                    },
                )
            }
        }
    }

    suspend fun filterPanel(genre: String = ""): Result<List<FilterRow>> = withContext(Dispatchers.IO) {
        runCatching { client.shortFilterPanel(genre) }
    }

    suspend fun shortFilter(
        selections: Map<String, List<String>>,
        cursor: String? = null,
    ): Result<ShortFilterPage> = withContext(Dispatchers.IO) {
        runCatching {
            client.shortFilter(
                ShortFilterQuery(
                    selections = selections.takeIf { it.isNotEmpty() },
                    cursor = cursor?.takeIf { it.isNotBlank() },
                ),
            ).also { page ->
                recordPreviewMeta(
                    page.items.map {
                        HongguoPreviewMeta(
                            seriesId = it.id,
                            category = it.category.trim(),
                            author = it.author.trim(),
                            episodeCount = it.episodeCount,
                            description = it.description.trim(),
                        )
                    },
                )
            }
        }
    }

    suspend fun newReleases(date: String? = null, cursor: String? = null): Result<NewReleasePage> =
        withContext(Dispatchers.IO) {
            runCatching {
                client.newReleases(
                    NewReleaseQuery(
                        date = date?.takeIf { it.isNotBlank() },
                        cursor = cursor?.takeIf { it.isNotBlank() },
                    ),
                ).also { page ->
                    recordPreviewMeta(
                        page.items.mapNotNull { r ->
                            r.seriesId.takeIf { it.isNotBlank() }?.let { id ->
                                HongguoPreviewMeta(
                                    seriesId = id,
                                    heatLabel = r.heat.trim(),
                                    category = r.categories.firstOrNull().orEmpty(),
                                    episodeCount = r.episodeCount,
                                    description = r.description.trim(),
                                    extraTags = r.categories + listOfNotNull(r.note.takeIf { it.isNotBlank() }),
                                )
                            }
                        },
                    )
                }
            }
        }

    suspend fun loadRecommendForSeries(seriesId: String): Result<List<SeriesSummary>> =
        withContext(Dispatchers.IO) {
            runCatching {
                client.seriesRecommend(seriesId).items.also { items ->
                    recordPreviewMeta(
                        items.map {
                            HongguoPreviewMeta(
                                seriesId = it.id,
                                category = it.category.trim(),
                                author = it.author.trim(),
                                episodeCount = it.episodeCount,
                                description = it.description.trim(),
                            )
                        },
                    )
                }
            }
        }

    suspend fun loadSeasons(seriesId: String) = withContext(Dispatchers.IO) {
        runCatching { client.seasons(seriesId) }
    }

    suspend fun loadPerson(userId: String, cursor: String = ""): Result<Pair<Person, WorkPage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                coroutineScope {
                    val p = async { client.person(userId) }
                    val w = async { client.personWorks(userId, cursor) }
                    val person = p.await()
                    val works = w.await()
                    recordPreviewMeta(
                        works.items.mapNotNull { wk ->
                            wk.seriesId.takeIf { it.isNotBlank() }?.let { id ->
                                HongguoPreviewMeta(
                                    seriesId = id,
                                    heatScore = wk.heat,
                                    playCount = wk.plays,
                                    episodeCount = wk.episodeCount,
                                    author = person.name.trim(),
                                    description = wk.description.trim(),
                                    extraTags = wk.tags,
                                )
                            }
                        },
                    )
                    person to works
                }
            }
        }

    suspend fun loadSeriesDetail(
        seriesId: String,
        forceRefresh: Boolean = false,
    ): Result<HongguoSeriesDetailBundle> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            detailCache.get(seriesId)?.let { cached ->
                if (System.currentTimeMillis() - cached.cachedAtMs < DETAIL_CACHE_TTL_MS) {
                    recordPreviewMeta(listOf(HongguoFormatters.fromSeries(cached.value.series)))
                    return@withContext Result.success(cached.value)
                }
                detailCache.remove(seriesId)
            }
        }
        runCatching {
            coroutineScope {
                val seriesDeferred = async { client.getSeries(seriesId) }
                val episodesDeferred = async { fetchAllEpisodes(seriesId) }
                val bundle = HongguoSeriesDetailBundle(
                    series = seriesDeferred.await(),
                    episodes = episodesDeferred.await(),
                )
                detailCache.put(seriesId, TimedCache(bundle, System.currentTimeMillis()))
                recordPreviewMeta(listOf(HongguoFormatters.fromSeries(bundle.series)))
                bundle
            }
        }
    }

    private suspend fun fetchAllEpisodes(seriesId: String): List<Episode> {
        val collected = ArrayList<Episode>()
        val seenIds = HashSet<String>()
        var cursor: String? = null
        // 防御性分页上限（最多拉取 12 页，可覆盖 500+ 集超长短剧）
        for (pageIdx in 0 until 12) {
            val page = client.listEpisodes(
                seriesId = seriesId,
                options = EpisodeOptions(cursor = cursor, pageSize = 100),
            )
            page.items.forEach { ep ->
                if (ep.id.isNotBlank() && seenIds.add(ep.id)) {
                    collected += ep
                }
            }
            if (!page.hasMore || page.cursor.isBlank()) break
            cursor = page.cursor
        }
        return collected.sortedBy { it.number }
    }

    /**
     * 准备播放红果剧集：仅即时解析当前选中的那一集（避免批量调用触发匿名设备限额），
     * 其余剧集在播放列表里保存为可按需延迟解析的占位源。
     */
    suspend fun preparePlayback(parsed: HongguoUri.Parsed): Result<PreparedHongguoPlayback> =
        withContext(Dispatchers.IO) {
            runCatching {
                val detail = loadSeriesDetail(parsed.seriesId).getOrNull()
                val seriesTitle = detail?.series?.title?.takeIf { it.isNotBlank() } ?: parsed.seriesTitle
                val seriesCover = detail?.series?.coverUrl?.takeIf { it.isNotBlank() } ?: parsed.coverUrl
                val episodes = detail?.episodes.orEmpty()

                val targetEp = episodes.firstOrNull { it.id == parsed.episodeId }
                    ?: Episode(
                        id = parsed.episodeId,
                        seriesId = parsed.seriesId,
                        number = parsed.episodeNumber,
                        title = parsed.episodeTitle,
                        playable = true,
                        coverUrl = seriesCover,
                    )

                val currentResolved = resolveEpisodeToSource(
                    seriesId = parsed.seriesId,
                    seriesTitle = seriesTitle,
                    seriesCover = seriesCover,
                    episode = targetEp,
                ).getOrThrow()

                val playlist = if (episodes.isEmpty()) {
                    listOf(currentResolved)
                } else {
                    episodes.map { ep ->
                        if (ep.id == parsed.episodeId) {
                            currentResolved
                        } else {
                            // 占位源 url 留空，供 PlayerController.step() 在切换上一集/下一集时再解析真实地址
                            NetworkUrlSource(
                                url = "",
                                displayName = HongguoFormatters.episodeDisplayTitle(seriesTitle, ep),
                                persistentKey = HongguoUri.build(
                                    seriesId = parsed.seriesId,
                                    episodeId = ep.id,
                                    episodeNumber = ep.number,
                                    seriesTitle = seriesTitle,
                                    episodeTitle = ep.title,
                                    coverUrl = ep.coverUrl.ifBlank { seriesCover },
                                ),
                                thumbnailUrl = ep.coverUrl.ifBlank { seriesCover }.takeIf { it.isNotBlank() },
                                folderPath = seriesTitle.ifBlank { "红果短剧" },
                            )
                        }
                    }
                }

                val idx = playlist.indexOfFirst { it.key == currentResolved.key }.coerceAtLeast(0)
                PreparedHongguoPlayback(
                    current = currentResolved,
                    playlist = playlist,
                    playlistIndex = idx,
                )
            }
        }

    suspend fun resolveLazySource(placeholder: NetworkUrlSource): NetworkUrlSource =
        withContext(Dispatchers.IO) {
            val parsed = HongguoUri.parse(placeholder.persistentKey)
                ?: throw IOException("无效的红果剧集标识")
            val ep = Episode(
                id = parsed.episodeId,
                seriesId = parsed.seriesId,
                number = parsed.episodeNumber,
                title = parsed.episodeTitle,
                playable = true,
                coverUrl = parsed.coverUrl,
            )
            resolveEpisodeToSource(
                seriesId = parsed.seriesId,
                seriesTitle = parsed.seriesTitle,
                seriesCover = parsed.coverUrl,
                episode = ep,
            ).getOrThrow()
        }

    private suspend fun resolveEpisodeToSource(
        seriesId: String,
        seriesTitle: String,
        seriesCover: String,
        episode: Episode,
    ): Result<NetworkUrlSource> = runCatching {
        val pbResult = resolvePlaybackWithResetFallback(episode.id)
        val pb = pbResult.playback
        val stream = selectBestStream(pb.streams)
            ?: throw IOException("该分集暂无可用播放流")
        val primaryUrl = stream.url.takeIf { it.isNotBlank() }
        val fallbackUrl = stream.backupUrl.takeIf { it.isNotBlank() }
        val streamUrl = primaryUrl ?: fallbackUrl ?: throw IOException("播放流地址为空")
        val backupUrl = fallbackUrl?.takeIf { it != streamUrl }

        val rawKey = pbResult.contentKey?.key
            ?.trim()
            ?.removePrefix("0x")
            ?.removePrefix("0X")
            .orEmpty()
        val decKey = when {
            rawKey.isNotBlank() && (pb.protected || stream.protected) -> rawKey
            stream.protected -> {
                pbResult.contentKeyError?.message?.let { throw IOException("加密流密钥不可用：$it") }
                    ?: throw IOException("受保护流缺少解密密钥")
            }
            pb.protected && rawKey.isBlank() -> {
                pbResult.contentKeyError?.message?.let { throw IOException("加密流密钥不可用：$it") }
                    ?: throw IOException("受保护流缺少解密密钥")
            }
            else -> null
        }
        val cover = episode.coverUrl.ifBlank { seriesCover }.takeIf { it.isNotBlank() }
        val display = HongguoFormatters.episodeDisplayTitle(seriesTitle, episode)
        NetworkUrlSource(
            url = streamUrl,
            displayName = display,
            persistentKey = HongguoUri.build(
                seriesId = seriesId,
                episodeId = episode.id,
                episodeNumber = episode.number,
                seriesTitle = seriesTitle,
                episodeTitle = episode.title,
                coverUrl = cover.orEmpty(),
            ),
            thumbnailUrl = cover,
            decryptionKey = decKey,
            extraAudioUrl = if (stream.dash) pb.audioUrl.takeIf { it.isNotBlank() } else null,
            backupUrl = backupUrl,
            mimeTypeHint = if (stream.hls) "application/x-mpegURL" else null,
            folderPath = seriesTitle.ifBlank { "红果短剧" },
        )
    }

    private suspend fun resolvePlaybackWithResetFallback(episodeId: String): PlaybackResult {
        val first = runCatching { client.resolvePlayback(episodeId) }
        first.getOrNull()?.let { result ->
            if (result.playback.streams.any { it.url.isNotBlank() || it.backupUrl.isNotBlank() }) {
                return result
            }
        }
        val err = first.exceptionOrNull()
        val recoverable = err == null || (err as? OpenhongguoException)?.code in RECOVERABLE_DEVICE_ERRORS
        if (!recoverable) {
            throw err
        }
        runCatching {
            client.resetDevice()
            synchronized(homeCacheLock) { cachedHomeList = null }
        }
        return client.resolvePlayback(episodeId)
    }

    private fun selectBestStream(streams: List<Stream>): Stream? {
        val candidates = streams.filter { it.url.isNotBlank() || it.backupUrl.isNotBlank() }
        if (candidates.isEmpty()) return null
        // 优先清晰度高、非加密（可直接走 Media3 硬解）或单文件，若全部受保护也保留最高画质走 libmpv 解密
        return candidates.maxWithOrNull(
            compareBy<Stream> { !it.protected }
                .thenBy { !it.dash }
                .thenBy { it.height }
                .thenBy { it.bitrate },
        )
    }

    suspend fun resetAnonymousDevice(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            client.resetDevice()
            synchronized(homeCacheLock) { cachedHomeList = null }
        }
    }

    companion object {
        private const val HOME_CACHE_TTL_MS = 10 * 60 * 1000L
        private const val DETAIL_CACHE_TTL_MS = 20 * 60 * 1000L
        private const val MAX_PREVIEW_META_CACHE = 320
        private const val MAX_PREFETCH_BATCH_COUNT = 20
        private val RECOVERABLE_DEVICE_ERRORS = setOf(
            ErrorCode.ANONYMOUS_LIMITED,
            ErrorCode.DEVICE_REJECTED,
            ErrorCode.SIGNATURE_REJECTED,
            ErrorCode.AUTHENTICATION_REQUIRED,
            ErrorCode.RATE_LIMITED,
        )
    }
}
