package com.xplayer.app.data.network

import android.net.Uri
import android.util.Log
import com.xplayer.app.data.local.NetworkProtocol
import com.xplayer.app.data.local.NetworkSourceEntity
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 进程内回环 HTTP/1.1 Range 流式代理服务器（绑定 127.0.0.1 随机端口）：
 * 让 Media3 与 libmpv 无需各自实现 SMB/FTP/SFTP/自签名 WebDAV，即可直接获得
 * 全格式硬解直通、任意进度拖拽（HTTP 206 Range）与内核热切换能力。
 */
class NetworkStreamProxy {

    data class StreamTarget(
        val source: NetworkSourceEntity,
        val remotePath: String,
        val fileName: String,
        val knownSize: Long,
        val directUrl: String? = null,
    )

    private val targets = ConcurrentHashMap<String, StreamTarget>()
    private val keyToToken = ConcurrentHashMap<String, String>()
    private val workerPool: ExecutorService = Executors.newCachedThreadPool { r ->
        Thread(r, "xplayer-net-proxy-worker").apply { isDaemon = true }
    }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var boundPort: Int = 0

    @Synchronized
    private fun ensureStarted(): Int {
        val current = serverSocket
        if (current != null && !current.isClosed && boundPort > 0) {
            return boundPort
        }
        val loopback = InetAddress.getByName("127.0.0.1")
        val socket = ServerSocket(0, 32, loopback)
        serverSocket = socket
        boundPort = socket.localPort
        val thread = Thread({
            while (!socket.isClosed) {
                try {
                    val client = socket.accept()
                    workerPool.execute { handleClient(client) }
                } catch (_: IOException) {
                    if (!socket.isClosed) {
                        Log.w(TAG, "proxy accept loop interrupted")
                    }
                    break
                }
            }
        }, "xplayer-net-proxy-accept").apply { isDaemon = true }
        acceptThread = thread
        thread.start()
        return boundPort
    }

    fun register(
        source: NetworkSourceEntity,
        remotePath: String,
        fileName: String,
        knownSize: Long = -1L,
        directUrl: String? = null,
    ): String {
        val port = ensureStarted()
        val dedupKey = "${source.id}|$remotePath|${directUrl.orEmpty()}"
        val token = keyToToken.getOrPut(dedupKey) { UUID.randomUUID().toString().replace("-", "") }
        targets[token] = StreamTarget(
            source = source,
            remotePath = remotePath,
            fileName = fileName,
            knownSize = knownSize,
            directUrl = directUrl,
        )
        // 控制映射规模防止长期堆积，保留最近注册条目
        if (targets.size > MAX_TARGETS) {
            targets.keys.take(targets.size - MAX_TARGETS).forEach { old -> targets.remove(old) }
        }
        val safeName = Uri.encode(fileName.ifBlank { "media.mkv" })
        return "http://127.0.0.1:$port/s/$token/$safeName"
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            runCatching { client.soTimeout = 30_000 }
            val input = BufferedInputStream(client.getInputStream(), 8192)
            val output = BufferedOutputStream(client.getOutputStream(), 64 * 1024)

            val requestHeaders = readHttpHeaders(input) ?: return
            val requestLine = requestHeaders.firstOrNull() ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                sendSimpleStatus(output, 400, "Bad Request")
                return
            }
            val method = parts[0].uppercase(Locale.US)
            if (method != "GET" && method != "HEAD") {
                sendSimpleStatus(output, 405, "Method Not Allowed")
                return
            }

            val rawTarget = parts[1]
            val segments = rawTarget.substringBefore('?').trimStart('/').split('/')
            val token = if (segments.size >= 2 && segments[0] == "s") segments[1] else null
            val target = token?.let { targets[it] }
            if (target == null) {
                sendSimpleStatus(output, 404, "Not Found")
                return
            }

            val rangeHeader = requestHeaders
                .drop(1)
                .firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()

