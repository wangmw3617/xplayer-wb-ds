package com.xplayer.app.data.network

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.xplayer.app.data.local.NetworkSourceEntity
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.util.Properties

internal object SftpClientAdapter {

    class RemoteSftpStream(
        private val session: Session,
        private val channel: ChannelSftp,
        val inputStream: InputStream,
        val fileSize: Long,
    ) : Closeable {
        override fun close() {
            runCatching { inputStream.close() }
            runCatching { if (channel.isConnected) channel.disconnect() }
            runCatching { if (session.isConnected) session.disconnect() }
        }
    }

    fun listDirectory(source: NetworkSourceEntity, remotePath: String): List<RemoteEntry> {
        val (session, channel) = openSession(source)
        return try {
            val target = normalizeRemotePath(remotePath)
            val parentPrefix = if (target == "/") "" else target
            @Suppress("UNCHECKED_CAST")
            val entries = channel.ls(target) as? Collection<ChannelSftp.LsEntry> ?: emptyList()
            entries.asSequence()
                .filter { entry ->
                    val name = entry.filename
                    name != "." && name != ".." && !name.startsWith('.')
                }
                .mapNotNull { entry ->
                    val name = entry.filename
                    val entryPath = "$parentPrefix/$name"
                    val attrs = if (entry.attrs.isLink) {
                        runCatching { channel.stat(entryPath) }.getOrNull() ?: entry.attrs
                    } else {
                        entry.attrs
                    }
                    val isDir = attrs.isDir
                    RemoteEntry(
                        path = entryPath,
                        name = name,
                        isDirectory = isDir,
                        sizeBytes = if (isDir) -1L else attrs.size,
                        modifiedAt = attrs.mTime.toLong() * 1000L,
                    )
                }
                .sortedWith(
                    compareByDescending<RemoteEntry> { it.isDirectory }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                )
                .toList()
        } finally {
            runCatching { if (channel.isConnected) channel.disconnect() }
            runCatching { if (session.isConnected) session.disconnect() }
        }
    }

    fun queryFileSize(source: NetworkSourceEntity, remotePath: String): Long {
        val (session, channel) = openSession(source)
        return try {
            val attrs = channel.stat(normalizeRemotePath(remotePath))
            attrs.size
        } finally {
            runCatching { if (channel.isConnected) channel.disconnect() }
            runCatching { if (session.isConnected) session.disconnect() }
        }
    }

    fun openStream(
        source: NetworkSourceEntity,
        remotePath: String,
        offsetBytes: Long,
        knownSize: Long,
    ): RemoteSftpStream {
        val (session, channel) = openSession(source)
        return try {
            val norm = normalizeRemotePath(remotePath)
            val size = if (knownSize > 0L) knownSize else runCatching { channel.stat(norm).size }.getOrDefault(-1L)
            val input = channel.get(norm, null, offsetBytes.coerceAtLeast(0L))
                ?: throw IOException("SFTP 打开文件流失败")
            RemoteSftpStream(session, channel, input, size)
        } catch (t: Throwable) {
            runCatching { if (channel.isConnected) channel.disconnect() }
            runCatching { if (session.isConnected) session.disconnect() }
            throw t
        }
    }

    private fun openSession(source: NetworkSourceEntity): Pair<Session, ChannelSftp> {
        val jsch = JSch()
        val privateKey = extractPrivateKey(source.extraJson)
        if (!privateKey.isNullOrBlank()) {
            val passphrase = source.password.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
            jsch.addIdentity("xplayer-key", privateKey.toByteArray(Charsets.UTF_8), null, passphrase)
        }
        val session = jsch.getSession(source.username.trim(), source.host.trim(), source.effectivePort())
        if (privateKey.isNullOrBlank()) {
            session.setPassword(source.password)
        }
        val config = Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("PreferredAuthentications", "publickey,password,keyboard-interactive")
        }
        session.setConfig(config)
        session.connect(12_000)

        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(12_000)
        return session to channel
    }

    fun encodeExtraKey(privateKeyPem: String?): String? {
        val trimmed = privateKeyPem?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return JSONObject().put("privateKey", trimmed).toString()
    }

    fun extractPrivateKey(extraJson: String?): String? {
        if (extraJson.isNullOrBlank()) return null
        return runCatching { JSONObject(extraJson).optString("privateKey").takeIf { it.isNotBlank() } }.getOrNull()
    }
}
