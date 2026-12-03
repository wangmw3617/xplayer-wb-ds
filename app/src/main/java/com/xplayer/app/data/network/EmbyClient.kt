package com.xplayer.app.data.network

import android.net.Uri
import com.xplayer.app.data.local.NetworkSourceEntity
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

internal object EmbyClient {

    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private const val AUTH_HEADER =
        """MediaBrowser Client="XPlayer", Device="Android", DeviceId="xplayer-android", Version="1.4.4""""

    data class AuthSession(
        val baseUrl: String,
        val userId: String,
        val accessToken: String,
    )

    private val sessionCache = java.util.concurrent.ConcurrentHashMap<Long, AuthSession>()

    fun clearSession(sourceId: Long) {
        sessionCache.remove(sourceId)
    }

    fun baseUrlOf(source: NetworkSourceEntity): String {
        val raw = source.host.trim().trimEnd('/')
        val withScheme = if (raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        ) {
            raw
        } else {
            val scheme = if (source.useTls) "https" else "http"
            val port = source.port.takeIf { it > 0 } ?: source.protocol.defaultPort
            val hasPort = raw.contains(':') && !raw.startsWith('[')
            if (hasPort || (scheme == "http" && port == 80) || (scheme == "https" && port == 443)) {
                "$scheme://$raw"
            } else {
                "$scheme://$raw:$port"
            }
        }
        val extra = normalizeRemotePath(source.basePath).trimEnd('/')
        return if (extra == "/" || extra.isEmpty() || withScheme.endsWith(extra)) {
            withScheme
        } else {
            "$withScheme$extra"
        }
    }

