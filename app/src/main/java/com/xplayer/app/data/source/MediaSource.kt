package com.xplayer.app.data.source

/** 外挂字幕（同目录自动发现或手动导入） */
data class SidecarSubtitle(
    val path: String,
    val name: String,
    val mimeType: String,
)

/**
 * 播放源抽象层：播放页与引擎只依赖该接口，
 * V2 的 WebDAV / SMB / Emby 只需新增实现即可复用整套播控链路。
 */
sealed interface MediaSource {
    /** 用于播放记录的稳定主键 */
    val key: String
    val displayName: String
    val isLocal: Boolean
    val folderPath: String?
}

data class LocalFileSource(
    val path: String,
    override val displayName: String,
    val subtitles: List<SidecarSubtitle> = emptyList(),
    override val folderPath: String = "",
    val hasEmbeddedAss: Boolean = false,
) : MediaSource {
    override val key: String get() = path
    override val isLocal: Boolean get() = true
}

data class NetworkUrlSource(
    val url: String,
    override val displayName: String,
    val headers: Map<String, String> = emptyMap(),
    val persistentKey: String = url,
    val subtitles: List<SidecarSubtitle> = emptyList(),
    val hasAssSubtitle: Boolean = false,
    val thumbnailUrl: String? = null,
    val decryptionKey: String? = null,
    val extraAudioUrl: String? = null,
    val backupUrl: String? = null,
    val mimeTypeHint: String? = null,
    override val folderPath: String? = null,
) : MediaSource {
    override val key: String get() = persistentKey
    override val isLocal: Boolean get() = false
}

/**
 * 外部应用「打开方式」传入的 content:// 源（文件管理器、下载、云盘等）。
 *
 * 与 [LocalFileSource] 的区别：没有稳定可读的绝对路径，只能通过 ContentResolver 访问，
 * 因此 mpv 内核与目录连播不适用，播放记录也不落库（临时授权在重启后会失效）。
 */
data class ContentUriSource(
    val uri: String,
    override val displayName: String,
) : MediaSource {
    override val key: String get() = uri
    override val isLocal: Boolean get() = true
    override val folderPath: String? get() = null
}
