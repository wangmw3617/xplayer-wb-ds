package com.xplayer.app.data.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import com.xplayer.app.data.local.NetworkSourceEntity
import java.io.Closeable
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

internal object SmbClientAdapter {

    private val client: SMBClient by lazy {
        val config = SmbConfig.builder()
            .withSecurityProvider(BCSecurityProvider())
            .withTimeout(15, TimeUnit.SECONDS)
            .withSoTimeout(25, TimeUnit.SECONDS)
            .withMultiProtocolNegotiate(true)
            .build()
        SMBClient(config)
    }

    private val DIRECTORY_MASK = FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value
    private val HIDDEN_SYSTEM_MASK =
        FileAttributes.FILE_ATTRIBUTE_HIDDEN.value or FileAttributes.FILE_ATTRIBUTE_SYSTEM.value

    class RemoteSmbHandle(
        private val connection: Connection,
        private val session: Session,
        private val share: DiskShare,
        private val smbFile: SmbFile,
        val fileSize: Long,
    ) : Closeable {
        fun readAt(buffer: ByteArray, fileOffset: Long, length: Int): Int {
            return smbFile.read(buffer, fileOffset, 0, length)
        }

        override fun close() {
            runCatching { smbFile.close() }
            runCatching { share.close() }
            runCatching { session.close() }
            runCatching { connection.close() }
        }
    }

    fun listDirectory(source: NetworkSourceEntity, remotePath: String): List<RemoteEntry> {
        val shareName = source.shareName.trim()
        if (shareName.isEmpty()) {
            throw IOException("请在 SMB 设置中填写共享文件夹名称（如 Movies、Public）")
        }
        val cleanHost = source.host.trim()
        val port = source.effectivePort()
        val connection = client.connect(cleanHost, port)
        return try {
            val session = connection.authenticate(authFor(source))
            session.use { sess ->
                val share = sess.connectShare(shareName) as? DiskShare
                    ?: throw IOException("「$shareName」不是有效的 SMB 磁盘共享目录")
                share.use { diskShare ->
                    val smbDir = toSmbRelativePath(remotePath)
                    val parentNorm = normalizeRemotePath(remotePath)
                    diskShare.list(smbDir)
                        .asSequence()
                        .filter { info ->
                            val name = info.fileName
                            name != "." &&
                                name != ".." &&
                                !name.startsWith('.') &&
                                (info.fileAttributes and HIDDEN_SYSTEM_MASK) == 0L
                        }
                        .map { info ->
                            val isDir = (info.fileAttributes and DIRECTORY_MASK) != 0L
                            val entryPath = if (parentNorm == "/") {
                                "/${info.fileName}"
                            } else {
                                "$parentNorm/${info.fileName}"
                            }
                            RemoteEntry(
                                path = entryPath,
                                name = info.fileName,
                                isDirectory = isDir,
                                sizeBytes = if (isDir) -1L else info.endOfFile,
                                modifiedAt = info.changeTime.toEpochMillis(),
                            )
                        }
                        .sortedWith(
                            compareByDescending<RemoteEntry> { it.isDirectory }
                                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                        )
                        .toList()
                }
            }
        } finally {
            runCatching { connection.close() }
        }
    }

    fun openFileHandle(source: NetworkSourceEntity, remotePath: String): RemoteSmbHandle {
        val shareName = source.shareName.trim()
        if (shareName.isEmpty()) {
            throw IOException("缺少 SMB 共享名")
        }
        val cleanHost = source.host.trim()
        val port = source.effectivePort()
        val connection = client.connect(cleanHost, port)
        try {
            val session = connection.authenticate(authFor(source))
            val share = session.connectShare(shareName) as? DiskShare
                ?: throw IOException("无法打开 SMB 共享「$shareName」")
            val smbFilePath = toSmbRelativePath(remotePath)
            val smbFile = share.openFile(
                smbFilePath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                EnumSet.of(SMB2ShareAccess.FILE_SHARE_READ, SMB2ShareAccess.FILE_SHARE_WRITE),
                SMB2CreateDisposition.FILE_OPEN,
                null,
            )
            val fileSize = runCatching { smbFile.fileInformation.standardInformation.endOfFile }.getOrDefault(-1L)
            return RemoteSmbHandle(connection, session, share, smbFile, fileSize)
        } catch (t: Throwable) {
            runCatching { connection.close() }
            throw t
        }
    }

    private fun authFor(source: NetworkSourceEntity): AuthenticationContext =
        if (source.anonymous || source.username.isBlank()) {
            AuthenticationContext.anonymous()
        } else {
            AuthenticationContext(
                source.username.trim(),
                source.password.toCharArray(),
                source.domain.trim().ifEmpty { null },
            )
        }

    private fun toSmbRelativePath(remotePath: String): String {
        val norm = normalizeRemotePath(remotePath).trimStart('/')
        return norm.replace('/', '\\')
    }
}
