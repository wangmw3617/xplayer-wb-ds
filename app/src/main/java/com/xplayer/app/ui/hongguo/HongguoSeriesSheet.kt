package com.xplayer.app.ui.hongguo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xplayer.app.R
import com.xplayer.app.XPlayerApp
import com.xplayer.app.data.hongguo.HongguoFormatters
import com.xplayer.app.data.hongguo.HongguoSeriesDetailBundle
import com.xplayer.app.data.hongguo.HongguoUri
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.SourceType
import com.xplayer.app.ui.components.MicroBadge
import com.xplayer.app.ui.components.Thumbnail
import com.xplayer.app.ui.components.frostedSheetContainerColor
import com.xplayer.app.ui.components.frostedSheetScrimColor
import dev.openhongguo.Album
import dev.openhongguo.Episode
import dev.openhongguo.SeriesSummary
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** 首页「短剧推荐」与红果频道共用的 3:4 竖版海报卡片 */
@Composable
fun HongguoPosterCard(
    title: String,
    coverUrl: String,
    badge: String = "",
    subtitle: String = "",
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp? = null,
) {
    val widthMod = if (cardWidth != null) Modifier.width(cardWidth) else Modifier.fillMaxWidth()
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.then(widthMod),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f),
            ) {
                Thumbnail(
                    path = coverUrl.takeIf { it.isNotBlank() },
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                            ),
                        ),
                )
                if (badge.isNotBlank()) {
                    MicroBadge(
                        text = badge,
                        container = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    )
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
    }
}

