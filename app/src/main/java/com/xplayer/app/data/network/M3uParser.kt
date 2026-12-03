package com.xplayer.app.data.network

import com.xplayer.app.data.local.NetworkSourceEntity
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/**
 * M3U / M3U8 IPTV 与远程片单解析器：支持 URL 订阅以及按 `group-title` 自动分组浏览。
 */
internal object M3uParser {

    private val ATTR_REGEX = Regex("""([\w-]+)="([^"]*)"""")

    data class Channel(
        val title: String,
        val url: String,
        val group: String,
        val logo: String?,
    )

    fun listDirectory(source: NetworkSourceEntity, remotePath: String): List<RemoteEntry> {
        val text = fetchPlaylistText(source)
        val channels = parse(text)
        if (channels.isEmpty()) return emptyList()

        val norm = normalizeRemotePath(remotePath)
        val grouped = channels.groupBy { it.group }
        if (norm == "/" && grouped.size > 1) {
            return grouped.keys
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .map { groupName ->
                    RemoteEntry(
                        path = "/group/$groupName",
                        name = groupName,
                        isDirectory = true,
                    )
                }
        }

        val targetChannels = if (norm.startsWith("/group/")) {
            val groupName = norm.removePrefix("/group/")
            grouped[groupName].orEmpty()
        } else {
            channels
        }

        return targetChannels.mapIndexed { idx, ch ->
            RemoteEntry(
                path = ch.url,
                name = ch.title.ifBlank { "Channel ${idx + 1}" },
                isDirectory = false,
                isVideo = true,
                isSubtitle = false,
                isPlaylist = false,
                thumbnailUrl = ch.logo,
                directUrl = ch.url,
                badges = listOf("LIVE"),
            )
        }
    }

    private fun fetchPlaylistText(source: NetworkSourceEntity): String {
        val inline = source.extraJson?.takeIf { it.contains("#EXTINF", ignoreCase = true) || it.contains("://") }
        if (source.host.isBlank() && inline != null) return inline

        val url = source.host.trim()
        val req = Request.Builder().url(url).get().build()
        HttpClients.get(source.ignoreSsl).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("M3U 加载失败 (HTTP ${resp.code})")
            }
            return resp.body?.string().orEmpty()
        }
    }

    fun parse(content: String): List<Channel> {
        if (content.isBlank()) return emptyList()
        val result = mutableListOf<Channel>()
        var pendingTitle: String? = null
        var pendingGroup = "默认频道"
        var pendingLogo: String? = null

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val attrs = mutableMapOf<String, String>()
                ATTR_REGEX.findAll(line).forEach { match ->
                    attrs[match.groupValues[1].lowercase(Locale.US)] = match.groupValues[2]
                }
                pendingGroup = attrs["group-title"]?.trim()?.ifBlank { null } ?: "默认频道"
                pendingLogo = attrs["tvg-logo"]?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
                pendingTitle = line.substringAfterLast(',', "").trim()
            } else if (!line.startsWith('#')) {
                if (line.contains("://")) {
                    result += Channel(
                        title = pendingTitle?.takeIf { it.isNotBlank() }
                            ?: line.substringAfterLast('/').substringBefore('?').ifBlank { line },
                        url = line,
                        group = pendingGroup,
                        logo = pendingLogo,
                    )
                }
                pendingTitle = null
                pendingGroup = "默认频道"
                pendingLogo = null
            }
        }
        return result
    }
}
