package com.xplayer.app.ui.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xplayer.app.AppContainer
import com.xplayer.app.data.local.NetworkProtocol
import com.xplayer.app.data.local.NetworkSourceEntity
import com.xplayer.app.data.local.PlaybackHistoryEntity
import com.xplayer.app.data.local.SourceType
import com.xplayer.app.data.local.StreamUrlEntity
import com.xplayer.app.data.network.DiscoveredLanDevice
import com.xplayer.app.data.network.LanDiscoveryManager
import com.xplayer.app.data.network.PinnedFolder
import com.xplayer.app.data.network.PinnedFolderCodec
import com.xplayer.app.data.network.RemoteEntry
import com.xplayer.app.data.network.RemoteProtocolUri
import com.xplayer.app.data.network.findMatchingRemoteSubtitles
import com.xplayer.app.data.network.normalizeRemotePath
import com.xplayer.app.data.repository.StreamRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class RemoteSort { NAME, DATE, SIZE }

data class BrowserCrumb(
    val path: String,
    val label: String,
)

data class NetworkBrowserState(
    val source: NetworkSourceEntity? = null,
    val dlnaDevice: DiscoveredLanDevice? = null,
    val crumbs: List<BrowserCrumb> = emptyList(),
    val entries: List<RemoteEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val query: String = "",
) {
    val currentPath: String get() = crumbs.lastOrNull()?.path ?: "/"
    val title: String get() = crumbs.lastOrNull()?.label ?: source?.name ?: dlnaDevice?.name.orEmpty()
    val isDlna: Boolean get() = dlnaDevice != null
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(val itemCount: Int) : ConnectionTestState
    data class Failure(val message: String) : ConnectionTestState
}

class NetworkMediaViewModel(private val container: AppContainer) : ViewModel() {

    val sources: StateFlow<List<NetworkSourceEntity>> = container.networkSourceRepository.sources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val streams: StateFlow<List<StreamUrlEntity>> = container.streamRepository.items
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val historyByKey: StateFlow<Map<String, PlaybackHistoryEntity>> = container.playbackRepository.history
        .map { list ->
            list.asSequence()
                .filter { it.sourceType == SourceType.NETWORK }
                .associateBy { it.mediaId }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _browser = MutableStateFlow<NetworkBrowserState?>(null)
    val browser: StateFlow<NetworkBrowserState?> = _browser.asStateFlow()

    val browserSort = MutableStateFlow(RemoteSort.NAME)

    fun setBrowserSort(value: RemoteSort) {
        browserSort.value = value
    }

    private val _lanDevices = MutableStateFlow<List<DiscoveredLanDevice>>(emptyList())
    val lanDevices: StateFlow<List<DiscoveredLanDevice>> = _lanDevices.asStateFlow()

    private val _lanScanning = MutableStateFlow(false)
    val lanScanning: StateFlow<Boolean> = _lanScanning.asStateFlow()

    private val _testState = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    val testState: StateFlow<ConnectionTestState> = _testState.asStateFlow()

    fun discoverLan() {
        if (_lanScanning.value) return
        viewModelScope.launch {
            _lanScanning.value = true
            val found = runCatching { LanDiscoveryManager.discoverAll(container.application) }
                .getOrDefault(emptyList())
            _lanDevices.value = found
            _lanScanning.value = false
        }
    }

    fun openSource(source: NetworkSourceEntity, targetPath: String? = null, targetLabel: String? = null) {
        val initial = container.networkSourceRepository.initialBrowsePath(source)
        val desired = targetPath?.let { normalizeRemotePath(it) } ?: initial
        val rootCrumb = BrowserCrumb(path = "/", label = source.name)
        val crumbs = buildList {
            add(rootCrumb)
            if (desired != "/") {
                add(
                    BrowserCrumb(
                        path = desired,
                        label = targetLabel ?: desired.substringAfterLast('/').ifBlank { desired },
                    ),
                )
            }
        }
        _browser.value = NetworkBrowserState(
            source = source,
            crumbs = crumbs,
            loading = true,
        )
        loadCurrentDirectory()
    }

    fun openDlna(device: DiscoveredLanDevice) {
        _browser.value = NetworkBrowserState(
            dlnaDevice = device,
            crumbs = listOf(BrowserCrumb(path = "0", label = device.name)),
            loading = true,
        )
        loadCurrentDirectory()
    }

    fun navigateInto(entry: RemoteEntry) {
        val current = _browser.value ?: return
        if (!entry.isDirectory) return
        _browser.value = current.copy(
            crumbs = current.crumbs + BrowserCrumb(path = entry.path, label = entry.name),
            loading = true,
            error = null,
            query = "",
        )
        loadCurrentDirectory()
    }

    fun navigateToCrumb(index: Int) {
        val current = _browser.value ?: return
        if (index !in current.crumbs.indices || index == current.crumbs.lastIndex) return
        _browser.value = current.copy(
            crumbs = current.crumbs.take(index + 1),
            loading = true,
            error = null,
            query = "",
        )
        loadCurrentDirectory()
    }

    fun navigateUp(): Boolean {
        val current = _browser.value ?: return false
        if (current.crumbs.size > 1) {
            _browser.value = current.copy(
                crumbs = current.crumbs.dropLast(1),
                loading = true,
                error = null,
                query = "",
            )
            loadCurrentDirectory()
        } else {
            _browser.value = null
        }
        return true
    }

    fun closeBrowser() {
        _browser.value = null
    }

    fun refreshBrowser() {
        if (_browser.value != null) {
            loadCurrentDirectory()
        }
    }

    fun setBrowserQuery(value: String) {
        _browser.value = _browser.value?.copy(query = value)
    }

    fun isCurrentFolderPinned(): Boolean {
        val b = _browser.value ?: return false
        val src = b.source ?: return false
        val cur = normalizeRemotePath(b.currentPath)
        return PinnedFolderCodec.decode(src.pinnedFoldersJson).any { normalizeRemotePath(it.path) == cur }
    }

    fun togglePinCurrentFolder(onDone: (Boolean) -> Unit = {}) {
        val b = _browser.value ?: return
        val src = b.source ?: return
        viewModelScope.launch {
            val pinned = container.networkSourceRepository.togglePinnedFolder(
                source = src,
                path = b.currentPath,
                label = b.title,
            )
            val updated = container.networkSourceRepository.find(src.id)
            if (updated != null) {
                _browser.value = _browser.value?.copy(source = updated)
            }
            onDone(pinned)
        }
    }

    private fun loadCurrentDirectory() {
        val targetState = _browser.value ?: return
        _browser.value = targetState.copy(loading = true, error = null)
        viewModelScope.launch {
            val result = if (targetState.dlnaDevice != null) {
                val controlUrl = targetState.dlnaDevice.locationUrl.orEmpty()
                runCatching {
                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                        LanDiscoveryManager.browseDlna(controlUrl, targetState.currentPath)
                    }
                }
            } else {
                val src = targetState.source ?: return@launch
                container.networkSourceRepository.browse(src, targetState.currentPath)
                    .map { it.entries }
            }

            // 仅当仍在同一目录时才回填结果，避免快速切换返回造成乱序覆写
            val latest = _browser.value ?: return@launch
            if (latest.currentPath != targetState.currentPath ||
                latest.source?.id != targetState.source?.id ||
                latest.dlnaDevice?.id != targetState.dlnaDevice?.id
            ) {
                return@launch
            }

            result.fold(
                onSuccess = { list ->
                    _browser.value = latest.copy(entries = list, loading = false, error = null)
                },
                onFailure = { err ->
                    _browser.value = latest.copy(
                        loading = false,
                        error = err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName,
                    )
                },
            )
        }
    }