/** 剧集详情与选集弹窗（供首页与红果页面共同复用） */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HongguoSeriesSheet(
    seriesId: String,
    previewTitle: String = "",
    previewCover: String = "",
    previewMeta: String = "",
    onDismiss: () -> Unit,
    onPlayEpisode: (hongguoKey: String, displayTitle: String) -> Unit,
) {
    val context = LocalContext.current
    val container = remember(context) { (context.applicationContext as XPlayerApp).container }
    val repo = container.hongguoRepository
    val playbackRepo = container.playbackRepository

    var activeSeriesId by remember(seriesId) { mutableStateOf(seriesId) }
    var activeTitleHint by remember(seriesId) { mutableStateOf(previewTitle) }
    var activeCoverHint by remember(seriesId) { mutableStateOf(previewCover) }
    var activeMetaHint by remember(seriesId) { mutableStateOf(previewMeta) }

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var bundle by remember { mutableStateOf<HongguoSeriesDetailBundle?>(null) }
    var album by remember { mutableStateOf<Album?>(null) }
    var related by remember { mutableStateOf<List<SeriesSummary>>(emptyList()) }
    var seriesHistories by remember { mutableStateOf<List<PlaybackHistoryEntity>>(emptyList()) }
    var reverseEpisodes by remember { mutableStateOf(false) }
    var expandDescription by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeSeriesId, reloadTick) {
        loading = true
        error = null
        if (bundle?.series?.id != activeSeriesId) {
            album = null
            related = emptyList()
            seriesHistories = emptyList()
        }
        coroutineScope {
            val detailDeferred = async { repo.loadSeriesDetail(activeSeriesId, forceRefresh = reloadTick > 0) }
            val recDeferred = async { repo.loadRecommendForSeries(activeSeriesId).getOrDefault(emptyList()) }
            val historyDeferred = async {
                runCatching {
                    playbackRepo.findByMediaPrefix("hongguo://$activeSeriesId/", SourceType.NETWORK)
                }.getOrDefault(emptyList())
            }
            val detailResult = detailDeferred.await()
            related = recDeferred.await().filter { it.id.isNotBlank() && it.title.isNotBlank() }.take(12)
            seriesHistories = historyDeferred.await()
            detailResult.onSuccess { b ->
                bundle = b
                activeTitleHint = b.series.title.ifBlank { activeTitleHint }
                activeCoverHint = b.series.coverUrl.ifBlank { activeCoverHint }
                album = if (b.series.isMultiSeason || b.series.relatedAlbumId.isNotBlank()) {
                    repo.loadSeasons(activeSeriesId).getOrNull()
                } else {
                    null
                }
            }.onFailure { err ->
                error = err.message ?: err.javaClass.simpleName
            }
        }
        loading = false
    }

    val isDetailLoading = loading || (bundle != null && bundle?.series?.id != activeSeriesId)
    val activeBundle = bundle?.takeIf { it.series.id == activeSeriesId }
    val series = activeBundle?.series
    val episodes = activeBundle?.episodes.orEmpty()
    val shownTitle = series?.title?.takeIf { it.isNotBlank() } ?: activeTitleHint
    val shownCover = series?.coverUrl?.takeIf { it.isNotBlank() } ?: activeCoverHint
    val shownDesc = series?.description.orEmpty()
    val skeletonColor = rememberHongguoSkeletonColor()

    val watchedEpisodeIds = remember(seriesHistories) {
        seriesHistories.mapNotNull { HongguoUri.parse(it.mediaId)?.episodeId }.toSet()
    }
    val resumeCandidate = remember(episodes, seriesHistories) {
        val latest = seriesHistories.firstOrNull() ?: return@remember null
        val parsed = HongguoUri.parse(latest.mediaId) ?: return@remember null
        val matched = episodes.firstOrNull { it.id == parsed.episodeId }
            ?: episodes.firstOrNull { it.number > 0 && it.number == parsed.episodeNumber }
            ?: return@remember null
        if (latest.completed) {
            episodes.firstOrNull { it.number > matched.number && it.playable }
                ?: matched.takeIf { it.playable }
        } else {
            matched.takeIf { it.playable }
        }
    }

    fun launchEpisode(ep: Episode) {
        if (!ep.playable) return
        val key = HongguoUri.build(
            seriesId = activeSeriesId,
            episodeId = ep.id,
            episodeNumber = ep.number,
            seriesTitle = shownTitle,
            episodeTitle = ep.title,
            coverUrl = ep.coverUrl.ifBlank { shownCover },
        )
        val displayTitle = HongguoFormatters.episodeDisplayTitle(shownTitle, ep)
        onDismiss()
        onPlayEpisode(key, displayTitle)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = frostedSheetContainerColor(),
        scrimColor = frostedSheetScrimColor(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            // 顶部海报与简介
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Thumbnail(
                    path = shownCover.takeIf { it.isNotBlank() },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .width(104.dp)
                        .aspectRatio(3f / 4f),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (shownTitle.isBlank() && isDetailLoading) {
                        HongguoSkeletonBox(
                            color = skeletonColor,
                            modifier = Modifier
                                .fillMaxWidth(0.76f)
                                .height(20.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        HongguoSkeletonBox(
                            color = skeletonColor,
                            modifier = Modifier
                                .fillMaxWidth(0.45f)
                                .height(16.dp),
                        )
                    } else {
                        Text(
                            text = shownTitle.ifBlank { stringResource(R.string.hongguo_title) },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))

                    val metaParts = buildList {
                        series?.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                        series?.rightText?.takeIf { it.isNotBlank() }?.let { add(it) }
                            ?: (series?.episodeCount?.takeIf { it > 0 }
                                ?.let { add(stringResource(R.string.hongguo_episode_total, it)) })
                        series?.heat?.takeIf { it > 0L }?.let {
                            add(stringResource(R.string.hongguo_heat_value, HongguoFormatters.compactCount(it)))
                        }
                        if (isEmpty() && activeMetaHint.isNotBlank()) add(activeMetaHint)
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (isDetailLoading) {
                        HongguoSkeletonBox(
                            color = skeletonColor,
                            modifier = Modifier
                                .width(136.dp)
                                .height(14.dp),
                        )
                    }

                    val subBadges = series?.subtitles.orEmpty().take(3)
                    if (subBadges.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            subBadges.forEach { badge ->
                                MicroBadge(
                                    text = badge,
                                    container = MaterialTheme.colorScheme.secondaryContainer,
                                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    } else if (isDetailLoading) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HongguoSkeletonBox(
                                shape = RoundedCornerShape(6.dp),
                                color = skeletonColor,
                                modifier = Modifier
                                    .width(52.dp)
                                    .height(20.dp),
                            )
                            HongguoSkeletonBox(
                                shape = RoundedCornerShape(6.dp),
                                color = skeletonColor,
                                modifier = Modifier
                                    .width(64.dp)
                                    .height(20.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    val firstPlayable = episodes.firstOrNull { it.playable } ?: episodes.firstOrNull()
                    val ctaEpisode = resumeCandidate ?: firstPlayable
                    val isResumeCta = resumeCandidate != null
                    if (ctaEpisode != null && ctaEpisode.playable) {
                        Button(
                            onClick = { launchEpisode(ctaEpisode) },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                stringResource(
                                    if (isResumeCta) R.string.hongguo_resume_ep else R.string.hongguo_play_ep,
                                    ctaEpisode.number.coerceAtLeast(1),
                                ),
                            )
                        }
                    } else if (isDetailLoading) {
                        HongguoSkeletonBox(
                            shape = RoundedCornerShape(14.dp),
                            color = skeletonColor,
                            modifier = Modifier
                                .width(116.dp)
                                .height(40.dp),
                        )
                    }
                }
            }

            if (shownDesc.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = shownDesc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expandDescription) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandDescription = !expandDescription }
                        .padding(horizontal = 20.dp),
                )
            } else if (isDetailLoading) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HongguoSkeletonBox(
                        color = skeletonColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(12.dp),
                    )
                    HongguoSkeletonBox(
                        color = skeletonColor,
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .height(12.dp),
                    )
                    HongguoSkeletonBox(
                        color = skeletonColor,
                        modifier = Modifier
                            .fillMaxWidth(0.64f)
                            .height(12.dp),
                    )
                }
            }

            // 多季切换
            val seasons = album?.seasons.orEmpty()
            if (seasons.size > 1) {
                Spacer(Modifier.height(14.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(seasons, key = { it.seriesId }) { season ->
                        FilterChip(
                            selected = season.seriesId == activeSeriesId,
                            onClick = {
                                if (season.seriesId != activeSeriesId && season.seriesId.isNotBlank()) {
                                    activeSeriesId = season.seriesId
                                    activeTitleHint = season.title.ifBlank { shownTitle }
                                    activeCoverHint = season.coverUrl.ifBlank { shownCover }
                                    activeMetaHint = ""
                                }
                            },
                            label = {
                                val text = season.title.ifBlank {
                                    stringResource(R.string.hongguo_season_num, season.index.coerceAtLeast(1))
                                }
                                Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            Spacer(Modifier.height(12.dp))

            when {
                isDetailLoading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HongguoSkeletonBox(
                            color = skeletonColor,
                            modifier = Modifier
                                .width(92.dp)
                                .height(18.dp),
                        )
                        Spacer(Modifier.weight(1f))
                        HongguoSkeletonBox(
                            color = skeletonColor,
                            modifier = Modifier
                                .width(44.dp)
                                .height(16.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        repeat(15) {
                            HongguoSkeletonBox(
                                shape = RoundedCornerShape(12.dp),
                                color = skeletonColor,
                                modifier = Modifier
                                    .width(56.dp)
                                    .height(38.dp),
                            )
                        }
                    }
                }

                error != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.hongguo_load_failed, error.orEmpty()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { reloadTick++ }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.common_retry))
                        }
                    }
                }

                episodes.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.hongguo_no_episodes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }

                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.hongguo_episodes_count, episodes.size),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { reverseEpisodes = !reverseEpisodes }) {
                            Text(
                                text = stringResource(
                                    if (reverseEpisodes) R.string.hongguo_sort_desc else R.string.hongguo_sort_asc,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val ordered = remember(episodes, reverseEpisodes) {
                        if (reverseEpisodes) episodes.asReversed() else episodes
                    }
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ordered.forEach { ep ->
                            val isResumeTarget = resumeCandidate?.id == ep.id
                            val isWatched = ep.id in watchedEpisodeIds
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    isResumeTarget -> MaterialTheme.colorScheme.primaryContainer
                                    isWatched -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    ep.playable -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    else -> MaterialTheme.colorScheme.surfaceContainer
                                },
                                modifier = Modifier
                                    .width(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .then(
                                        if (isResumeTarget) {
                                            Modifier.border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = RoundedCornerShape(12.dp),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .alpha(if (ep.playable) 1f else 0.42f)
                                    .clickable(enabled = ep.playable) { launchEpisode(ep) },
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (ep.number > 0) "${ep.number}" else ep.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isResumeTarget) FontWeight.Bold else FontWeight.Medium,
                                        color = when {
                                            isResumeTarget -> MaterialTheme.colorScheme.onPrimaryContainer
                                            isWatched -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (related.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = stringResource(R.string.hongguo_similar_dramas),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(related, key = { it.id }) { item ->
                        HongguoPosterCard(
                            title = item.title,
                            coverUrl = item.coverUrl,
                            badge = item.category,
                            subtitle = if (item.episodeCount > 0) {
                                stringResource(R.string.hongguo_episode_total, item.episodeCount)
                            } else {
                                ""
                            },
                            cardWidth = 112.dp,
                            onClick = {
                                if (item.id != activeSeriesId) {
                                    activeSeriesId = item.id
                                    activeTitleHint = item.title
                                    activeCoverHint = item.coverUrl
                                    activeMetaHint = item.category
                                    expandDescription = false
                                }
                            },
                        )
                    }
                }
            } else if (isDetailLoading) {
                Spacer(Modifier.height(18.dp))
                HongguoSkeletonBox(
                    color = skeletonColor,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .width(88.dp)
                        .height(18.dp),
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    userScrollEnabled = false,
                ) {
                    items(4, key = { "related_sk:$it" }) {
                        HongguoPosterCardSkeleton(
                            cardWidth = 112.dp,
                            skeletonColor = skeletonColor,
                        )
                    }
                }
            }
        }
    }
}
