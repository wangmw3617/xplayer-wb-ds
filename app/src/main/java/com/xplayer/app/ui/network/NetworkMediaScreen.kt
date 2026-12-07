package com.xplayer.app.ui.network

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xplayer.app.R
import com.xplayer.app.data.local.NetworkProtocol
import com.xplayer.app.data.local.NetworkSourceEntity
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.StreamUrlEntity
import com.xplayer.app.data.network.DiscoveredLanDevice
import com.xplayer.app.data.network.LanDeviceKind
import com.xplayer.app.data.network.PinnedFolder
import com.xplayer.app.data.network.RemoteEntry
import com.xplayer.app.data.network.effectivePort
import com.xplayer.app.data.network.normalizeRemotePath
import com.xplayer.app.ui.common.rememberAppVM
import com.xplayer.app.ui.components.ChevronTrailing
import com.xplayer.app.ui.components.EmptyState
import com.xplayer.app.ui.components.GlassOverlayBadge
import com.xplayer.app.ui.components.MicroBadge
import com.xplayer.app.ui.components.Thumbnail
import com.xplayer.app.ui.components.frostedSheetContainerColor
import com.xplayer.app.ui.components.frostedSheetScrimColor
import com.xplayer.app.ui.icons.XPlayerIcons
import com.xplayer.app.ui.navigation.aboveBottomBar
import com.xplayer.app.ui.navigation.bottomBarListPadding
import com.xplayer.app.util.Formatters
import kotlinx.coroutines.launch
import java.util.Locale

