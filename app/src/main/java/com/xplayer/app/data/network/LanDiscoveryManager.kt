package com.xplayer.app.data.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import android.util.Xml
import com.xplayer.app.data.local.NetworkProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 局域网设备自动发现与 DLNA/UPnP 目录浏览：
 * - SSDP 组播扫描局域网 DLNA MediaServer（Windows 媒体流、NAS、路由器、Alist DLNA 等）；
 * - Android NsdManager (mDNS) 扫描 `_smb._tcp.` / `_webdav._tcp.` / `_ftp._tcp.` / `_sftp-ssh._tcp.` 主机；
 * - SOAP `ContentDirectory:Browse` 列出 DLNA 媒体容器与直链视频。
 */
internal object LanDiscoveryManager {

    private const val TAG = "LanDiscovery"
    private const val SSDP_ADDRESS = "239.255.255.250"
    private const val SSDP_PORT = 1900
    private val SOAP_TYPE = "text/xml; charset=utf-8".toMediaType()

    private val MDNS_SERVICE_PROTOCOLS = listOf(
        "_smb._tcp." to NetworkProtocol.SMB,
        "_webdav._tcp." to NetworkProtocol.WEBDAV,
        "_webdavs._tcp." to NetworkProtocol.WEBDAV,
        "_ftp._tcp." to NetworkProtocol.FTP,
        "_sftp-ssh._tcp." to NetworkProtocol.SFTP,
    )

    suspend fun discoverAll(context: Context): List<DiscoveredLanDevice> = withContext(Dispatchers.IO) {
        val found = ConcurrentHashMap<String, DiscoveredLanDevice>()
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = runCatching {
            wifi?.createMulticastLock("XPlayerLanScan")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val resolveExecutor = Executors.newSingleThreadExecutor()
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        try {
            if (nsdManager != null) {
                MDNS_SERVICE_PROTOCOLS.forEach { (serviceType, protocol) ->
                    val listener = object : NsdManager.DiscoveryListener {
                        override fun onDiscoveryStarted(regType: String?) = Unit
                        override fun onDiscoveryStopped(serviceType: String?) = Unit
                        override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
                        override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
                        override fun onServiceLost(serviceInfo: NsdServiceInfo?) = Unit

                        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                            resolveServiceCompat(nsdManager, serviceInfo, resolveExecutor) { resolved ->
                                val hostAddr = extractHostAddress(resolved) ?: return@resolveServiceCompat
                                val port = resolved.port.takeIf { it > 0 } ?: protocol.defaultPort
                                val useTls = serviceType == "_webdavs._tcp."
                                val label = if (useTls) "WebDAVS" else protocol.displayLabel
                                val key = "mdns:${protocol.name}:$hostAddr:$port"
                                found[key] = DiscoveredLanDevice(
                                    id = key,
                                    name = resolved.serviceName.ifBlank { hostAddr },
                                    host = hostAddr,
                                    port = port,
                                    protocol = protocol,
                                    protocolLabel = label,
                                    kind = LanDeviceKind.MDNS,
                                    subtitle = if (useTls) "https://$hostAddr:$port" else "$hostAddr:$port",
                                )
                            }
                        }
                    }
                    runCatching {
                        nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                        listeners += listener
                    }
                }
            }

            // 并行执行 SSDP 扫描 DLNA 媒体设备（总耗时约 2.2 秒）
            val ssdpLocations = runCatching { scanSsdpLocations() }.getOrDefault(emptyList())
            ssdpLocations.forEach { location ->
                runCatching { fetchDlnaDevice(location) }.getOrNull()?.let { device ->
                    found[device.id] = device
                }
            }

            delay(400)
        } finally {
            listeners.forEach { listener ->
                runCatching { nsdManager?.stopServiceDiscovery(listener) }
            }
            resolveExecutor.shutdown()
            runCatching { lock?.let { if (it.isHeld) it.release() } }
        }

        found.values.sortedWith(
            compareBy<DiscoveredLanDevice> { it.kind }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
        )
    }