    fun authenticate(source: NetworkSourceEntity, forceRefresh: Boolean = false): AuthSession {
        if (source.id != 0L && !forceRefresh) {
            sessionCache[source.id]?.let { return it }
        }
        val baseUrl = baseUrlOf(source)
        val client = HttpClients.get(source.ignoreSsl)
        val bodyJson = JSONObject()
            .put("Username", source.username.trim())
            .put("Pw", source.password)
            .toString()

        val request = Request.Builder()
            .url("$baseUrl/Users/AuthenticateByName")
            .header("X-Emby-Authorization", AUTH_HEADER)
            .post(bodyJson.toRequestBody(JSON_TYPE))
            .build()

        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("${source.protocol.displayLabel} 认证失败 (HTTP ${resp.code})")
            }
            val json = JSONObject(resp.body?.string().orEmpty())
            val token = json.optString("AccessToken")
            val userId = json.optJSONObject("User")?.optString("Id").orEmpty()
            if (token.isBlank() || userId.isBlank()) {
                throw IOException("${source.protocol.displayLabel} 认证响应无效")
            }
            return AuthSession(baseUrl = baseUrl, userId = userId, accessToken = token).also {
                if (source.id != 0L) sessionCache[source.id] = it
            }
        }
    }

    fun listDirectory(source: NetworkSourceEntity, remotePath: String): List<RemoteEntry> {
        val norm = normalizeRemotePath(remotePath)
        val session = authenticate(source)
        return try {
            fetchItems(source, session, norm)
        } catch (authErr: UnauthorizedException) {
            val fresh = authenticate(source, forceRefresh = true)
            fetchItems(source, fresh, norm)
        }
    }

    fun resolveDirectStreamUrl(source: NetworkSourceEntity, itemPath: String): Pair<String, String?> {
        val session = authenticate(source)
        val cleanId = itemPath.trimEnd('/').substringBefore('?').substringAfterLast('/')
        val infoUrl = "${session.baseUrl}/Users/${session.userId}/Items/$cleanId"
        val client = HttpClients.get(source.ignoreSsl)
        val req = Request.Builder()
            .url(infoUrl)
            .header("X-Emby-Token", session.accessToken)
            .header("X-Emby-Authorization", AUTH_HEADER)
            .get()
            .build()
        val json = client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedException()
            if (!resp.isSuccessful) throw IOException("读取媒体详情失败 HTTP ${resp.code}")
            JSONObject(resp.body?.string().orEmpty())
        }
        val mediaSourceId = json.optJSONArray("MediaSources")
            ?.optJSONObject(0)
            ?.optString("Id")
            ?.takeIf { it.isNotBlank() }
            ?: cleanId
        val streamUrl = "${session.baseUrl}/Videos/$cleanId/stream?Static=true&MediaSourceId=$mediaSourceId&api_key=${Uri.encode(session.accessToken)}"
        val thumb = posterUrl(session, json)
        return streamUrl to thumb
    }

    private fun fetchItems(
        source: NetworkSourceEntity,
        session: AuthSession,
        normPath: String,
    ): List<RemoteEntry> {
        val client = HttpClients.get(source.ignoreSsl)
        val isRoot = normPath == "/"
        val url = if (isRoot) {
            "${session.baseUrl}/Users/${session.userId}/Views"
        } else {
            val parentId = normPath.trimEnd('/').substringAfterLast('/')
            "${session.baseUrl}/Users/${session.userId}/Items" +
                "?ParentId=${Uri.encode(parentId)}" +
                "&Fields=MediaSources,RunTimeTicks,Path" +
                "&SortBy=IsFolder,SortName&SortOrder=Ascending&Limit=500"
        }
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Token", session.accessToken)
            .header("X-Emby-Authorization", AUTH_HEADER)
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (resp.code == 401) throw UnauthorizedException()
            if (!resp.isSuccessful) throw IOException("${source.protocol.displayLabel} HTTP ${resp.code}")
            val json = JSONObject(resp.body?.string().orEmpty())
            val items = json.optJSONArray("Items") ?: return emptyList()
            return buildList(items.length()) {
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val id = item.optString("Id").takeIf { it.isNotBlank() } ?: continue
                    val rawName = item.optString("Name").ifBlank { id }
                    val type = item.optString("Type")
                    val mediaType = item.optString("MediaType")
                    val isFolder = item.optBoolean("IsFolder", false) ||
                        type in FOLDER_TYPES
                    if (!isFolder && !mediaType.equals("Video", ignoreCase = true) && type !in VIDEO_TYPES) {
                        continue
                    }
                    val seriesName = item.optString("SeriesName").takeIf { it.isNotBlank() }
                    val indexNum = item.optInt("IndexNumber", -1)
                    val displayName = if (!isFolder && type == "Episode" && indexNum > 0) {
                        val prefix = "E%02d · ".format(Locale.US, indexNum)
                        if (rawName.startsWith(prefix)) rawName else "$prefix$rawName"
                    } else if (!isFolder && seriesName != null && rawName == seriesName) {
                        rawName
                    } else {
                        rawName
                    }
                    val mediaSources = item.optJSONArray("MediaSources")
                    val firstSource = mediaSources?.optJSONObject(0)
                    val size = firstSource?.optLong("Size", -1L) ?: -1L
                    val ticks = item.optLong("RunTimeTicks", 0L)
                    val durationMs = if (ticks > 0L) ticks / 10_000L else 0L
                    val mediaSourceId = firstSource?.optString("Id")?.takeIf { it.isNotBlank() } ?: id
                    val directUrl = if (isFolder) {
                        null
                    } else {
                        "${session.baseUrl}/Videos/$id/stream?Static=true&MediaSourceId=$mediaSourceId&api_key=${Uri.encode(session.accessToken)}"
                    }
                    val badges = buildList {
                        val streams = firstSource?.optJSONArray("MediaStreams")
                        if (streams != null) {
                            for (sIdx in 0 until streams.length()) {
                                val st = streams.optJSONObject(sIdx) ?: continue
                                if (st.optString("Type") == "Video") {
                                    val w = st.optInt("Width", 0)
                                    val h = st.optInt("Height", 0)
                                    if (w >= 3840 || h >= 2160) add("4K")
                                    else if (w >= 1920 || h >= 1080) add("1080P")
                                    val vr = st.optString("VideoRange")
                                    if (vr.contains("DV", true) || vr.contains("Dolby", true)) add("DV")
                                    else if (vr.contains("HDR", true)) add("HDR")
                                    break
                                }
                            }
                        }
                    }
                    val childPath = if (isRoot) "/$id" else "$normPath/$id"
                    add(
                        RemoteEntry(
                            path = childPath,
                            name = displayName,
                            isDirectory = isFolder,
                            sizeBytes = if (isFolder) -1L else size,
                            isVideo = !isFolder,
                            isSubtitle = false,
                            thumbnailUrl = posterUrl(session, item),
                            directUrl = directUrl,
                            durationMs = durationMs,
                            badges = badges,
                        ),
                    )
                }
            }
        }
    }

    private fun posterUrl(session: AuthSession, item: JSONObject): String? {
        val id = item.optString("Id").takeIf { it.isNotBlank() } ?: return null
        val tag = item.optJSONObject("ImageTags")?.optString("Primary")?.takeIf { it.isNotBlank() }
        val thumbTag = item.optJSONObject("ImageTags")?.optString("Thumb")?.takeIf { it.isNotBlank() }
        return when {
            tag != null -> "${session.baseUrl}/Items/$id/Images/Primary?tag=$tag&maxWidth=640&api_key=${Uri.encode(session.accessToken)}"
            thumbTag != null -> "${session.baseUrl}/Items/$id/Images/Thumb?tag=$thumbTag&maxWidth=640&api_key=${Uri.encode(session.accessToken)}"
            else -> null
        }
    }

    private class UnauthorizedException : IOException("401 Unauthorized")

    private val FOLDER_TYPES = setOf("CollectionFolder", "Folder", "UserView", "Series", "Season", "BoxSet")
    private val VIDEO_TYPES = setOf("Movie", "Episode", "Video", "MusicVideo")
}
