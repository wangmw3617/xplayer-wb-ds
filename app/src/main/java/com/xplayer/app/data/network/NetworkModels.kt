package com.xplayer.app.data.network

import android.net.Uri
import com.xplayer.app.data.local.NetworkProtocol
import com.xplayer.app.data.local.NetworkSourceEntity
import com.xplayer.app.data.scanner.MediaScanner
import com.xplayer.app.data.scanner.SubtitleFinder
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class PinnedFolder(
    val label: String,
    val path: String,
)

data class RemoteEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = -1L,
    val modifiedAt: Long = 0L,
    val isVideo: Boolean = !isDirectory && MediaScanner.isVideoFile(name),
    val isSubtitle: Boolean = !isDirectory && SubtitleFinder.isSubtitle(name),
    val isPlaylist: Boolean = !isDirectory && isM3uFile(name),
    val mimeType: String? = mimeForMediaName(name),
    val thumbnailUrl: String? = null,
    val directUrl: String? = null,
    val durationMs: Long = 0L,
    val badges: List<String> = emptyList(),
)

enum class LanDeviceKind { DLNA, MDNS }

data class DiscoveredLanDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val protocol: NetworkProtocol?,
    val protocolLabel: String,
    val kind: LanDeviceKind,
    val locationUrl: String? = null,
    val subtitle: String? = null,
)

data class RemoteBrowseResult(
    val currentPath: String,
    val displayTitle: String,
    val entries: List<RemoteEntry>,
)

data class ResolvedRemoteStream(
    val playbackUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val displayName: String,
    val persistentKey: String,
    val folderPath: String?,
    val thumbnailUrl: String? = null,
    val playlist: List<RemotePlaylistMember> = emptyList(),
    val matchedSubtitles: List<RemoteEntry> = emptyList(),
)

data class RemotePlaylistMember(
    val persistentKey: String,
    val displayName: String,
    val playbackUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val folderPath: String? = null,
    val thumbnailUrl: String? = null,
    val hasAssHint: Boolean = false,
)

object RemoteProtocolUri {
    private const val SCHEME = "xremote"

    fun build(sourceId: Long, remotePath: String, displayName: String? = null): String {
        val builder = Uri.Builder()
            .scheme(SCHEME)
            .authority(sourceId.toString())
            .appendQueryParameter("path", remotePath)
        if (!displayName.isNullOrBlank()) {
            builder.appendQueryParameter("name", displayName)
        }
        return builder.build().toString()
    }

    data class Parsed(val sourceId: Long, val path: String, val name: String?)

    fun parse(raw: String): Parsed? {
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        if (!SCHEME.equals(uri.scheme, ignoreCase = true)) return null
        val sourceId = uri.authority?.toLongOrNull() ?: return null
        val path = uri.getQueryParameter("path") ?: "/"
        val name = uri.getQueryParameter("name")
        return Parsed(sourceId, path, name)
    }

    fun isRemoteKey(raw: String): Boolean =
        raw.startsWith("$SCHEME://", ignoreCase = true)
}

object PinnedFolderCodec {

    fun decode(json: String?): List<PinnedFolder> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val path = obj.optString("path").trim()
                    if (path.isEmpty()) continue
                    val label = obj.optString("label").trim().ifEmpty { path.trim('/').ifEmpty { "/" } }
                    add(PinnedFolder(label = label, path = path))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encode(folders: List<PinnedFolder>): String? {
        if (folders.isEmpty()) return null
        val arr = JSONArray()
        folders.distinctBy { normalizeRemotePath(it.path) }.forEach { folder ->
            arr.put(
                JSONObject()
                    .put("label", folder.label.trim().ifEmpty { folder.path })
                    .put("path", normalizeRemotePath(folder.path)),
            )
        }
        return arr.toString()
    }
}

fun NetworkSourceEntity.effectivePort(): Int =
    if (port > 0) port else protocol.defaultPort

fun normalizeRemotePath(raw: String?): String {
    val clean = raw.orEmpty().trim().replace('\\', '/')
    if (clean.isEmpty() || clean == "/") return "/"
    val normalized = clean.replace(Regex("/+"), "/")
    return if (normalized.startsWith("/")) normalized.trimEnd('/').ifEmpty { "/" } else "/${normalized.trimEnd('/')}"
}

fun parentRemotePath(path: String): String {
    val norm = normalizeRemotePath(path)
    if (norm == "/") return "/"
    val idx = norm.lastIndexOf('/')
    return if (idx <= 0) "/" else norm.substring(0, idx)
}

fun isM3uFile(name: String): Boolean {
    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
    return ext == "m3u" || ext == "m3u8"
}

fun mimeForMediaName(name: String): String {
    return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "flv" -> "video/x-flv"
        "ts", "mts", "m2ts" -> "video/mp2t"
        "mpg", "mpeg" -> "video/mpeg"
        "3gp" -> "video/3gpp"
        "wmv" -> "video/x-ms-wmv"
        "ogv" -> "video/ogg"
        "m3u8" -> "application/vnd.apple.mpegurl"
        else -> "application/octet-stream"
    }
}

/** 根据同目录条目列表为视频自动匹配外挂字幕（与本地 SubtitleFinder 同规则） */
fun findMatchingRemoteSubtitles(videoName: String, entries: List<RemoteEntry>): List<RemoteEntry> {
    val base = videoName.substringBeforeLast('.').lowercase(Locale.US)
    if (base.isEmpty()) return emptyList()
    return entries.asSequence()
        .filter { !it.isDirectory && it.isSubtitle }
        .filter { sub ->
            val subBase = sub.name.substringBeforeLast('.').lowercase(Locale.US)
            SubtitleFinder.matchesBase(subBase, base)
        }
        .sortedBy { it.name.lowercase(Locale.US) }
        .toList()
}