    @Suppress("DEPRECATION")
    private fun resolveServiceCompat(
        nsdManager: NsdManager,
        serviceInfo: NsdServiceInfo,
        executor: java.util.concurrent.Executor,
        onResolved: (NsdServiceInfo) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                nsdManager.registerServiceInfoCallback(
                    serviceInfo,
                    executor,
                    object : NsdManager.ServiceInfoCallback {
                        override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                        override fun onServiceLost() = Unit
                        override fun onServiceInfoCallbackUnregistered() = Unit
                        override fun onServiceUpdated(updated: NsdServiceInfo) {
                            onResolved(updated)
                            runCatching { nsdManager.unregisterServiceInfoCallback(this) }
                        }
                    },
                )
            }
        } else {
            runCatching {
                nsdManager.resolveService(
                    serviceInfo,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo?, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            onResolved(resolved)
                        }
                    },
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractHostAddress(info: NsdServiceInfo): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses.firstOrNull { !it.isLoopbackAddress }?.hostAddress?.let { return cleanIp(it) }
        }
        return info.host?.hostAddress?.let { cleanIp(it) }
    }

    private fun cleanIp(raw: String): String = raw.substringBefore('%')

    private fun scanSsdpLocations(): List<String> {
        val searchPayload = (
            "M-SEARCH * HTTP/1.1\r\n" +
                "HOST: $SSDP_ADDRESS:$SSDP_PORT\r\n" +
                "MAN: \"ssdp:discover\"\r\n" +
                "MX: 2\r\n" +
                "ST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)

        val locations = LinkedHashSet<String>()
        DatagramSocket().use { socket ->
            socket.soTimeout = 600
            socket.broadcast = true
            val target = InetAddress.getByName(SSDP_ADDRESS)
            val packet = DatagramPacket(searchPayload, searchPayload.size, target, SSDP_PORT)
            socket.send(packet)

            val deadline = System.currentTimeMillis() + 2_000L
            val buffer = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val recv = DatagramPacket(buffer, buffer.size)
                    socket.receive(recv)
                    val msg = String(recv.data, 0, recv.length, Charsets.UTF_8)
                    val loc = msg.lineSequence()
                        .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                    if (!loc.isNullOrBlank()) locations += loc
                } catch (_: SocketTimeoutException) {
                    // 等待更多设备响应直至窗口结束
                }
            }
        }
        return locations.toList()
    }

    private fun fetchDlnaDevice(locationUrl: String): DiscoveredLanDevice? {
        val req = Request.Builder().url(locationUrl).get().build()
        val xml = HttpClients.standardClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        if (xml.isBlank()) return null

        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(xml))
        }
        var friendlyName: String? = null
        var currentServiceType: String? = null
        var currentControlUrl: String? = null
        var contentDirControlUrl: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.orEmpty().lowercase(Locale.US)) {
                        "friendlyname" -> if (friendlyName == null) friendlyName = parser.nextText().trim()
                        "service" -> {
                            currentServiceType = null
                            currentControlUrl = null
                        }
                        "servicetype" -> currentServiceType = parser.nextText().trim()
                        "controlurl" -> currentControlUrl = parser.nextText().trim()
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.orEmpty().equals("service", ignoreCase = true)) {
                        if (currentServiceType?.contains("ContentDirectory", ignoreCase = true) == true &&
                            !currentControlUrl.isNullOrBlank()
                        ) {
                            contentDirControlUrl = currentControlUrl
                        }
                    }
                }
            }
            event = parser.next()
        }
        val control = contentDirControlUrl ?: return null
        val fullControlUrl = runCatching { URL(URL(locationUrl), control).toString() }.getOrNull() ?: return null
        val host = runCatching { URL(locationUrl).host }.getOrDefault("")
        val port = runCatching { URL(locationUrl).port }.getOrDefault(0)
        return DiscoveredLanDevice(
            id = "dlna:$fullControlUrl",
            name = friendlyName?.ifBlank { null } ?: host.ifBlank { "DLNA Server" },
            host = host,
            port = port,
            protocol = null,
            protocolLabel = "DLNA",
            kind = LanDeviceKind.DLNA,
            locationUrl = fullControlUrl,
            subtitle = host,
        )
    }

    fun browseDlna(controlUrl: String, objectId: String = "0"): List<RemoteEntry> {
        val escapedObj = escapeXml(objectId)
        val soap = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
      <ObjectID>$escapedObj</ObjectID>
      <BrowseFlag>BrowseDirectChildren</BrowseFlag>
      <Filter>*</Filter>
      <StartingIndex>0</StartingIndex>
      <RequestedCount>500</RequestedCount>
      <SortCriteria></SortCriteria>
    </u:Browse>
  </s:Body>
</s:Envelope>"""

        val request = Request.Builder()
            .url(controlUrl)
            .header("SOAPACTION", "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"")
            .post(soap.toRequestBody(SOAP_TYPE))
            .build()

        val soapXml = HttpClients.standardClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("DLNA 目录读取失败 (HTTP ${resp.code})")
            resp.body?.string().orEmpty()
        }
        val didl = extractSoapResult(soapXml) ?: return emptyList()
        return parseDidl(didl)
    }

    private fun extractSoapResult(soapXml: String): String? {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(soapXml))
        }
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG &&
                parser.name.orEmpty().equals("Result", ignoreCase = true)
            ) {
                return parser.nextText()
            }
            event = parser.next()
        }
        return null
    }

    private fun parseDidl(didlXml: String): List<RemoteEntry> {
        if (didlXml.isBlank()) return emptyList()
        val entries = mutableListOf<RemoteEntry>()
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(StringReader(didlXml))
        }

        var inContainer = false
        var inItem = false
        var currentId = ""
        var title = ""
        var albumArt: String? = null
        var resUrl: String? = null
        var resSize = -1L
        var durationMs = 0L
        var isVideoRes = false

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name.orEmpty().lowercase(Locale.US)) {
                        "container" -> {
                            inContainer = true
                            currentId = parser.getAttributeValue(null, "id").orEmpty()
                            title = ""
                        }
                        "item" -> {
                            inItem = true
                            currentId = parser.getAttributeValue(null, "id").orEmpty()
                            title = ""
                            albumArt = null
                            resUrl = null
                            resSize = -1L
                            durationMs = 0L
                            isVideoRes = false
                        }
                        "title" -> if (inContainer || inItem) title = parser.nextText().trim()
                        "albumarturi" -> if (inItem) albumArt = parser.nextText().trim()
                        "res" -> if (inItem) {
                            val proto = parser.getAttributeValue(null, "protocolInfo").orEmpty()
                            val sizeAttr = parser.getAttributeValue(null, "size")?.toLongOrNull() ?: -1L
                            val durAttr = parseDlnaDuration(parser.getAttributeValue(null, "duration"))
                            val candidateUrl = parser.nextText().trim()
                            val looksLikeVideo = proto.contains(":video", ignoreCase = true) ||
                                !proto.contains(":image", ignoreCase = true)
                            if (candidateUrl.isNotBlank() && (resUrl == null || (looksLikeVideo && !isVideoRes))) {
                                resUrl = candidateUrl
                                resSize = sizeAttr
                                durationMs = durAttr
                                isVideoRes = looksLikeVideo
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name.orEmpty().lowercase(Locale.US)) {
                        "container" -> {
                            if (currentId.isNotBlank()) {
                                entries += RemoteEntry(
                                    path = currentId,
                                    name = title.ifBlank { currentId },
                                    isDirectory = true,
                                )
                            }
                            inContainer = false
                        }
                        "item" -> {
                            val url = resUrl
                            if (!url.isNullOrBlank()) {
                                val resolvedName = title.ifBlank {
                                    url.substringAfterLast('/').substringBefore('?')
                                }
                                entries += RemoteEntry(
                                    path = url,
                                    name = resolvedName,
                                    isDirectory = false,
                                    sizeBytes = resSize,
                                    isVideo = true,
                                    isSubtitle = false,
                                    thumbnailUrl = albumArt,
                                    directUrl = url,
                                    durationMs = durationMs,
                                )
                            }
                            inItem = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return entries.sortedByDescending { it.isDirectory }
    }

    private fun parseDlnaDuration(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val parts = raw.trim().substringBefore('.').split(':')
        if (parts.size != 3) return 0L
        val h = parts[0].toLongOrNull() ?: return 0L
        val m = parts[1].toLongOrNull() ?: return 0L
        val s = parts[2].toLongOrNull() ?: return 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L
    }

    private fun escapeXml(input: String): String = buildString(input.length) {
        input.forEach { ch ->
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }
}
