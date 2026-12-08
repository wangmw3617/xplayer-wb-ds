package com.xplayer.app.ui.hongguo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xplayer.app.R
import com.xplayer.app.data.hongguo.HongguoFormatters
import com.xplayer.app.data.hongguo.HongguoPreviewMeta
import com.xplayer.app.ui.common.rememberAppVM
import com.xplayer.app.ui.components.EmptyState
import com.xplayer.app.ui.components.MicroBadge
import com.xplayer.app.ui.components.Thumbnail
import com.xplayer.app.ui.components.frostedSheetContainerColor
import com.xplayer.app.ui.components.frostedSheetScrimColor
import com.xplayer.app.ui.icons.XPlayerIcons
import dev.openhongguo.HotItem
import dev.openhongguo.HotSearch
import dev.openhongguo.NewRelease
import dev.openhongguo.RankItem
import dev.openhongguo.SeriesSummary

private data class SelectedSeriesTarget(
    val id: String,
    val title: String,
    val coverUrl: String,
    val meta: String = "",
    val episodeCount: Int = 0,
    val heat: String = "",
    val author: String = "",
    val description: String = "",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HongguoScreen(
    onBack: () -> Unit,
    onPlayEpisode: (hongguoKey: String, displayTitle: String) -> Unit,
) {
    val viewModel = rememberAppVM { HongguoViewModel(it) }
    val activeTab by viewModel.activeTab.collectAsState()
    val searchActive by viewModel.searchActive.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val previewMeta by viewModel.previewMeta.collectAsState()

    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    var moreMenu by remember { mutableStateOf(false) }
    var selectedSeries by remember { mutableStateOf<SelectedSeriesTarget?>(null) }

    val resetOkText = stringResource(R.string.hongguo_reset_device_done)
    val resetFailPrefix = stringResource(R.string.hongguo_reset_device_fail)

    LaunchedEffect(viewModel) {
        viewModel.toastMessage.collect { msg ->
            snackbar.showSnackbar(msg)
        }
    }

    val discoverLoading by viewModel.discoverLoading.collectAsState()
    val rankLoading by viewModel.rankLoading.collectAsState()
    val filterLoading by viewModel.filterLoading.collectAsState()
    val releaseLoading by viewModel.releaseLoading.collectAsState()
    val searchLoading by viewModel.searchLoading.collectAsState()

    val currentRefreshing = if (searchActive) {
        searchLoading
    } else {
        when (activeTab) {
            HongguoTab.DISCOVER -> discoverLoading
            HongguoTab.RANKING -> rankLoading
            HongguoTab.FILTER -> filterLoading
            HongguoTab.NEW_RELEASES -> releaseLoading
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.hongguo_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (searchActive) {
                                viewModel.closeSearch()
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (searchActive) viewModel.closeSearch() else viewModel.openSearch()
                        },
                    ) {
                        Icon(
                            imageVector = if (searchActive) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = stringResource(R.string.common_search),
                        )
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = null)
                        }
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.common_refresh)) },
                                onClick = {
                                    moreMenu = false
                                    viewModel.refreshCurrentTab()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.hongguo_reset_device)) },
                                onClick = {
                                    moreMenu = false
                                    viewModel.resetAnonymousDevice(resetOkText, resetFailPrefix)
                                },
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AnimatedVisibility(visible = searchActive) {
                BackHandler { viewModel.closeSearch() }
                HongguoSearchBar(
                    query = searchQuery,
                    onQueryChange = viewModel::onSearchQueryChange,
                    onSubmit = { viewModel.submitSearch() },
                    onClear = viewModel::clearSearch,
                )
            }

            if (searchActive) {
                HongguoSearchPane(
                    viewModel = viewModel,
                    onOpenSeries = { selectedSeries = it },
                )
            } else {
                ModeChipStrip(
                    activeTab = activeTab,
                    onSelectTab = viewModel::selectTab,
                )

                PullToRefreshBox(
                    isRefreshing = currentRefreshing,
                    onRefresh = viewModel::refreshCurrentTab,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when (activeTab) {
                        HongguoTab.DISCOVER -> DiscoverPane(
                            viewModel = viewModel,
                            onOpenSeries = { selectedSeries = it },
                        )
                        HongguoTab.RANKING -> RankingPane(
                            viewModel = viewModel,
                            onOpenSeries = { selectedSeries = it },
                        )
                        HongguoTab.FILTER -> FilterPane(
                            viewModel = viewModel,
                            onOpenSeries = { selectedSeries = it },
                        )
                        HongguoTab.NEW_RELEASES -> NewReleasesPane(
                            viewModel = viewModel,
                            onOpenSeries = { selectedSeries = it },
                        )
                    }
                }
            }
        }
    }

    selectedSeries?.let { target ->
        val cached = previewMeta[target.id]
        val heatText = target.heat.ifBlank { cached?.displayHeat.orEmpty() }
        HongguoSeriesSheet(
            seriesId = target.id,
            previewTitle = target.title,
            previewCover = target.coverUrl,
            previewMeta = target.meta.ifBlank { cached?.category.orEmpty() },
            previewHeat = heatText,
            previewEpisodeCount = if (target.episodeCount > 0) target.episodeCount else (cached?.episodeCount ?: 0),
            previewAuthor = target.author.ifBlank { cached?.author.orEmpty() },
            previewDescription = target.description.ifBlank { cached?.description.orEmpty() },
            onDismiss = { selectedSeries = null },
            onPlayEpisode = onPlayEpisode,
        )
    }

    val personState by viewModel.personState.collectAsState()
    personState?.let { pState ->
        PersonWorksSheet(
            state = pState,
            onDismiss = viewModel::dismissPerson,
            onLoadMore = viewModel::loadMorePersonWorks,
            onOpenSeries = { target ->
                viewModel.dismissPerson()
                selectedSeries = target
            },
        )
    }
}