private data class EditorLaunchArgs(
    val editing: NetworkSourceEntity? = null,
    val protocol: NetworkProtocol = NetworkProtocol.WEBDAV,
    val host: String? = null,
    val port: Int = 0,
    val name: String? = null,
    val useTls: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkMediaScreen(
    onPlayNetwork: (key: String, title: String) -> Unit,
) {
    val viewModel = rememberAppVM { NetworkMediaViewModel(it) }
    val sources by viewModel.sources.collectAsState()
    val streams by viewModel.streams.collectAsState()
    val historyByKey by viewModel.historyByKey.collectAsState()
    val browser by viewModel.browser.collectAsState()
    val browserSort by viewModel.browserSort.collectAsState()
    val lanDevices by viewModel.lanDevices.collectAsState()
    val lanScanning by viewModel.lanScanning.collectAsState()
    val testState by viewModel.testState.collectAsState()

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    var addSheetVisible by remember { mutableStateOf(false) }
    var lanPanelVisible by remember { mutableStateOf(false) }
    var editorArgs by remember { mutableStateOf<EditorLaunchArgs?>(null) }
    var pendingDeleteSource by remember { mutableStateOf<NetworkSourceEntity?>(null) }
    var editingStream by remember { mutableStateOf<StreamUrlEntity?>(null) }
    var streamEditorVisible by remember { mutableStateOf(false) }
    var pendingDeleteStream by remember { mutableStateOf<StreamUrlEntity?>(null) }
    var browserSearchVisible by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = browser != null) {
        browserSearchVisible = false
        viewModel.navigateUp()
    }

    LaunchedEffect(browser == null) {
        if (browser == null) browserSearchVisible = false
    }

    val activeBrowser = browser

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.aboveBottomBar()) },
        topBar = {
            LargeTopAppBar(
                navigationIcon = {
                    if (activeBrowser != null) {
                        IconButton(onClick = { viewModel.navigateUp() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.common_back),
                            )
                        }
                    }
                },
                title = {
                    if (activeBrowser == null) {
                        Column {
                            Text(
                                text = stringResource(R.string.network_title),
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = stringResource(R.string.network_subtitle, sources.size, streams.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        val sub = activeBrowser.source?.let {
                            "${it.protocol.displayLabel} · ${activeBrowser.currentPath}"
                        } ?: activeBrowser.dlnaDevice?.protocolLabel.orEmpty()
                        Column {
                            Text(
                                text = activeBrowser.title,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (activeBrowser == null) {
                        IconButton(onClick = { addSheetVisible = true }) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.network_add_source),
                            )
                        }
                    } else {
                        val bSource = activeBrowser.source
                        if (bSource != null && bSource.protocol != NetworkProtocol.M3U) {
                            val pinned = viewModel.isCurrentFolderPinned()
                            IconButton(
                                onClick = {
                                    viewModel.togglePinCurrentFolder { nowPinned ->
                                        scope.launch {
                                            snackbar.showSnackbar(
                                                context.getString(
                                                    if (nowPinned) R.string.network_folder_pinned else R.string.network_folder_unpinned,
                                                ),
                                            )
                                        }
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (pinned) XPlayerIcons.StarFilled else XPlayerIcons.StarOutline,
                                    contentDescription = stringResource(R.string.network_pin_folder),
                                    tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        IconButton(onClick = {
                            if (browserSearchVisible) {
                                browserSearchVisible = false
                                viewModel.setBrowserQuery("")
                                focusManager.clearFocus()
                            } else {
                                browserSearchVisible = true
                            }
                        }) {
                            Icon(
                                imageVector = if (browserSearchVisible) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = stringResource(R.string.videos_search),
                            )
                        }
                        IconButton(onClick = viewModel::refreshBrowser) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.codec_refresh),
                            )
                        }
                        Box {
                            IconButton(onClick = { sortMenuOpen = true }) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = stringResource(R.string.videos_sort),
                                )
                            }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                listOf(
                                    RemoteSort.NAME to R.string.videos_sort_name,
                                    RemoteSort.DATE to R.string.videos_sort_date,
                                    RemoteSort.SIZE to R.string.videos_sort_size,
                                ).forEach { (mode, labelRes) ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(labelRes)) },
                                        onClick = {
                                            viewModel.setBrowserSort(mode)
                                            sortMenuOpen = false
                                        },
                                        trailingIcon = if (browserSort == mode) {
                                            { Text("•", color = MaterialTheme.colorScheme.primary) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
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
            if (activeBrowser == null) {
                NetworkHubContent(
                    sources = sources,
                    streams = streams,
                    lanDevices = lanDevices,
                    lanScanning = lanScanning,
                    showLanPanel = lanPanelVisible || lanScanning || lanDevices.isNotEmpty(),
                    onDismissLanPanel = { lanPanelVisible = false },
                    viewModel = viewModel,
                    onOpenAddPicker = { addSheetVisible = true },
                    onOpenSource = { src, path, label ->
                        viewModel.openSource(src, path, label)
                    },
                    onEditSource = { src ->
                        viewModel.resetTestState()
                        editorArgs = EditorLaunchArgs(editing = src, protocol = src.protocol)
                    },
                    onDeleteSource = { pendingDeleteSource = it },
                    onScanLan = viewModel::discoverLan,
                    onClickLanDevice = { dev ->
                        if (dev.kind == LanDeviceKind.DLNA) {
                            viewModel.openDlna(dev)
                        } else {
                            viewModel.resetTestState()
                            editorArgs = EditorLaunchArgs(
                                protocol = dev.protocol ?: NetworkProtocol.SMB,
                                host = dev.host,
                                port = dev.port,
                                name = dev.name,
                                useTls = dev.protocolLabel == "WebDAVS",
                            )
                        }
                    },
                    onPlayDirect = { url, title ->
                        viewModel.rememberStream(url, title)
                        onPlayNetwork(url, title ?: url)
                    },
                    onEditDirect = {
                        editingStream = it
                        streamEditorVisible = true
                    },
                    onDeleteDirect = { pendingDeleteStream = it },
                )
            } else {
                NetworkBrowserContent(
                    browser = activeBrowser,
                    searchVisible = browserSearchVisible,
                    sort = browserSort,
                    historyByKey = historyByKey,
                    viewModel = viewModel,
                    onQueryChange = viewModel::setBrowserQuery,
                    onCrumbClick = viewModel::navigateToCrumb,
                    onRefresh = viewModel::refreshBrowser,
                    onOpenFolder = viewModel::navigateInto,
                    onPlayEntry = { entry ->
                        val (key, title) = viewModel.playbackArgsForEntry(entry)
                        onPlayNetwork(key, title)
                    },
                    onEditSource = activeBrowser.source?.let { src ->
                        {
                            viewModel.resetTestState()
                            editorArgs = EditorLaunchArgs(editing = src, protocol = src.protocol)
                        }
                    },
                )
            }
        }
    }

    if (addSheetVisible) {
        NetworkAddProtocolSheet(
            onDismiss = { addSheetVisible = false },
            onSelectProtocol = { proto ->
                addSheetVisible = false
                viewModel.resetTestState()
                editorArgs = EditorLaunchArgs(protocol = proto)
            },
            onSelectDirectStream = {
                addSheetVisible = false
                editingStream = null
                streamEditorVisible = true
            },
            onSelectLanScan = {
                addSheetVisible = false
                lanPanelVisible = true
                viewModel.discoverLan()
            },
        )
    }

    editorArgs?.let { args ->
        NetworkSourceEditorDialog(
            initial = args.editing,
            defaultProtocol = args.protocol,
            prefillHost = args.host,
            prefillPort = args.port,
            prefillName = args.name,
            prefillTls = args.useTls,
            testState = testState,
            onTest = viewModel::testConnection,
            onDismiss = {
                viewModel.resetTestState()
                editorArgs = null
            },
            onSave = { entity ->
                viewModel.saveSource(entity)
                viewModel.resetTestState()
                editorArgs = null
            },
        )
    }

    if (streamEditorVisible) {
        DirectStreamEditorDialog(
            initial = editingStream,
            onDismiss = {
                streamEditorVisible = false
                editingStream = null
            },
            onSave = { url, title, rawHeaders ->
                viewModel.rememberStream(url, title, rawHeaders, overwriteMeta = true)
                streamEditorVisible = false
                editingStream = null
            },
        )
    }

    pendingDeleteSource?.let { src ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSource = null },
            title = { Text(stringResource(R.string.common_delete)) },
            text = { Text(stringResource(R.string.network_delete_source_confirm, src.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSource(src.id)
                        pendingDeleteSource = null
                    },
                ) { Text(stringResource(R.string.common_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSource = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }

    pendingDeleteStream?.let { stream ->
        AlertDialog(
            onDismissRequest = { pendingDeleteStream = null },
            title = { Text(stringResource(R.string.common_delete)) },
            text = { Text(stringResource(R.string.home_network_delete_confirm, stream.customTitle ?: stream.url)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteStream(stream.id)
                        pendingDeleteStream = null
                    },
                ) { Text(stringResource(R.string.common_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteStream = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun NetworkHubContent(
    sources: List<NetworkSourceEntity>,
    streams: List<StreamUrlEntity>,
    lanDevices: List<DiscoveredLanDevice>,
    lanScanning: Boolean,
    showLanPanel: Boolean,
    onDismissLanPanel: () -> Unit,
    viewModel: NetworkMediaViewModel,
    onOpenAddPicker: () -> Unit,
    onOpenSource: (NetworkSourceEntity, String?, String?) -> Unit,
    onEditSource: (NetworkSourceEntity) -> Unit,
    onDeleteSource: (NetworkSourceEntity) -> Unit,
    onScanLan: () -> Unit,
    onClickLanDevice: (DiscoveredLanDevice) -> Unit,
    onPlayDirect: (String, String?) -> Unit,
    onEditDirect: (StreamUrlEntity) -> Unit,
    onDeleteDirect: (StreamUrlEntity) -> Unit,
) {
    val isCompletelyEmpty = sources.isEmpty() && streams.isEmpty() && !showLanPanel
    if (isCompletelyEmpty) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                onClick = onOpenAddPicker,
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = XPlayerIcons.CloudNetwork,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(42.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.network_sources_empty),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.network_sources_empty_simple_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = bottomBarListPadding(horizontal = 16.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showLanPanel) {
            item(key = "lan_card", contentType = "lanCard") {
                LanDiscoveryCard(
                    devices = lanDevices,
                    scanning = lanScanning,
                    onScan = onScanLan,
                    onDismiss = onDismissLanPanel,
                    onSelect = onClickLanDevice,
                )
            }
        }

        items(
            items = sources,
            key = { "src:${it.id}" },
            contentType = { "sourceCard" },
        ) { src ->
            NetworkSourceCard(
                source = src,
                pinnedFolders = viewModel.pinnedFoldersOf(src),
                onOpenRoot = { onOpenSource(src, null, null) },
                onOpenFolder = { folder -> onOpenSource(src, folder.path, folder.label) },
                onEdit = { onEditSource(src) },
                onDelete = { onDeleteSource(src) },
            )
        }

        if (streams.isNotEmpty()) {
            item(key = "streams_header", contentType = "sectionHeader") {
                Text(
                    text = stringResource(R.string.home_network),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            item(key = "direct_streams_card", contentType = "directStreams") {
                SavedStreamsCard(
                    streams = streams,
                    onPlay = onPlayDirect,
                    onEdit = onEditDirect,
                    onDelete = onDeleteDirect,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun NetworkAddProtocolSheet(
    onDismiss: () -> Unit,
    onSelectProtocol: (NetworkProtocol) -> Unit,
    onSelectDirectStream: () -> Unit,
    onSelectLanScan: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val protocols = remember {
        listOf(
            NetworkProtocol.SMB to R.string.network_proto_smb,
            NetworkProtocol.WEBDAV to R.string.network_proto_webdav,
            NetworkProtocol.FTP to R.string.network_proto_ftp,
            NetworkProtocol.SFTP to R.string.network_proto_sftp,
            NetworkProtocol.EMBY to R.string.network_proto_emby,
            NetworkProtocol.JELLYFIN to R.string.network_proto_jellyfin,
            NetworkProtocol.M3U to R.string.network_proto_m3u,
        )
    }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.network_pick_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.network_pick_storage),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                protocols.forEach { (proto, labelRes) ->
                    Surface(
                        onClick = { onSelectProtocol(proto) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MicroBadge(
                                text = proto.displayLabel,
                                container = protocolBadgeColor(proto),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.network_pick_other),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onSelectDirectStream)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = XPlayerIcons.Video,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.network_pick_direct),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        ChevronTrailing()
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onSelectLanScan)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = XPlayerIcons.LanScan,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.network_lan_scan),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        ChevronTrailing()
                    }
                }
            }
        }
    }
}

@Composable
private fun protocolBadgeColor(protocol: NetworkProtocol): Color = when (protocol) {
    NetworkProtocol.SMB -> MaterialTheme.colorScheme.primary
    NetworkProtocol.WEBDAV -> MaterialTheme.colorScheme.tertiary
    NetworkProtocol.FTP -> Color(0xFF0F766E)
    NetworkProtocol.SFTP -> Color(0xFF7C3AED)
    NetworkProtocol.EMBY -> Color(0xFF16A34A)
    NetworkProtocol.JELLYFIN -> Color(0xFF4F46E5)
    NetworkProtocol.M3U -> Color(0xFFD97706)
}

@Composable
private fun LanDiscoveryCard(
    devices: List<DiscoveredLanDevice>,
    scanning: Boolean,
    onScan: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (DiscoveredLanDevice) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = XPlayerIcons.LanScan,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.network_lan_title),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = if (scanning) {
                            stringResource(R.string.network_lan_scanning)
                        } else if (devices.isEmpty()) {
                            stringResource(R.string.network_lan_desc)
                        } else {
                            stringResource(R.string.network_lan_found, devices.size)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (scanning) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    TextButton(onClick = onScan) {
                        Text(stringResource(R.string.network_lan_scan))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.common_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            if (devices.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                devices.forEach { dev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(dev) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MicroBadge(
                            text = dev.protocolLabel,
                            container = if (dev.kind == LanDeviceKind.DLNA) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dev.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            dev.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        ChevronTrailing()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NetworkSourceCard(
    source: NetworkSourceEntity,
    pinnedFolders: List<PinnedFolder>,
    onOpenRoot: () -> Unit,
    onOpenFolder: (PinnedFolder) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val protoColor = protocolBadgeColor(source.protocol)

    val endpointText = buildString {
        append(source.host.trim())
        val port = source.effectivePort()
        if (port > 0 && !source.host.contains(":$port")) {
            append(':').append(port)
        }
        if (source.protocol == NetworkProtocol.SMB && source.shareName.isNotBlank()) {
            append('/').append(source.shareName)
        }
        val cleanBase = normalizeRemotePath(source.basePath)
        if (cleanBase != "/" && source.protocol !in setOf(NetworkProtocol.EMBY, NetworkProtocol.JELLYFIN, NetworkProtocol.M3U)) {
            append(" · ").append(cleanBase)
        }
    }

    Card(
        onClick = onOpenRoot,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MicroBadge(text = source.protocol.displayLabel, container = protoColor)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = endpointText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.common_apply),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.network_open)) },
                            onClick = {
                                menuOpen = false
                                onOpenRoot()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.network_edit_source)) },
                            onClick = {
                                menuOpen = false
                                onEdit()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }

            if (pinnedFolders.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    pinnedFolders.forEach { folder ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onOpenFolder(folder) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = XPlayerIcons.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = folder.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedStreamsCard(
    streams: List<StreamUrlEntity>,
    onPlay: (String, String?) -> Unit,
    onEdit: (StreamUrlEntity) -> Unit,
    onDelete: (StreamUrlEntity) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            streams.forEach { stream ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onClick = { onPlay(stream.url, stream.customTitle) },
                            onLongClick = { onEdit(stream) },
                        )
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = XPlayerIcons.Video,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stream.customTitle ?: stream.url,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stream.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { onDelete(stream) }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.common_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NetworkBrowserContent(
    browser: NetworkBrowserState,
    searchVisible: Boolean,
    sort: RemoteSort,
    historyByKey: Map<String, PlaybackHistoryEntity>,
    viewModel: NetworkMediaViewModel,
    onQueryChange: (String) -> Unit,
    onCrumbClick: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (RemoteEntry) -> Unit,
    onPlayEntry: (RemoteEntry) -> Unit,
    onEditSource: (() -> Unit)?,
) {
    val focusManager = LocalFocusManager.current
    val filteredEntries = remember(browser.entries, browser.query, sort) {
        val q = browser.query.trim()
        val comparator = when (sort) {
            RemoteSort.NAME -> compareByDescending<RemoteEntry> { it.isDirectory }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            RemoteSort.DATE -> compareByDescending<RemoteEntry> { it.isDirectory }
                .thenByDescending { it.modifiedAt }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            RemoteSort.SIZE -> compareByDescending<RemoteEntry> { it.isDirectory }
                .thenByDescending { it.sizeBytes }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        browser.entries.asSequence()
            .filter { entry ->
                val visibleType = entry.isDirectory || entry.isVideo
                visibleType && (q.isEmpty() || entry.name.contains(q, ignoreCase = true))
            }
            .sortedWith(comparator)
            .toList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (browser.crumbs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                browser.crumbs.forEachIndexed { idx, crumb ->
                    val isLast = idx == browser.crumbs.lastIndex
                    if (idx > 0) {
                        Text(
                            text = "/",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        color = if (isLast) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isLast) { onCrumbClick(idx) },
                    ) {
                        Text(
                            text = crumb.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isLast) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = searchVisible) {
            TextField(
                value = browser.query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                placeholder = { Text(stringResource(R.string.videos_search)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                shape = RoundedCornerShape(18.dp),
            )
        }

        if (browser.loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }

        PullToRefreshBox(
            isRefreshing = browser.loading,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                browser.error != null -> {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.network_connect_error),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = browser.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = onRefresh) {
                                    Text(stringResource(R.string.common_retry))
                                }
                                if (onEditSource != null) {
                                    OutlinedButton(onClick = onEditSource) {
                                        Text(stringResource(R.string.network_edit_source))
                                    }
                                }
                            }
                        }
                    }
                }

                !browser.loading && filteredEntries.isEmpty() -> {
                    EmptyState(
                        title = stringResource(R.string.network_dir_empty),
                        description = stringResource(R.string.network_dir_empty_desc),
                        icon = XPlayerIcons.Folder,
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = bottomBarListPadding(horizontal = 16.dp, top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = filteredEntries,
                            key = { "${it.isDirectory}:${it.path}" },
                            contentType = { if (it.isDirectory) "dir" else "remoteVideo" },
                        ) { entry ->
                            if (entry.isDirectory) {
                                RemoteFolderRow(entry = entry, onClick = { onOpenFolder(entry) })
                            } else {
                                val (key, _) = viewModel.playbackArgsForEntry(entry)
                                val hist = historyByKey[key]
                                val subCount = remember(entry.path, browser.entries) {
                                    viewModel.subtitleCountFor(entry, browser.entries)
                                }
                                RemoteVideoRow(
                                    entry = entry,
                                    history = hist,
                                    subtitleCount = subCount,
                                    onClick = { onPlayEntry(entry) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteFolderRow(entry: RemoteEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry.thumbnailUrl != null) {
            Thumbnail(
                path = entry.thumbnailUrl,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .size(50.dp),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = XPlayerIcons.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = entry.name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ChevronTrailing()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteVideoRow(
    entry: RemoteEntry,
    history: PlaybackHistoryEntity?,
    subtitleCount: Int,
    onClick: () -> Unit,
) {
    val extBadge = remember(entry.name) {
        entry.name.substringAfterLast('.', "").uppercase(Locale.US).takeIf { it.length in 2..5 }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (entry.thumbnailUrl != null) {
            Box(modifier = Modifier.width(108.dp)) {
                Thumbnail(
                    path = entry.thumbnailUrl,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f),
                )
                if (entry.durationMs > 0L) {
                    GlassOverlayBadge(
                        text = Formatters.duration(entry.durationMs),
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = XPlayerIcons.Video,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                extBadge?.let {
                    MicroBadge(
                        text = it,
                        container = MaterialTheme.colorScheme.surfaceContainerHighest,
                        content = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                entry.badges.forEach { badge ->
                    MicroBadge(text = badge, container = MaterialTheme.colorScheme.primary)
                }
                if (subtitleCount > 0) {
                    MicroBadge(
                        text = stringResource(R.string.network_has_sub, subtitleCount),
                        container = MaterialTheme.colorScheme.primaryContainer,
                        content = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            val metaText = listOfNotNull(
                entry.sizeBytes.takeIf { it > 0L }?.let { Formatters.size(it) },
                entry.durationMs.takeIf { it > 0L && entry.thumbnailUrl == null }?.let { Formatters.duration(it) },
                history?.takeIf { it.lastPositionMs > 1_000L }?.let {
                    stringResource(R.string.network_watched_pos, Formatters.duration(it.lastPositionMs))
                },
            ).joinToString(" · ")
            if (metaText.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val progress = history?.progress ?: 0f
            if (progress > 0.01f) {
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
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
