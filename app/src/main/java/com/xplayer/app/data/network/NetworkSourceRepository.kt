package com.xplayer.app.data.network

import android.content.Context
import android.util.Log
import com.xplayer.app.data.local.NetworkProtocol
import com.xplayer.app.data.local.NetworkSourceDao
import com.xplayer.app.data.local.NetworkSourceEntity
import com.xplayer.app.data.scanner.SubtitleFinder
import com.xplayer.app.data.source.NetworkUrlSource
import com.xplayer.app.data.source.SidecarSubtitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.Locale

class NetworkSourceRepository(
    private val context: Context,
    private val dao: NetworkSourceDao,
    private val proxy: NetworkStreamProxy,
) {

    val sources: Flow<List<NetworkSourceEntity>> = dao.observeAll()

    suspend fun find(id: Long): NetworkSourceEntity? = withContext(Dispatchers.IO) {
        dao.findById(id)
    }

    suspend fun save(entity: NetworkSourceEntity): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val normalized = entity.copy(
            name = entity.name.trim(),
            host = entity.host.trim(),
            shareName = entity.shareName.trim(),
            basePath = if (entity.protocol == NetworkProtocol.WEBDAV) {
                WebDavClient.parseEndpoint(entity).initialPath
            } else {
                normalizeRemotePath(entity.basePath)
            },
            username = entity.username.trim(),
            domain = entity.domain.trim(),
            createdAt = if (entity.createdAt > 0L) entity.createdAt else now,
            lastConnectedAt = if (entity.lastConnectedAt > 0L) entity.lastConnectedAt else now,
        )
        EmbyClient.clearSession(normalized.id)
        dao.upsert(normalized)
    }

    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        EmbyClient.clearSession(id)
        dao.delete(id)
    }

    suspend fun togglePinnedFolder(source: NetworkSourceEntity, path: String, label: String): Boolean =
        withContext(Dispatchers.IO) {
            val normPath = normalizeRemotePath(path)
            val existing = PinnedFolderCodec.decode(source.pinnedFoldersJson).toMutableList()
            val idx = existing.indexOfFirst { normalizeRemotePath(it.path) == normPath }
            val pinnedNow = if (idx >= 0) {
                existing.removeAt(idx)
                false
            } else {
                val safeLabel = label.trim().ifEmpty {
                    normPath.substringAfterLast('/').ifEmpty { source.name }
                }
                existing += PinnedFolder(label = safeLabel, path = normPath)
                true
            }
            dao.updatePinnedFolders(source.id, PinnedFolderCodec.encode(existing))
            pinnedNow
        }

    fun initialBrowsePath(source: NetworkSourceEntity): String = when (source.protocol) {
        NetworkProtocol.WEBDAV -> WebDavClient.parseEndpoint(source).initialPath
        NetworkProtocol.SMB, NetworkProtocol.FTP, NetworkProtocol.SFTP -> normalizeRemotePath(source.basePath)
        NetworkProtocol.EMBY, NetworkProtocol.JELLYFIN, NetworkProtocol.M3U -> "/"
    }

    suspend fun testConnection(source: NetworkSourceEntity): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val path = initialBrowsePath(source)
            listEntries(source, path).size
        }
    }

    suspend fun browse(source: NetworkSourceEntity, path: String): Result<RemoteBrowseResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val entries = listEntries(source, path)
                if (source.id > 0L) {
                    dao.touch(source.id, System.currentTimeMillis())
                }
                val normPath = normalizeRemotePath(path)
                val title = when {
                    normPath == "/" -> source.name
                    else -> normPath.substringAfterLast('/').ifBlank { source.name }
                }
                RemoteBrowseResult(
                    currentPath = normPath,
                    displayTitle = title,
                    entries = entries,
                )
            }
        }

    private fun listEntries(source: NetworkSourceEntity, path: String): List<RemoteEntry> {
        val norm = normalizeRemotePath(path)
        return when (source.protocol) {
            NetworkProtocol.WEBDAV -> WebDavClient.listDirectory(source, norm)
            NetworkProtocol.SMB -> SmbClientAdapter.listDirectory(source, norm)
            NetworkProtocol.FTP -> FtpClientAdapter.listDirectory(source, norm)
            NetworkProtocol.SFTP -> SftpClientAdapter.listDirectory(source, norm)
            NetworkProtocol.EMBY, NetworkProtocol.JELLYFIN -> EmbyClient.listDirectory(source, norm)
            NetworkProtocol.M3U -> M3uParser.listDirectory(source, norm)
        }
    }

    /**
     * 为播放准备指定远端视频源，同时构造同目录清晰度/剧集连播列表与自动下载外挂字幕。
     */
    suspend fun preparePlayback(
        sourceId: Long,
        remotePath: String,
        fallbackTitle: String,
    ): PreparedRemotePlayback? = withContext(Dispatchers.IO) {
        val source = dao.findById(sourceId) ?: return@withContext null
        val persistentKey = RemoteProtocolUri.build(sourceId, remotePath, fallbackTitle)

        if (source.protocol == NetworkProtocol.M3U) {
            val url = remotePath
            return@withContext PreparedRemotePlayback(
                current = NetworkUrlSource(
                    url = url,
                    displayName = fallbackTitle.ifBlank { url },
                    persistentKey = persistentKey,
                    folderPath = source.name,
                ),
                playlist = emptyList(),
            )
        }

        val parentDir = parentRemotePath(remotePath)
        val siblings = runCatching { listEntries(source, parentDir) }.getOrDefault(emptyList())
        val videoSiblings = siblings.filter { !it.isDirectory && it.isVideo }

        val targetEntry = videoSiblings.firstOrNull { it.path == remotePath }
        val resolvedTitle = targetEntry?.name ?: fallbackTitle.ifBlank { remotePath.substringAfterLast('/') }

        val matchedSubEntries = if (source.protocol != NetworkProtocol.EMBY &&
            source.protocol != NetworkProtocol.JELLYFIN
        ) {
            findMatchingRemoteSubtitles(resolvedTitle, siblings)
        } else {
            emptyList()
        }
        val cachedSubs = matchedSubEntries.mapNotNull { subEntry ->
            downloadSubtitleToCache(source, subEntry)
        }
        val hasAss = cachedSubs.any { SubtitleFinder.isAss(it.path) }

        val currentPlayableUrl = resolvePlayableUrl(
            source = source,
            remotePath = remotePath,
            fileName = resolvedTitle,
            knownSize = targetEntry?.sizeBytes ?: -1L,
            directUrl = targetEntry?.directUrl,
        )
        val currentThumb = targetEntry?.thumbnailUrl ?: if (
            source.protocol == NetworkProtocol.EMBY || source.protocol == NetworkProtocol.JELLYFIN
        ) {
            runCatching { EmbyClient.resolveDirectStreamUrl(source, remotePath).second }.getOrNull()
        } else {
            null
        }

        val current = NetworkUrlSource(
            url = currentPlayableUrl,
            displayName = resolvedTitle,
            persistentKey = persistentKey,
            subtitles = cachedSubs,
            hasAssSubtitle = hasAss,
            thumbnailUrl = currentThumb,
            folderPath = "${source.name} · ${parentDir.substringAfterLast('/').ifEmpty { "/" }}",
        )

        val currentIdx = videoSiblings.indexOfFirst { it.path == remotePath }
        val playlist = if (videoSiblings.isEmpty()) {
            listOf(current)
        } else {
            videoSiblings.mapIndexed { idx, entry ->
                if (entry.path == remotePath) {
                    current
                } else {
                    val sibKey = RemoteProtocolUri.build(sourceId, entry.path, entry.name)
                    val sibSubEntries = if (source.protocol != NetworkProtocol.EMBY &&
                        source.protocol != NetworkProtocol.JELLYFIN
                    ) {
                        findMatchingRemoteSubtitles(entry.name, siblings)
                    } else {
                        emptyList()
                    }
                    // 预缓存下一集的同目录外挂字幕，保证自动/手动切下一集无需二次等待
                    val cachedNextSubs = if (currentIdx >= 0 && idx == currentIdx + 1) {
                        sibSubEntries.mapNotNull { downloadSubtitleToCache(source, it) }
                    } else {
                        emptyList()
                    }
                    val sibHasAss = sibSubEntries.any { SubtitleFinder.isAss(it.name) } ||
                        cachedNextSubs.any { SubtitleFinder.isAss(it.path) }
                    NetworkUrlSource(
                        url = resolvePlayableUrl(
                            source = source,
                            remotePath = entry.path,
                            fileName = entry.name,
                            knownSize = entry.sizeBytes,
                            directUrl = entry.directUrl,
                        ),
                        displayName = entry.name,
                        persistentKey = sibKey,
                        subtitles = cachedNextSubs,
                        hasAssSubtitle = sibHasAss,
                        thumbnailUrl = entry.thumbnailUrl,
                        folderPath = current.folderPath,
                    )
                }
            }
        }
        val index = playlist.indexOfFirst { it.key == persistentKey }.coerceAtLeast(0)
        PreparedRemotePlayback(
            current = playlist[index],
            playlist = playlist,
            playlistIndex = index,
        )
    }

    private fun resolvePlayableUrl(
        source: NetworkSourceEntity,
        remotePath: String,
        fileName: String,
        knownSize: Long,
        directUrl: String?,
    ): String {
        return when (source.protocol) {
            NetworkProtocol.SMB,
            NetworkProtocol.FTP,
            NetworkProtocol.SFTP,
            NetworkProtocol.WEBDAV,
            -> proxy.register(source, remotePath, fileName, knownSize)
            NetworkProtocol.EMBY, NetworkProtocol.JELLYFIN -> {
                val url = directUrl ?: EmbyClient.resolveDirectStreamUrl(source, remotePath).first
                if (source.ignoreSsl && url.startsWith("https://", ignoreCase = true)) {
                    proxy.register(source, remotePath, fileName, knownSize, directUrl = url)
                } else {
                    url
                }
            }
            NetworkProtocol.M3U -> directUrl ?: remotePath
        }
    }

    private fun downloadSubtitleToCache(
        source: NetworkSourceEntity,
        entry: RemoteEntry,
    ): SidecarSubtitle? {
        if (entry.sizeBytes > MAX_REMOTE_SUB_BYTES) return null
        return runCatching {
            val dir = File(context.cacheDir, "remote_subs").apply { mkdirs() }
            val safeName = entry.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { "sub.srt" }
            val hash = "${source.id}_${entry.path}".hashCode().toUInt().toString(16)
            val target = File(dir, "${hash}_$safeName")
            if (!target.exists() || target.length() == 0L) {
                val bytes = readSmallFileBytes(source, entry.path)
                if (bytes.isEmpty() || bytes.size > MAX_REMOTE_SUB_BYTES) return null
                target.writeBytes(bytes)
            }
            SidecarSubtitle(
                path = target.absolutePath,
                name = entry.name,
                mimeType = SubtitleFinder.mimeFor(entry.name) ?: "text/x-ssa",
            )
        }.onFailure {
            Log.w(TAG, "cache remote sub failed (${entry.name}): ${it.message}")
        }.getOrNull()
    }

    private fun readSmallFileBytes(source: NetworkSourceEntity, remotePath: String): ByteArray {
        return when (source.protocol) {
            NetworkProtocol.WEBDAV -> {
                WebDavClient.openStreamResponse(source, remotePath, "GET").use { resp ->
                    if (!resp.isSuccessful) throw IOException("WebDAV sub HTTP ${resp.code}")
                    resp.body?.bytes() ?: ByteArray(0)
                }
            }
            NetworkProtocol.SMB -> {
                SmbClientAdapter.openFileHandle(source, remotePath).use { handle ->
                    val size = handle.fileSize
                    if (size <= 0L || size > MAX_REMOTE_SUB_BYTES) return ByteArray(0)
                    val out = ByteArray(size.toInt())
                    var pos = 0
                    while (pos < out.size) {
                        val read = handle.readAt(out, pos.toLong(), minOf(32_768, out.size - pos))
                        if (read <= 0) break
                        pos += read
                    }
                    if (pos == out.size) out else out.copyOf(pos)
                }
            }
            NetworkProtocol.FTP -> {
                FtpClientAdapter.openStream(source, remotePath, 0L, -1L).use { stream ->
                    stream.inputStream.readBytesLimited(MAX_REMOTE_SUB_BYTES)
                }
            }
            NetworkProtocol.SFTP -> {
                SftpClientAdapter.openStream(source, remotePath, 0L, -1L).use { stream ->
                    stream.inputStream.readBytesLimited(MAX_REMOTE_SUB_BYTES)
                }
            }
            NetworkProtocol.EMBY, NetworkProtocol.JELLYFIN, NetworkProtocol.M3U -> {
                val req = Request.Builder().url(remotePath).get().build()
                HttpClients.get(source.ignoreSsl).newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) ByteArray(0) else resp.body?.bytes() ?: ByteArray(0)
                }
            }
        }
    }

    private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val r = read(buf)
            if (r <= 0) break
            total += r
            if (total > limit) error("remote subtitle too large")
            out.write(buf, 0, r)
        }
        return out.toByteArray()
    }

    data class PreparedRemotePlayback(
        val current: NetworkUrlSource,
        val playlist: List<NetworkUrlSource>,
        val playlistIndex: Int = 0,
    )

    companion object {
        private const val TAG = "NetworkSourceRepo"
        private const val MAX_REMOTE_SUB_BYTES = 10 * 1024 * 1024
    }
}