@Composable
private fun ModeChipStrip(
    activeTab: HongguoTab,
    onSelectTab: (HongguoTab) -> Unit,
) {
    val entries = listOf(
        HongguoTab.DISCOVER to stringResource(R.string.hongguo_tab_discover),
        HongguoTab.RANKING to stringResource(R.string.hongguo_tab_ranking),
        HongguoTab.FILTER to stringResource(R.string.hongguo_tab_filter),
        HongguoTab.NEW_RELEASES to stringResource(R.string.hongguo_tab_new),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries, key = { it.first.name }) { (tab, label) ->
            FilterChip(
                selected = tab == activeTab,
                onClick = { onSelectTab(tab) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun DiscoverPane(
    viewModel: HongguoViewModel,
    onOpenSeries: (SelectedSeriesTarget) -> Unit,
) {
    val selectedChannel by viewModel.selectedChannel.collectAsState()
    val items by viewModel.discoverItems.collectAsState()
    val previewMeta by viewModel.previewMeta.collectAsState()
    val hasMore by viewModel.discoverHasMore.collectAsState()
    val loading by viewModel.discoverLoading.collectAsState()
    val error by viewModel.discoverError.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(HongguoFormatters.DISCOVER_CHANNELS, key = { it }) { channel ->
                FilterChip(
                    selected = channel == selectedChannel,
                    onClick = { viewModel.selectChannel(channel) },
                    label = { Text(channel) },
                )
            }
        }

        SeriesPosterGrid(
            items = items,
            previewMeta = previewMeta,
            hasMore = hasMore,
            loading = loading,
            error = error,
            onRetry = viewModel::refreshCurrentTab,
            onLoadMore = viewModel::loadMoreDiscover,
            onOpenSeries = onOpenSeries,
        )
    }
}

@Composable
private fun RankingPane(
    viewModel: HongguoViewModel,
    onOpenSeries: (SelectedSeriesTarget) -> Unit,
) {
    val contents by viewModel.rankContents.collectAsState()
    val selectedContentId by viewModel.selectedRankContentId.collectAsState()
    val boards by viewModel.rankBoards.collectAsState()
    val selectedBoardId by viewModel.selectedRankBoardId.collectAsState()
    val items by viewModel.rankItems.collectAsState()
    val hasMore by viewModel.rankHasMore.collectAsState()
    val loading by viewModel.rankLoading.collectAsState()
    val error by viewModel.rankError.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        when {
            contents.isEmpty() && boards.isEmpty() && loading -> {
                FilterChipRowSkeleton(count = 4, verticalPadding = 4.dp)
                FilterChipRowSkeleton(count = 5, verticalPadding = 4.dp)
            }
            else -> {
                if (contents.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(contents, key = { it.id }) { item ->
                            FilterChip(
                                selected = item.id == selectedContentId,
                                onClick = { viewModel.selectRankContent(item.id) },
                                label = { Text(item.name) },
                            )
                        }
                    }
                }

                if (boards.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(boards, key = { it.id }) { board ->
                            FilterChip(
                                selected = board.id == selectedBoardId,
                                onClick = { viewModel.selectRankBoard(board.id) },
                                label = { Text(board.name) },
                            )
                        }
                    }
                } else if (loading) {
                    FilterChipRowSkeleton(count = 5, verticalPadding = 4.dp)
                }
            }
        }

        when {
            loading && items.isEmpty() -> RankListSkeleton()
            error != null && items.isEmpty() -> ErrorStateBox(
                error = error.orEmpty(),
                onRetry = viewModel::refreshCurrentTab,
            )
            items.isEmpty() -> EmptyState(
                title = stringResource(R.string.hongguo_empty),
                icon = XPlayerIcons.Video,
            )
            else -> {
                val listState = rememberLazyListState()
                LazyListAutoLoadEffect(
                    listState = listState,
                    hasMore = hasMore,
                    loading = loading,
                    error = error,
                    onLoadMore = viewModel::loadMoreRank,
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(
                        items = items,
                        key = { index, r ->
                            "rank:$index:${r.seriesId}:${r.userId}:${r.title}"
                        },
                    ) { _, row ->
                        RankRowCard(
                            item = row,
                            onClick = {
                                if (row.seriesId.isNotBlank()) {
                                    onOpenSeries(
                                        SelectedSeriesTarget(
                                            id = row.seriesId,
                                            title = row.title,
                                            coverUrl = row.coverUrl,
                                            episodeCount = row.episodeCount,
                                            heat = row.score,
                                            author = row.actor,
                                            description = row.intro,
                                        ),
                                    )
                                } else if (row.userId.isNotBlank()) {
                                    viewModel.openPerson(row.userId)
                                }
                            },
                        )
                    }
                    if (hasMore || loading) {
                        item(key = "rank_more") {
                            LoadMoreFooter(
                                loading = loading,
                                onLoadMore = viewModel::loadMoreRank,
                            )
                        }
                    }
                    item { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }
}

@Composable
private fun RankRowCard(
    item: RankItem,
    onClick: () -> Unit,
) {
    val rankNum = if (item.position > 0) item.position else item.rank
    val rankColor = when (rankNum) {
        1 -> MaterialTheme.colorScheme.primary
        2 -> MaterialTheme.colorScheme.tertiary
        3 -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val isPersonRow = item.seriesId.isBlank() && item.userId.isNotBlank()
    val displayTitle = item.title.ifBlank { item.actor }
    val thumb = item.coverUrl.ifBlank { item.avatarUrl }.takeIf { it.isNotBlank() }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(34.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (rankNum > 0) "$rankNum" else "-",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = rankColor,
                )
            }
            Spacer(Modifier.width(8.dp))
            Thumbnail(
                path = thumb,
                shape = if (isPersonRow) CircleShape else RoundedCornerShape(14.dp),
                modifier = if (isPersonRow) {
                    Modifier.size(58.dp)
                } else {
                    Modifier
                        .width(62.dp)
                        .aspectRatio(3f / 4f)
                },
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.promoted) {
                        Spacer(Modifier.width(6.dp))
                        MicroBadge(
                            text = stringResource(R.string.hongguo_promoted_tag),
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            content = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                val metaParts = buildList {
                    item.episodeCount.takeIf { it > 0 }?.let { add(stringResource(R.string.hongguo_episode_total, it)) }
                    if (item.actor.isNotBlank() && item.title.isNotBlank()) add(item.actor)
                }
                if (item.score.isNotBlank() || metaParts.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.score.isNotBlank()) {
                            Icon(
                                imageVector = XPlayerIcons.Flame,
                                contentDescription = null,
                                tint = Color(0xFFFF6D3F),
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                        }
                        val combined = buildList {
                            item.score.takeIf { it.isNotBlank() }?.let { add(it) }
                            addAll(metaParts)
                        }
                        Text(
                            text = combined.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val sub = item.details.joinToString(" · ").ifBlank { item.intro }
                if (sub.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPane(
    viewModel: HongguoViewModel,
    onOpenSeries: (SelectedSeriesTarget) -> Unit,
) {
    val rows by viewModel.filterRows.collectAsState()
    val selections by viewModel.filterSelections.collectAsState()
    val items by viewModel.filterItems.collectAsState()
    val previewMeta by viewModel.previewMeta.collectAsState()
    val hasMore by viewModel.filterHasMore.collectAsState()
    val loading by viewModel.filterLoading.collectAsState()
    val error by viewModel.filterError.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        if (rows.isEmpty() && loading) {
            FilterPanelSkeleton(rowCount = 3)
        } else if (rows.isNotEmpty()) {
            Column(modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)) {
                rows.forEach { row ->
                    val chosen = selections[row.key].orEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = row.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 6.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(end = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(row.options, key = { "${row.key}:${it.value}" }) { opt ->
                                FilterChip(
                                    selected = opt.value in chosen,
                                    onClick = { viewModel.toggleFilterOption(row.key, opt.value) },
                                    label = { Text(opt.name) },
                                )
                            }
                        }
                    }
                }
                if (selections.isNotEmpty()) {
                    TextButton(
                        onClick = viewModel::clearFilters,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Text(stringResource(R.string.hongguo_clear_filters))
                    }
                }
            }
        }

        SeriesPosterGrid(
            items = items,
            previewMeta = previewMeta,
            hasMore = hasMore,
            loading = loading,
            error = error,
            onRetry = viewModel::refreshCurrentTab,
            onLoadMore = viewModel::loadMoreFilter,
            onOpenSeries = onOpenSeries,
        )
    }
}

@Composable
private fun NewReleasesPane(
    viewModel: HongguoViewModel,
    onOpenSeries: (SelectedSeriesTarget) -> Unit,
) {
    val dates by viewModel.releaseDates.collectAsState()
    val selectedDate by viewModel.selectedReleaseDate.collectAsState()
    val items by viewModel.releaseItems.collectAsState()
    val hasMore by viewModel.releaseHasMore.collectAsState()
    val loading by viewModel.releaseLoading.collectAsState()
    val error by viewModel.releaseError.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        if (dates.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(dates, key = { it }) { rawDate ->
                    FilterChip(
                        selected = rawDate == selectedDate,
                        onClick = { viewModel.selectReleaseDate(rawDate) },
                        label = { Text(formatReleaseDate(rawDate)) },
                    )
                }
            }
        } else if (loading) {
            FilterChipRowSkeleton(count = 5, verticalPadding = 6.dp)
        }

        when {
            loading && items.isEmpty() -> NewReleaseListSkeleton()
            error != null && items.isEmpty() -> ErrorStateBox(
                error = error.orEmpty(),
                onRetry = viewModel::refreshCurrentTab,
            )
            items.isEmpty() -> EmptyState(
                title = stringResource(R.string.hongguo_empty),
                icon = XPlayerIcons.Video,
            )
            else -> {
                val listState = rememberLazyListState()
                LazyListAutoLoadEffect(
                    listState = listState,
                    hasMore = hasMore,
                    loading = loading,
                    error = error,
                    onLoadMore = viewModel::loadMoreReleases,
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.seriesId }) { release ->
                        NewReleaseCard(
                            release = release,
                            onClick = {
                                onOpenSeries(
                                    SelectedSeriesTarget(
                                        id = release.seriesId,
                                        title = release.title,
                                        coverUrl = release.coverUrl,
                                        meta = release.categories.firstOrNull().orEmpty(),
                                        episodeCount = release.episodeCount,
                                        heat = release.heat,
                                        description = release.description,
                                    ),
                                )
                            },
                        )
                    }
                    if (hasMore || loading) {
                        item(key = "rel_more") {
                            LoadMoreFooter(
                                loading = loading,
                                onLoadMore = viewModel::loadMoreReleases,
                            )
                        }
                    }
                    item { Spacer(Modifier.navigationBarsPadding()) }
                }
            }
        }
    }
}

@Composable
private fun NewReleaseCard(
    release: NewRelease,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Thumbnail(
                path = release.coverUrl.takeIf { it.isNotBlank() },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .width(74.dp)
                    .aspectRatio(3f / 4f),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = release.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    MicroBadge(
                        text = stringResource(
                            if (release.online) R.string.hongguo_status_online else R.string.hongguo_status_upcoming,
                        ),
                        container = if (release.online) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        content = if (release.online) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        },
                    )
                }
                Spacer(Modifier.height(4.dp))
                val metaParts = buildList {
                    release.heat.takeIf { it.isNotBlank() }?.let { add(it) }
                    addAll(release.categories.take(2))
                    if (release.episodeCount > 0) add(stringResource(R.string.hongguo_episode_total, release.episodeCount))
                }
                if (metaParts.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (release.heat.isNotBlank()) {
                            Icon(
                                imageVector = XPlayerIcons.Flame,
                                contentDescription = null,
                                tint = Color(0xFFFF6D3F),
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                        }
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val noteText = release.note.ifBlank { release.publishAt }
                if (noteText.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = noteText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (release.description.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = release.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesPosterGrid(
    items: List<SeriesSummary>,
    previewMeta: Map<String, HongguoPreviewMeta>,
    hasMore: Boolean,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenSeries: (SelectedSeriesTarget) -> Unit,
) {
    when {
        loading && items.isEmpty() -> SeriesPosterGridSkeleton()
        error != null && items.isEmpty() -> ErrorStateBox(error = error, onRetry = onRetry)
        items.isEmpty() -> EmptyState(
            title = stringResource(R.string.hongguo_empty),
            icon = XPlayerIcons.Video,
        )
        else -> {
            val gridState = rememberLazyGridState()
            LazyGridAutoLoadEffect(
                gridState = gridState,
                hasMore = hasMore,
                loading = loading,
                error = error,
                onLoadMore = onLoadMore,
            )
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 108.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    val meta = previewMeta[item.id]
                    val heatText = meta?.displayHeat.orEmpty()
                    val epCount = meta?.episodeCount?.takeIf { it > 0 } ?: item.episodeCount
                    val categoryText = meta?.category?.takeIf { it.isNotBlank() } ?: item.category
                    val subtitle = meta?.rightText?.takeIf { it.isNotBlank() }
                        ?: if (epCount > 0) {
                            stringResource(R.string.hongguo_episode_total, epCount)
                        } else {
                            item.author
                        }
                    val metaLine = meta?.playCount?.takeIf { it > 0L }?.let {
                        stringResource(R.string.hongguo_plays_value, HongguoFormatters.compactCount(it))
                    } ?: meta?.author?.takeIf { it.isNotBlank() }
                        ?: item.author.takeIf { it.isNotBlank() }
                        ?: meta?.description?.takeIf { it.isNotBlank() }
                        ?: item.description
                    HongguoPosterCard(
                        title = item.title,
                        coverUrl = item.coverUrl,
                        badge = categoryText,
                        subtitle = subtitle,
                        heatText = heatText,
                        metaLine = metaLine,
                        onClick = {
                            onOpenSeries(
                                SelectedSeriesTarget(
                                    id = item.id,
                                    title = item.title,
                                    coverUrl = item.coverUrl,
                                    meta = categoryText,
                                    episodeCount = epCount,
                                    heat = heatText,
                                    author = meta?.author?.ifBlank { item.author } ?: item.author,
                                    description = meta?.description?.ifBlank { item.description } ?: item.description,
                                ),
                            )
                        },
                    )
                }
                if (hasMore || loading) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "grid_more") {
                        LoadMoreFooter(loading = loading, onLoadMore = onLoadMore)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }
    }
}

@Composable
private fun HongguoSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.hongguo_search_hint)) },
        singleLine = true,
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Default.Close, contentDescription = null)
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                focusManager.clearFocus()
                onSubmit()
            },
        ),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