            try {
                when (target.source.protocol) {
                    NetworkProtocol.SMB -> serveSmb(target, method, rangeHeader, output)
                    NetworkProtocol.WEBDAV,
                    NetworkProtocol.EMBY,
                    NetworkProtocol.JELLYFIN,
                    NetworkProtocol.M3U,
                    -> serveHttpUpstream(target, method, rangeHeader, output)
                    NetworkProtocol.FTP -> serveFtp(target, method, rangeHeader, output)
                    NetworkProtocol.SFTP -> serveSftp(target, method, rangeHeader, output)
                }
            } catch (e: IOException) {
                // 播放器 seek 时主动断开 Socket 属于正常行为，无需打印错误堆栈
                if (!isExpectedDisconnect(e)) {
                    Log.w(TAG, "proxy stream I/O (${target.fileName}): ${e.message}")
                }
            } catch (t: Throwable) {
                Log.w(TAG, "proxy stream failed (${target.fileName}): ${t.message}")
                runCatching { sendSimpleStatus(output, 502, "Bad Gateway") }
            }
        }
    }

    private fun serveSmb(
        target: StreamTarget,
        method: String,
        rangeHeader: String?,
        output: OutputStream,
    ) {
        SmbClientAdapter.openFileHandle(target.source, target.remotePath).use { handle ->
            val totalSize = if (handle.fileSize > 0L) handle.fileSize else target.knownSize
            val resolved = resolveRange(rangeHeader, totalSize)
            if (resolved == null) {
                send416(output, totalSize)
                return
            }
            writeMediaHeaders(
                output = output,
                status = resolved.status,
                mime = mimeForMediaName(target.fileName),
                start = resolved.start,
                end = resolved.end,
                totalSize = totalSize,
            )
            if (method == "HEAD") return

            val buf = ByteArray(STREAM_BUFFER_SIZE)
            var offset = resolved.start
            val limitEnd = resolved.end
            while (limitEnd < 0L || offset <= limitEnd) {
                val want = if (limitEnd >= 0L) {
                    minOf(buf.size.toLong(), limitEnd - offset + 1L).toInt()
                } else {
                    buf.size
                }
                if (want <= 0) break
                val read = handle.readAt(buf, offset, want)
                if (read <= 0) break
                output.write(buf, 0, read)
                offset += read
            }
            output.flush()
        }
    }

    private fun serveFtp(
        target: StreamTarget,
        method: String,
        rangeHeader: String?,
        output: OutputStream,
    ) {
        val totalSize = if (target.knownSize > 0L) {
            target.knownSize
        } else {
            FtpClientAdapter.queryFileSize(target.source, target.remotePath)
        }
        val resolved = resolveRange(rangeHeader, totalSize)
        if (resolved == null) {
            send416(output, totalSize)
            return
        }
        writeMediaHeaders(
            output = output,
            status = resolved.status,
            mime = mimeForMediaName(target.fileName),
            start = resolved.start,
            end = resolved.end,
            totalSize = totalSize,
        )
        if (method == "HEAD") return

        FtpClientAdapter.openStream(target.source, target.remotePath, resolved.start, totalSize).use { ftpStream ->
            copyBounded(ftpStream.inputStream, output, resolved.length)
        }
    }

    private fun serveSftp(
        target: StreamTarget,
        method: String,
        rangeHeader: String?,
        output: OutputStream,
    ) {
        val totalSize = if (target.knownSize > 0L) {
            target.knownSize
        } else {
            SftpClientAdapter.queryFileSize(target.source, target.remotePath)
        }
        val resolved = resolveRange(rangeHeader, totalSize)
        if (resolved == null) {
            send416(output, totalSize)
            return
        }
        writeMediaHeaders(
            output = output,
            status = resolved.status,
            mime = mimeForMediaName(target.fileName),
            start = resolved.start,
            end = resolved.end,
            totalSize = totalSize,
        )
        if (method == "HEAD") return

        SftpClientAdapter.openStream(target.source, target.remotePath, resolved.start, totalSize).use { sftpStream ->
            copyBounded(sftpStream.inputStream, output, resolved.length)
        }
    }

    private fun serveHttpUpstream(
        target: StreamTarget,
        method: String,
        rangeHeader: String?,
        output: OutputStream,
    ) {
        val upstreamResp = if (target.directUrl != null) {
            val req = okhttp3.Request.Builder().url(target.directUrl).apply {
                if (!rangeHeader.isNullOrBlank()) header("Range", rangeHeader)
                if (method == "HEAD") head() else get()
            }.build()
            HttpClients.get(target.source.ignoreSsl).newCall(req).execute()
        } else {
            WebDavClient.openStreamResponse(
                source = target.source,
                remotePath = target.remotePath,
                method = method,
                rangeHeader = rangeHeader,
            )
        }

        upstreamResp.use { resp ->
            val headerBlock = buildString {
                append("HTTP/1.1 ").append(resp.code).append(' ')
                    .append(resp.message.ifBlank { "OK" }).append("\r\n")
                val cType = resp.header("Content-Type") ?: mimeForMediaName(target.fileName)
                append("Content-Type: ").append(cType).append("\r\n")
                resp.header("Content-Length")?.let { append("Content-Length: ").append(it).append("\r\n") }
                resp.header("Content-Range")?.let { append("Content-Range: ").append(it).append("\r\n") }
                append("Accept-Ranges: ").append(resp.header("Accept-Ranges") ?: "bytes").append("\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(headerBlock.toByteArray(Charsets.ISO_8859_1))
            output.flush()
            if (method == "HEAD" || !resp.isSuccessful && resp.code != 206) return

            val bodyStream = resp.body?.byteStream() ?: return
            copyBounded(bodyStream, output, maxBytes = -1L)
        }
    }

    private data class ResolvedRange(
        val status: Int,
        val start: Long,
        val end: Long,
        val length: Long,
    )

    private fun resolveRange(rangeHeader: String?, totalSize: Long): ResolvedRange? {
        if (rangeHeader.isNullOrBlank()) {
            return ResolvedRange(
                status = 200,
                start = 0L,
                end = if (totalSize > 0L) totalSize - 1L else -1L,
                length = totalSize,
            )
        }
        val clean = rangeHeader.trim().removePrefix("bytes=").substringBefore(',').trim()
        val dash = clean.indexOf('-')
        if (dash < 0) {
            return ResolvedRange(200, 0L, if (totalSize > 0L) totalSize - 1L else -1L, totalSize)
        }
        val startStr = clean.substring(0, dash).trim()
        val endStr = clean.substring(dash + 1).trim()

        val start: Long
        val end: Long
        if (startStr.isEmpty()) {
            val suffix = endStr.toLongOrNull() ?: return null
            if (totalSize <= 0L) return null
            start = (totalSize - suffix).coerceAtLeast(0L)
            end = totalSize - 1L
        } else {
            start = startStr.toLongOrNull()?.coerceAtLeast(0L) ?: return null
            end = when {
                endStr.isEmpty() -> if (totalSize > 0L) totalSize - 1L else -1L
                else -> {
                    val requestedEnd = endStr.toLongOrNull() ?: return null
                    if (totalSize > 0L) minOf(requestedEnd, totalSize - 1L) else requestedEnd
                }
            }
        }
        if (totalSize > 0L && (start >= totalSize || (end in 0 until start))) {
            return null
        }
        val length = if (end >= start) end - start + 1L else -1L
        return ResolvedRange(status = 206, start = start, end = end, length = length)
    }

    private fun writeMediaHeaders(
        output: OutputStream,
        status: Int,
        mime: String,
        start: Long,
        end: Long,
        totalSize: Long,
    ) {
        val statusText = if (status == 206) "Partial Content" else "OK"
        val headers = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(statusText).append("\r\n")
            append("Content-Type: ").append(mime).append("\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (status == 206 && totalSize > 0L && end >= start) {
                append("Content-Range: bytes ").append(start).append('-').append(end).append('/').append(totalSize).append("\r\n")
                append("Content-Length: ").append(end - start + 1L).append("\r\n")
            } else if (totalSize > 0L) {
                append("Content-Length: ").append(totalSize).append("\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun send416(output: OutputStream, totalSize: Long) {
        val body = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
            (if (totalSize > 0L) "Content-Range: bytes */$totalSize\r\n" else "") +
            "Connection: close\r\n\r\n"
        output.write(body.toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun sendSimpleStatus(output: OutputStream, code: Int, text: String) {
        val msg = "HTTP/1.1 $code $text\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(msg.toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun copyBounded(input: InputStream, output: OutputStream, maxBytes: Long) {
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var remaining = maxBytes
        while (maxBytes < 0L || remaining > 0L) {
            val toRead = if (maxBytes < 0L) buffer.size else minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            output.write(buffer, 0, read)
            if (maxBytes >= 0L) remaining -= read
        }
        output.flush()
    }

    private fun readHttpHeaders(input: BufferedInputStream): List<String>? {
        val lines = mutableListOf<String>()
        val lineBuf = ByteArrayOutputStream(256)
        while (true) {
            lineBuf.reset()
            var prevCr = false
            while (true) {
                val b = input.read()
                if (b == -1) return if (lines.isEmpty()) null else lines
                if (b == '\n'.code) break
                if (b != '\r'.code) {
                    if (prevCr) lineBuf.write('\r'.code)
                    lineBuf.write(b)
                    prevCr = false
                } else {
                    prevCr = true
                }
                if (lineBuf.size() > 16 * 1024) return null
            }
            val line = lineBuf.toString(Charsets.ISO_8859_1.name())
            if (line.isEmpty()) break
            lines += line
            if (lines.size > 64) break
        }
        return lines.takeIf { it.isNotEmpty() }
    }

    private fun isExpectedDisconnect(e: IOException): Boolean {
        val msg = e.message.orEmpty().lowercase(Locale.US)
        return "broken pipe" in msg || "connection reset" in msg || "socket closed" in msg || "epipe" in msg
    }

    companion object {
        private const val TAG = "NetworkStreamProxy"
        private const val STREAM_BUFFER_SIZE = 64 * 1024
        private const val MAX_TARGETS = 128
    }
}
