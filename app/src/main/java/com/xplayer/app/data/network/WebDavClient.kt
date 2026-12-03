package com.xplayer.app.data.network

import android.net.Uri
import android.util.Xml
import com.xplayer.app.data.local.NetworkSourceEntity
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.net.URI
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal object WebDavClient {

    private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
    private const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8" ?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:displayname/>
    <D:resourcetype/>
    <D:getcontentlength/>
    <D:getcontenttype/>
    <D:getlastmodified/>
  </D:prop>
</D:propfind>"""

    data class Endpoint(
        val origin: String,
        val initialPath: String,
    )

    fun parseEndpoint(source: NetworkSourceEntity): Endpoint {
        val rawHost = source.host.trim()
        val withScheme = if (rawHost.startsWith("http://", ignoreCase = true) ||
            rawHost.startsWith("https://", ignoreCase = true)
        ) {
            rawHost
        } else {
            val scheme = if (source.useTls) "https" else "http"
            "$scheme://$rawHost"
        }
        val uri = runCatching { URI(withScheme.trimEnd('/')) }.getOrNull()
        val scheme = uri?.scheme?.lowercase(Locale.US) ?: if (source.useTls) "https" else "http"
        val host = uri?.host?.takeIf { it.isNotBlank() } ?: rawHost.removePrefix("http://").removePrefix("https://").substringBefore('/')
        val explicitPort = uri?.port?.takeIf { it > 0 } ?: source.port.takeIf { it > 0 }
        val portSuffix = if (explicitPort != null &&
            !((scheme == "http" && explicitPort == 80) || (scheme == "https" && explicitPort == 443))
        ) {
            ":$explicitPort"
        } else {
            ""
        }
        val origin = "$scheme://$host$portSuffix"

        val hostPath = normalizeRemotePath(uri?.path)
        val cfgBase = normalizeRemotePath(source.basePath)
        val initialPath = when {
            hostPath == "/" -> cfgBase
            cfgBase == "/" -> hostPath
            cfgBase.equals(hostPath, ignoreCase = false) || cfgBase.startsWith("$hostPath/") -> cfgBase
            else -> normalizeRemotePath("$hostPath/${cfgBase.trimStart('/')}")
        }
        return Endpoint(origin = origin, initialPath = initialPath)
    }

    fun buildUrl(source: NetworkSourceEntity, remotePath: String, trailingSlash: Boolean = false): String {
        val endpoint = parseEndpoint(source)
        val clean = normalizeRemotePath(remotePath)
        val encodedPath = if (clean == "/") {
            "/"
        } else {
            clean.split('/')
                .filter { it.isNotEmpty() }
                .joinToString(separator = "/", prefix = "/") { seg -> Uri.encode(seg) } +
                if (trailingSlash) "/" else ""
        }
        return endpoint.origin + encodedPath
    }

    fun listDirectory(source: NetworkSourceEntity, remotePath: String): List<RemoteEntry> {
        val normalizedTarget = normalizeRemotePath(remotePath)
        val url = buildUrl(source, normalizedTarget, trailingSlash = true)
        val requestPathForAuth = URI(url).rawPath.ifEmpty { "/" }

        val first = executeWithAuth(
            source = source,
            method = "PROPFIND",
            url = url,
            requestUri = requestPathForAuth,
            configure = { builder ->
                builder
                    .header("Depth", "1")
                    .method("PROPFIND", PROPFIND_BODY.toRequestBody(XML_MEDIA_TYPE))
            },
        )
        first.use { resp ->
            if (!resp.isSuccessful && resp.code != 207) {
                throw IOException("WebDAV HTTP ${resp.code}: ${resp.message}")
            }
            val xml = resp.body?.string().orEmpty()
            return parsePropfindXml(xml, normalizedTarget)
        }
    }

    fun openStreamResponse(
        source: NetworkSourceEntity,
        remotePath: String,
        method: String = "GET",
        rangeHeader: String? = null,
    ): Response {
        val url = buildUrl(source, remotePath, trailingSlash = false)
        val requestUri = URI(url).rawPath.ifEmpty { "/" }
        return executeWithAuth(
            source = source,
            method = method,
            url = url,
            requestUri = requestUri,
            configure = { builder ->
                if (!rangeHeader.isNullOrBlank()) builder.header("Range", rangeHeader)
                when (method.uppercase(Locale.US)) {
                    "HEAD" -> builder.head()
                    else -> builder.get()
                }
            },
        )
    }

    private inline fun executeWithAuth(
        source: NetworkSourceEntity,
        method: String,
        url: String,
        requestUri: String,
        configure: (Request.Builder) -> Unit,
    ): Response {
        val client = HttpClients.get(source.ignoreSsl)
        val firstBuilder = Request.Builder().url(url)
        configure(firstBuilder)
        val useCredentials = !source.anonymous && source.username.isNotBlank()
        if (useCredentials) {
            firstBuilder.header("Authorization", Credentials.basic(source.username, source.password, Charsets.UTF_8))
        }
        val firstResponse = client.newCall(firstBuilder.build()).execute()
        if (firstResponse.code != 401 || !useCredentials) {
            return firstResponse
        }

        val digestChallenge = firstResponse.headers("WWW-Authenticate")
            .firstOrNull { it.trim().startsWith("Digest ", ignoreCase = true) }
            ?: return firstResponse
        firstResponse.close()

        val digestHeader = buildDigestHeader(
            challenge = digestChallenge,
            method = method,
            uri = requestUri,
            username = source.username,
            password = source.password,
        ) ?: throw IOException("WebDAV 401: 认证失败，请检查用户名与密码")

        val retryBuilder = Request.Builder().url(url)
        configure(retryBuilder)
        retryBuilder.header("Authorization", digestHeader)
        return client.newCall(retryBuilder.build()).execute()
    }

    private fun parsePropfindXml(xml: String, requestDir: String): List<RemoteEntry> {
        if (xml.isBlank()) return emptyList()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(xml))
        }
        val results = mutableListOf<RemoteEntry>()

        var inResponse = false
        var inPropStat = false
        var inProp = false
        var inResourceType = false

        var href: String? = null
        var displayName: String? = null
        var isCollection = false
        var size = -1L
        var contentType: String? = null
        var modifiedAt = 0L
        var statusOk = true

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.orEmpty().lowercase(Locale.US)
                    when (tag) {
                        "response" -> {
                            inResponse = true
                            href = null
                            displayName = null
                            isCollection = false
                            size = -1L
                            contentType = null
                            modifiedAt = 0L
                            statusOk = true
                        }
                        "propstat" -> inPropStat = true
                        "prop" -> inProp = true
                        "resourcetype" -> if (inProp) inResourceType = true
                        "collection" -> if (inResourceType) isCollection = true
                        "href" -> if (inResponse && !inPropStat) {
                            href = parser.nextText().trim()
                        }
                        "status" -> if (inPropStat) {
                            val text = parser.nextText()
                            statusOk = text.contains(" 200 ") || !text.contains(" 404 ")
                        }
                        "displayname" -> if (inProp) displayName = parser.nextText().trim()
                        "getcontentlength" -> if (inProp) size = parser.nextText().trim().toLongOrNull() ?: -1L
                        "getcontenttype" -> if (inProp) contentType = parser.nextText().trim()
                        "getlastmodified" -> if (inProp) modifiedAt = parseDavDate(parser.nextText().trim())
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.orEmpty().lowercase(Locale.US)
                    when (tag) {
                        "resourcetype" -> inResourceType = false
                        "prop" -> inProp = false
                        "propstat" -> inPropStat = false
                        "response" -> {
                            inResponse = false
                            val rawHref = href
                            if (statusOk && !rawHref.isNullOrBlank()) {
                                val parsedPath = extractNormalizedPath(rawHref)
                                if (parsedPath != requestDir) {
                                    val fallbackName = parsedPath.substringAfterLast('/').ifEmpty { parsedPath }
                                    val name = displayName?.takeIf { it.isNotBlank() && it != "." } ?: fallbackName
                                    if (name.isNotBlank() && !name.startsWith('.')) {
                                        val isDir = isCollection || rawHref.endsWith("/")
                                        results += RemoteEntry(
                                            path = parsedPath,
                                            name = name,
                                            isDirectory = isDir,
                                            sizeBytes = if (isDir) -1L else size,
                                            modifiedAt = modifiedAt,
                                            mimeType = contentType?.takeIf { it.isNotBlank() } ?: mimeForMediaName(name),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }

        return results.sortedWith(
            compareByDescending<RemoteEntry> { it.isDirectory }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )
    }

    private fun extractNormalizedPath(rawHref: String): String {
        val rawPath = runCatching {
            if (rawHref.startsWith("http://", ignoreCase = true) ||
                rawHref.startsWith("https://", ignoreCase = true)
            ) {
                URI(rawHref).rawPath
            } else {
                rawHref.substringBefore('?')
            }
        }.getOrDefault(rawHref)
        val decoded = runCatching { Uri.decode(rawPath) }.getOrDefault(rawPath)
        return normalizeRemotePath(decoded)
    }

    private fun parseDavDate(raw: String): Long {
        if (raw.isBlank()) return 0L
        val rfc1123 = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }
        return runCatching { rfc1123.parse(raw)?.time ?: 0L }.getOrDefault(0L)
    }

    private fun buildDigestHeader(
        challenge: String,
        method: String,
        uri: String,
        username: String,
        password: String,
    ): String? {
        val params = linkedMapOf<String, String>()
        val paramRegex = Regex("""(\w+)\s*=\s*(?:"([^"]*)"|([^,\s]+))""")
        paramRegex.findAll(challenge).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.US)
            val value = match.groupValues[2].ifEmpty { match.groupValues[3] }
            params[key] = value
        }
        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        val qop = params["qop"]?.split(',')?.map { it.trim() }?.firstOrNull { it == "auth" }
        val opaque = params["opaque"]
        val nc = "00000001"
        val cnonce = java.lang.Long.toHexString(System.nanoTime())

        val ha1 = md5Hex("$username:$realm:$password")
        val ha2 = md5Hex("$method:$uri")
        val responseDigest = if (qop != null) {
            md5Hex("$ha1:$nonce:$nc:$cnonce:$qop:$ha2")
        } else {
            md5Hex("$ha1:$nonce:$ha2")
        }

        return buildString {
            append("Digest username=\"").append(username).append("\", ")
            append("realm=\"").append(realm).append("\", ")
            append("nonce=\"").append(nonce).append("\", ")
            append("uri=\"").append(uri).append("\", ")
            append("response=\"").append(responseDigest).append("\"")
            if (qop != null) {
                append(", qop=").append(qop)
                append(", nc=").append(nc)
                append(", cnonce=\"").append(cnonce).append("\"")
            }
            if (!opaque.isNullOrBlank()) {
                append(", opaque=\"").append(opaque).append("\"")
            }
        }
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
