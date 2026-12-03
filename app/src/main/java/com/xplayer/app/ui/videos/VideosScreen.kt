package com.xplayer.app.ui.videos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xplayer.app.R
import com.xplayer.app.data.local.VideoEntity
import com.xplayer.app.data.repository.PlaybackRepository
import com.xplayer.app.data.scanner.MediaScanner
import com.xplayer.app.ui.common.rememberAppVM
import com.xplayer.app.ui.components.ChevronTrailing
import com.xplayer.app.ui.components.EmptyState
import com.xplayer.app.ui.components.MicroBadge
import com.xplayer.app.ui.components.Thumbnail
import com.xplayer.app.ui.components.VideoBadgeRow
import com.xplayer.app.ui.icons.XPlayerIcons
import com.xplayer.app.ui.navigation.aboveBottomBar
import com.xplayer.app.ui.navigation.bottomBarListPadding
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(
    onPlay: (VideoEntity, Long) -> Unit,
    onOpenInfo: (VideoEntity) -> Unit = {},
    onOpenHiddenFolders: () -> Unit = {},
) {
    val viewModel = rememberAppVM { VideosViewModel(it) }
    val folders by viewModel.folders.collectAsState()
    val selectedFolder by viewModel.selectedFolder.collectAsState()
    val items by viewModel.items.collectAsState()
    val recommendations by viewModel.recommendations.collectAsState()
    val hiddenFolders by viewModel.hiddenFolders.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val query by viewModel.query.collectAsState()
    val sort by viewModel.sort.collectAsState()
    val grid by viewModel.grid.collectAsState()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var searchActive by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var selectedPath by remember { mutableStateOf<String?>(null) }
    var pendingHideFolder by remember { mutableStateOf<FolderItem?>(null) }
    var userTriggeredScan by remember { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    BackHandler(enabled = selectedFolder != null) {
        viewModel.closeFolder()
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { resId ->
            snackbar.showSnackbar(context.getString(resId))
        }
    }

    LaunchedEffect(scanState.scanning, scanState.error) {
        if (!scanState.scanning && userTriggeredScan) {
            userTriggeredScan = false
            if (scanState.error == MediaScanner.ERROR_NO_PERMISSION) {
                snackbar.showSnackbar(context.getString(R.string.settings_storage_required))
            }
        }
    }

    val selectedItem = remember(selectedPath, items, recommendations) {
        selectedPath?.let { path ->
            items.firstOrNull { it.video.path == path }
                ?: recommendations.firstOrNull { it.item.video.path == path }?.item
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.aboveBottomBar()) },
        topBar = {
            LargeTopAppBar(
                navigationIcon = {
                    if (selectedFolder != null) {
                        IconButton(onClick = viewModel::closeFolder) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                            )
                        }
                    }
                },
                title = {
                    val activeFolder = selectedFolder
                    Column {
                        Text(
                            text = activeFolder?.name ?: stringResource(R.string.videos_library_title),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (activeFolder != null) {
                                "${stringResource(R.string.folders_videos, activeFolder.videoCount)} · ${activeFolder.formattedSize}"
                            } else {
                                stringResource(R.string.videos_folders_summary, folders.size, items.size)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (searchActive) {
                            searchActive = false
                            viewModel.setQuery("")
                            focusManager.clearFocus()
                        } else {
                            searchActive = true
                        }
                    }) {
                        Icon(
                            imageVector = if (searchActive) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = stringResource(R.string.videos_search),
                        )
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.videos_sort))
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            listOf(
                                VideoSort.DATE to R.string.videos_sort_date,
                                VideoSort.NAME to R.string.videos_sort_name,
                                VideoSort.SIZE to R.string.videos_sort_size,
                                VideoSort.DURATION to R.string.videos_sort_duration,
                            ).forEach { (mode, label) ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(label)) },
                                    onClick = {
                                        viewModel.setSort(mode)
                                        sortMenu = false
                                    },
                                    trailingIcon = if (sort == mode) {
                                        { Text("•", color = MaterialTheme.colorScheme.primary) }
                                    } else {
                                        null
                                    },
                                )
                            }
                            if (selectedFolder != null) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.folders_hide)) },
                                    onClick = {
                                        pendingHideFolder = selectedFolder
                                        sortMenu = false
                                    },
                                )
                            } else if (hiddenFolders.isNotEmpty()) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text("${stringResource(R.string.folders_hidden)} (${hiddenFolders.size})")
                                    },
                                    onClick = {
                                        sortMenu = false
                                        onOpenHiddenFolders()
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = viewModel::toggleView) {
                        Icon(
                            imageVector = if (grid) Icons.AutoMirrored.Filled.List else XPlayerIcons.Grid,
                            contentDescription = if (grid) {
                                stringResource(R.string.videos_view_list)
                            } else {
                                stringResource(R.string.videos_view_grid)
                            },
                        )
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            if (scanState.scanning) {
                if (scanState.total > 0) {
                    LinearProgressIndicator(
                        progress = { (scanState.scanned.toFloat() / scanState.total).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                    )
                }
            }

            AnimatedVisibility(visible = searchActive) {
                TextField(
                    value = query,
                    onValueChange = viewModel::setQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    placeholder = { Text(stringResource(R.string.videos_search)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.common_close),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    shape = RoundedCornerShape(18.dp),
                )
            }

            PullToRefreshBox(
                isRefreshing = scanState.scanning,
                onRefresh = {
                    userTriggeredScan = true
                    viewModel.scan()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                val showEmpty = items.isEmpty() && (selectedFolder != null || folders.isEmpty())
                if (showEmpty) {
                    EmptyState(
                        title = if (query.isBlank()) {
                            stringResource(R.string.videos_empty)
                        } else {
                            stringResource(R.string.videos_no_match, query)
                        },
                        description = if (query.isBlank()) stringResource(R.string.videos_empty_desc) else null,
                        icon = XPlayerIcons.Video,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(160.dp),
                        contentPadding = bottomBarListPadding(horizontal = 16.dp, top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (selectedFolder == null && hiddenFolders.isNotEmpty() && query.isBlank()) {
                            item(
                                key = "hidden_entry",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = "hiddenCard",
                            ) {
                                HiddenFoldersBanner(
                                    count = hiddenFolders.size,
                                    onClick = onOpenHiddenFolders,
                                )
                            }
                        }

                        if (recommendations.isNotEmpty() && query.isBlank()) {
                            item(
                                key = "rec_header",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = "sectionHeader",
                            ) {
                                LibrarySectionHeader(
                                    title = if (selectedFolder != null) {
                                        stringResource(R.string.videos_folder_recommended)
                                    } else {
                                        stringResource(R.string.videos_recommended)
                                    },
                                )
                            }
                            item(
                                key = "rec_row",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = "recommendedRow",
                            ) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp),
                                ) {
                                    items(
                                        items = recommendations,
                                        key = { "rec:${it.item.video.id}" },
                                        contentType = { "recommendedCard" },
                                    ) { rec ->
                                        RecommendedVideoCard(
                                            rec = rec,
                                            onClick = { onPlay(rec.item.video, rec.item.positionMs) },
                                            onLongClick = { selectedPath = rec.item.video.path },
                                        )
                                    }
                                }
                            }
                        }

                        if (selectedFolder == null && folders.isNotEmpty()) {
                            item(
                                key = "folders_header",
                                span = { GridItemSpan(maxLineSpan) },
                                contentType = "sectionHeader",
                            ) {
                                LibrarySectionHeader(
                                    title = stringResource(R.string.videos_folders_section, folders.size),
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            items(
                                items = folders,
                                key = { "folder:${it.path}" },
                                contentType = { "folderCard" },
                            ) { folder ->
                                FolderGridCard(
                                    folder = folder,
                                    onClick = { viewModel.openFolder(folder.path) },
                                    onLongClick = { pendingHideFolder = folder },
                                )
                            }
                        }

                        if (items.isNotEmpty()) {
                            if (selectedFolder == null) {
                                item(
                                    key = "videos_header",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "sectionHeader",
                                ) {
                                    LibrarySectionHeader(
                                        title = stringResource(R.string.videos_all_section, items.size),
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                            if (grid) {
                                items(
                                    items = items,
                                    key = { "video:${it.video.id}" },
                                    contentType = { "videoGrid" },
                                ) { item ->
                                    GridVideoCard(
                                        item = item,
                                        onClick = { onPlay(item.video, item.positionMs) },
                                        onLongClick = { selectedPath = item.video.path },
                                    )
                                }
                            } else {
                                items(
                                    items = items,
                                    key = { "video:${it.video.id}" },
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = { "videoList" },
                                ) { item ->
                                    ListVideoRow(
                                        item = item,
                                        onClick = { onPlay(item.video, item.positionMs) },
                                        onLongClick = { selectedPath = item.video.path },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedItem?.let { item ->
        val video = item.video
        val hasProgress = item.positionMs > 1_000L && item.progress < PlaybackRepository.COMPLETION_THRESHOLD
        VideoDetailSheet(
            video = video,
            hasProgress = hasProgress,
            onDismiss = { selectedPath = null },
            onPlay = {
                selectedPath = null
                onPlay(video, item.positionMs)
            },
            onRename = { name ->
                viewModel.rename(video, name)
                selectedPath = null
            },
            onOpenInfo = {
                selectedPath = null
                onOpenInfo(video)
            },
            onDelete = {
                viewModel.delete(video)
                selectedPath = null
            },
        )
    }

    pendingHideFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { pendingHideFolder = null },
            title = { Text(stringResource(R.string.folders_hide)) },
            text = { Text(stringResource(R.string.folders_hide_confirm, folder.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingHideFolder = null
                        viewModel.hideFolder(folder.path)
                        scope.launch {
                            val result = snackbar.showSnackbar(
                                message = context.getString(R.string.folders_hidden_toast, folder.name),
                                actionLabel = context.getString(R.string.common_undo),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                viewModel.unhideFolder(folder.path)
                            }
                        }
                    },
                ) { Text(stringResource(R.string.common_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingHideFolder = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun LibrarySectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.padding(vertical = 2.dp),
    )
}

@Composable
private fun HiddenFoldersBanner(count: Int, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.folders_hidden),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            ChevronTrailing(count.toString())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecommendedVideoCard(
    rec: RecommendedVideoItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val reasonLabel = when (rec.reason) {
        RecommendReason.CONTINUE -> stringResource(R.string.videos_rec_continue)
        RecommendReason.NEXT_UP -> stringResource(R.string.videos_rec_next_up)
        RecommendReason.HIGH_SPEC -> stringResource(R.string.videos_rec_high_spec)
        RecommendReason.RECENT -> stringResource(R.string.videos_rec_recent)
    }
    val badgeColor = when (rec.reason) {
        RecommendReason.CONTINUE, RecommendReason.NEXT_UP -> MaterialTheme.colorScheme.primary
        RecommendReason.HIGH_SPEC -> MaterialTheme.colorScheme.tertiary
        RecommendReason.RECENT -> MaterialTheme.colorScheme.secondary
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .width(226.dp)
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            ) {
                Thumbnail(
                    path = rec.item.video.thumbnailPath,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.65f)),
                            ),
                        ),
                )
                MicroBadge(
                    text = reasonLabel,
                    container = badgeColor.copy(alpha = 0.92f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
                Surface(
                    color = Color.Black.copy(alpha = 0.64f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        text = rec.item.durationLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                if (rec.item.progress > 0.01f) {
                    LinearProgressIndicator(
                        progress = { rec.item.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.22f),
                    )
                }
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = rec.item.video.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = listOfNotNull(
                        rec.folderName,
                        rec.item.resolutionLabel.takeIf { it.isNotEmpty() },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGridCard(
    folder: FolderItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (folder.latestThumbnail != null) {
                    Thumbnail(
                        path = folder.latestThumbnail,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.56f))
                            .padding(3.dp),
                    ) {
                        Icon(
                            imageVector = XPlayerIcons.Folder,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                } else {
                    Icon(
                        imageVector = XPlayerIcons.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.folders_videos, folder.videoCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                )
                Text(
                    text = folder.formattedSize,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridVideoCard(
    item: VideoListItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box {
            Thumbnail(
                path = item.video.thumbnailPath,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp),
            ) {
                Text(
                    text = item.durationLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            if (item.progress > 0.01f) {
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.22f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.video.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(4.dp))
        VideoBadgeRow(
            resolutionLabel = item.resolutionLabel,
            hdrType = item.video.hdrType,
            codecBadge = item.codecBadge,
            hasAssSubtitle = item.video.hasAssSubtitle,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = item.sizeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListVideoRow(
    item: VideoListItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(132.dp)) {
            Thumbnail(
                path = item.video.thumbnailPath,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = RoundedCornerShape(5.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp),
            ) {
                Text(
                    text = item.durationLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 3.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.video.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            VideoBadgeRow(
                resolutionLabel = item.resolutionLabel,
                hdrType = item.video.hdrType,
                codecBadge = item.codecBadge,
                hasAssSubtitle = item.video.hasAssSubtitle,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = listOfNotNull(
                    item.sizeLabel,
                    item.resolutionLabel.takeIf { it.isNotEmpty() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (item.progress > 0.01f) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}
