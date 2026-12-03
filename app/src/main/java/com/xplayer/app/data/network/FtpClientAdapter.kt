package com.xplayer.app.data.network

import android.annotation.SuppressLint
import com.xplayer.app.data.local.NetworkSourceEntity
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

internal object FtpClientAdapter {

    @SuppressLint("CustomX509TrustManager")
    private val trustAllManagers = arrayOf<TrustManager>(
        object : X509TrustManager {
            @SuppressLint("TrustAllX509TrustManager")
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            @SuppressLint("TrustAllX509TrustManager")
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        },
    )

    private val insecureSslContext: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply { init(null, trustAllManagers, SecureRandom()) }
    }

    class RemoteFtpStream(
        private val client: FTPClient,
        val inputStream: InputStream,
        val fileSize: Long,
    ) : Closeable {
        override fun close() {
            runCatching { inputStream.close() }
            runCatching { if (client.isConnected) client.disconnect() }
        }
    }

    fun listDirectory(source: NetworkSourceEntity, remotePath: String): List<RemoteEntry> {
        val client = connectAndLogin(source)
        return try {
            val dir = normalizeRemotePath(remotePath)
            val parentPrefix = if (dir == "/") "" else dir
            client.listFiles(dir)
                .asSequence()
                .filter { file ->
                    val name = file.name.orEmpty()
                    name.isNotBlank() && name != "." && name != ".." && !name.startsWith('.')
                }
                .map { file ->
                    val name = file.name
                    val isDir = file.isDirectory
                    RemoteEntry(
                        path = "$parentPrefix/$name",
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) -1L else file.size,
                        modifiedAt = file.timestamp?.timeInMillis ?: 0L,
                    )
                }
                .sortedWith(
                    compareByDescending<RemoteEntry> { it.isDirectory }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                )
                .toList()
        } finally {
            disconnectQuietly(client)
        }
    }

    fun queryFileSize(source: NetworkSourceEntity, remotePath: String): Long {
        val client = connectAndLogin(source)
        return try {
            val norm = normalizeRemotePath(remotePath)
            val sizeReply = runCatching { client.getSize(norm)?.toLongOrNull() }.getOrNull()
            if (sizeReply != null && sizeReply >= 0L) {
                sizeReply
            } else {
                val files = client.listFiles(norm)
                files.firstOrNull { !it.isDirectory }?.size ?: -1L
            }
        } finally {
            disconnectQuietly(client)
        }
    }

    fun openStream(
        source: NetworkSourceEntity,
        remotePath: String,
        offsetBytes: Long,
        knownSize: Long,
    ): RemoteFtpStream {
        val client = connectAndLogin(source)
        try {
            val norm = normalizeRemotePath(remotePath)
            val size = if (knownSize > 0L) {
                knownSize
            } else {
                runCatching { client.getSize(norm)?.toLongOrNull() }.getOrNull() ?: -1L
            }
            if (offsetBytes > 0L) {
                client.restartOffset = offsetBytes
            }
            val stream = client.retrieveFileStream(norm)
                ?: throw IOException("FTP 打开文件失败 (${client.replyCode}): ${client.replyString?.trim()}")
            return RemoteFtpStream(client = client, inputStream = stream, fileSize = size)
        } catch (t: Throwable) {
            disconnectQuietly(client)
            throw t
        }
    }

    private fun connectAndLogin(source: NetworkSourceEntity): FTPClient {
        val client: FTPClient = if (source.useTls) {
            if (source.ignoreSsl) {
                FTPSClient("TLS", false, insecureSslContext).apply {
                    trustManager = trustAllManagers[0] as X509TrustManager
                }
            } else {
                FTPSClient(false)
            }
        } else {
            FTPClient()
        }

        client.controlEncoding = source.encoding.ifBlank { "UTF-8" }
        client.connectTimeout = 12_000
        client.defaultTimeout = 20_000
        client.connect(source.host.trim(), source.effectivePort())
        if (!FTPReply.isPositiveCompletion(client.replyCode)) {
            val reply = client.replyString?.trim()
            disconnectQuietly(client)
            throw IOException("FTP 连接被拒绝: $reply")
        }
        client.soTimeout = 25_000

        val user = if (source.anonymous || source.username.isBlank()) "anonymous" else source.username.trim()
        val pass = if (source.anonymous || source.username.isBlank()) "anonymous@" else source.password
        if (!client.login(user, pass)) {
            val reply = client.replyString?.trim()
            disconnectQuietly(client)
            throw IOException("FTP 登录失败: $reply")
        }
        if (source.useTls && client is FTPSClient) {
            runCatching {
                client.execPBSZ(0)
                client.execPROT("P")
            }
        }
        client.setFileType(FTP.BINARY_FILE_TYPE)
        if (source.passiveMode) {
            client.enterLocalPassiveMode()
        } else {
            client.enterLocalActiveMode()
        }
        return client
    }

    private fun disconnectQuietly(client: FTPClient) {
        runCatching {
            if (client.isConnected) {
                client.logout()
                client.disconnect()
            }
        }
    }
}