    fun testConnection(entity: NetworkSourceEntity) {
        viewModelScope.launch {
            _testState.value = ConnectionTestState.Testing
            val res = container.networkSourceRepository.testConnection(entity)
            _testState.value = res.fold(
                onSuccess = { ConnectionTestState.Success(it) },
                onFailure = { err ->
                    ConnectionTestState.Failure(
                        err.message?.takeIf { it.isNotBlank() } ?: err.javaClass.simpleName,
                    )
                },
            )
        }
    }

    fun resetTestState() {
        _testState.value = ConnectionTestState.Idle
    }

    fun saveSource(entity: NetworkSourceEntity) {
        viewModelScope.launch {
            val savedId = container.networkSourceRepository.save(entity)
            val currentBrowser = _browser.value
            if (currentBrowser?.source?.id == savedId) {
                val fresh = container.networkSourceRepository.find(savedId)
                if (fresh != null) {
                    _browser.value = currentBrowser.copy(source = fresh)
                }
            }
        }
    }

    fun deleteSource(id: Long) {
        viewModelScope.launch {
            container.networkSourceRepository.delete(id)
            if (_browser.value?.source?.id == id) {
                _browser.value = null
            }
        }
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

    fun deleteStream(id: Long) {
        viewModelScope.launch { container.streamRepository.delete(id) }
    }

    fun playbackArgsForEntry(entry: RemoteEntry): Pair<String, String> {
        val state = _browser.value
        val source = state?.source
        return if (source != null && source.protocol != NetworkProtocol.M3U) {
            RemoteProtocolUri.build(source.id, entry.path, entry.name) to entry.name
        } else {
            (entry.directUrl ?: entry.path) to entry.name
        }
    }

    fun subtitleCountFor(entry: RemoteEntry, entries: List<RemoteEntry>): Int {
        if (entry.isDirectory || !entry.isVideo) return 0
        return findMatchingRemoteSubtitles(entry.name, entries).size
    }

    fun pinnedFoldersOf(source: NetworkSourceEntity): List<PinnedFolder> =
        PinnedFolderCodec.decode(source.pinnedFoldersJson)
}