@Composable
private fun HongguoSearchPane(
    viewModel: HongguoViewModel,
    onOpenSeries: (SelectedSeriesTarget) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val query by viewModel.searchQuery.collectAsState()
    val searchTab by viewModel.searchTab.collectAsState()
    val searchFilters by viewModel.searchFilters.collectAsState()
    val hotSearch by viewModel.hotSearch.collectAsState()
    val searchCues by viewModel.searchCues.collectAsState()
    val hotLoading by viewModel.hotSearchLoading.collectAsState()
    val suggestions by viewModel.suggestions.collectAsState()
    val results by viewModel.searchResults.collectAsState()
    val previewMeta by viewModel.previewMeta.collectAsState()
    val hasMore by viewModel.searchHasMore.collectAsState()
    val loading by viewModel.searchLoading.collectAsState()
    val submitted by viewModel.searchSubmitted.collectAsState()
    val error by viewModel.searchError.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        if (submitted) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(HongguoFormatters.SEARCH_TABS, key = { it }) { tab ->
                    FilterChip(
                        selected = tab == searchTab,
                        onClick = { viewModel.selectSearchTab(tab) },
                        label = { Text(tab) },
                    )
                }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(HongguoFormatters.SEARCH_FILTER_OPTIONS, key = { it.second }) { (label, code) ->
                    FilterChip(
                        selected = code in searchFilters,
                        onClick = { viewModel.toggleSearchFilter(code) },
                        label = { Text(label) },
                    )
                }
            }
            SeriesPosterGrid(
                items = results,
                previewMeta = previewMeta,
                hasMore = hasMore,
                loading = loading,
                error = error,
                onRetry = { viewModel.submitSearch() },
                onLoadMore = viewModel::loadMoreSearch,
                onOpenSeries = onOpenSeries,
            )
        } else if (query.isNotBlank() && suggestions.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp),
            ) {
                items(suggestions, key = { "${it.kind}:${it.text}" }) { sug ->
                    val targetQuery = sug.keyword.ifBlank { sug.text }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                focusManager.clearFocus()
                                viewModel.submitSearch(targetQuery)
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = sug.text,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    )
                }
            }
        } else if (hotLoading && hotSearch == null && searchCues.isEmpty()) {
            HotSearchDashboardSkeleton()
        } else {
            HotSearchDashboard(
                cues = searchCues,
                hotSearch = hotSearch,
                onPickQuery = { q ->
                    focusManager.clearFocus()
                    viewModel.submitSearch(q)
                },
                onOpenHotItem = { item ->
                    if (item.seriesId.isNotBlank()) {
                        onOpenSeries(
                            SelectedSeriesTarget(
                                id = item.seriesId,
                                title = item.title,
                                coverUrl = item.coverUrl,
                                meta = item.tag,
                                episodeCount = item.episodeCount,
                                heat = item.heat.ifBlank { item.searchScore },
                            ),
                        )
                    } else {
                        focusManager.clearFocus()
                        viewModel.submitSearch(item.title)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HotSearchDashboard(
    cues: List<String>,
    hotSearch: HotSearch?,
    onPickQuery: (String) -> Unit,
    onOpenHotItem: (HotItem) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val guesses = hotSearch?.guesses.orEmpty()
        if (guesses.isNotEmpty() || cues.isNotEmpty()) {
            item(key = "guesses") {
                Text(
                    text = stringResource(R.string.hongguo_guess_watch),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    guesses.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onOpenHotItem(item) },
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                maxLines = 1,
                            )
                        }
                    }
                    cues.forEach { cue ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPickQuery(cue) },
                        ) {
                            Text(
                                text = cue,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        hotSearch?.boards.orEmpty().forEach { board ->
            item(key = "board:${board.name}") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = board.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                        board.items.take(10).forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenHotItem(item) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${item.position}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.position <= 3) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.width(24.dp),
                                )
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (item.tag.isNotBlank()) {
                                    Spacer(Modifier.width(6.dp))
                                    MicroBadge(
                                        text = item.tag,
                                        container = MaterialTheme.colorScheme.secondaryContainer,
                                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                                val metric = item.searchScore.ifBlank { item.heat }
                                if (metric.isNotBlank()) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = metric,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        board.topics.take(6).forEach { topic ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPickQuery(topic.query.ifBlank { topic.title }) }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "# ${topic.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (topic.heat.isNotBlank()) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = topic.heat,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PersonWorksSheet(
    state: PersonWorksState,
    onDismiss: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenSeries: (SelectedSeriesTarget) -> Unit,
) {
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
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            val person = state.person
            if (person != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumbnail(
                        path = person.avatarUrl.takeIf { it.isNotBlank() },
                        shape = CircleShape,
                        modifier = Modifier.size(60.dp),
                        contentScale = ContentScale.Crop,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = person.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        val counts = buildList {
                            if (person.followers > 0L) add(stringResource(R.string.hongguo_followers, HongguoFormatters.compactCount(person.followers)))
                            if (person.likes > 0L) add(stringResource(R.string.hongguo_likes, HongguoFormatters.compactCount(person.likes)))
                        }
                        if (counts.isNotEmpty()) {
                            Text(
                                text = counts.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        val badges = (person.tags + person.labels).take(4)
                        if (badges.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                badges.forEach { badge ->
                                    MicroBadge(
                                        text = badge,
                                        container = MaterialTheme.colorScheme.secondaryContainer,
                                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
                if (person.description.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = person.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(Modifier.height(10.dp))
            } else if (state.loading) {
                PersonHeaderSkeleton()
            }

            when {
                state.loading && state.works.isEmpty() -> {
                    SeriesPosterGridSkeleton(
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        count = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        contentPadding = PaddingValues(0.dp),
                        verticalSpacing = 10.dp,
                        includeNavSpacer = false,
                    )
                }

                state.error != null && state.works.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.hongguo_load_failed, state.error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }

                else -> {
                    val gridState = rememberLazyGridState()
                    LazyGridAutoLoadEffect(
                        gridState = gridState,
                        hasMore = state.hasMore,
                        loading = state.loading,
                        error = state.error,
                        onLoadMore = onLoadMore,
                    )
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 104.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(state.works, key = { it.seriesId }) { work ->
                            val workHeat = if (work.heat > 0L) {
                                "${HongguoFormatters.compactCount(work.heat)}热度"
                            } else {
                                ""
                            }
                            val workMetaLine = if (work.plays > 0L) {
                                stringResource(R.string.hongguo_plays_value, HongguoFormatters.compactCount(work.plays))
                            } else {
                                work.tags.drop(1).joinToString(" · ").ifBlank { work.description }
                            }
                            HongguoPosterCard(
                                title = work.title,
                                coverUrl = work.coverUrl,
                                badge = work.tags.firstOrNull().orEmpty(),
                                subtitle = if (work.episodeCount > 0) {
                                    stringResource(R.string.hongguo_episode_total, work.episodeCount)
                                } else {
                                    ""
                                },
                                heatText = workHeat,
                                metaLine = workMetaLine,
                                onClick = {
                                    onOpenSeries(
                                        SelectedSeriesTarget(
                                            id = work.seriesId,
                                            title = work.title,
                                            coverUrl = work.coverUrl,
                                            meta = work.tags.joinToString(" · "),
                                            episodeCount = work.episodeCount,
                                            heat = workHeat,
                                            author = state.person?.name.orEmpty(),
                                            description = work.description,
                                        ),
                                    )
                                },
                            )
                        }
                        if (state.hasMore || state.loading) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                LoadMoreFooter(loading = state.loading, onLoadMore = onLoadMore)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun LazyListAutoLoadEffect(
    listState: LazyListState,
    hasMore: Boolean,
    loading: Boolean,
    error: String?,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(listState, hasMore, loading, error) {
        if (!hasMore || loading || error != null) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }
}

@Composable
private fun LazyGridAutoLoadEffect(
    gridState: LazyGridState,
    hasMore: Boolean,
    loading: Boolean,
    error: String?,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(gridState, hasMore, loading, error) {
        if (!hasMore || loading || error != null) return@LaunchedEffect
        snapshotFlow {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 6
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }
}

@Composable
private fun ErrorStateBox(
    error: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.hongguo_load_failed, error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.common_retry))
        }
    }
}

@Composable
private fun LoadMoreFooter(
    loading: Boolean,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
        } else {
            OutlinedButton(onClick = onLoadMore, shape = RoundedCornerShape(14.dp)) {
                Text(stringResource(R.string.hongguo_load_more))
            }
        }
    }
}

private fun formatReleaseDate(raw: String): String {
    if (raw.length == 8 && raw.all { it.isDigit() }) {
        return "${raw.substring(4, 6)}-${raw.substring(6, 8)}"
    }
    return raw
}
