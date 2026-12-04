package com.xplayer.app

import android.app.Application
import com.xplayer.app.data.datastore.SettingsRepository
import com.xplayer.app.data.hongguo.HongguoRepository
import com.xplayer.app.data.local.XPlayerDatabase
import com.xplayer.app.data.network.NetworkSourceRepository
import com.xplayer.app.data.network.NetworkStreamProxy
import com.xplayer.app.data.repository.FolderRepository
import com.xplayer.app.data.repository.PlaybackRepository
import com.xplayer.app.data.repository.ShaderRepository
import com.xplayer.app.data.repository.StreamRepository
import com.xplayer.app.data.repository.VideoRepository
import com.xplayer.app.data.scanner.MediaScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

class XPlayerApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        installBouncyCastleProvider()
        container = AppContainer(this)
    }

    /**
     * 替换 Android 裁剪版内置 BC 提供程序（保持在 Conscrypt/OpenSSL 之后），
     * 保证 smbj 的 SMB2/SMB3 NTLM (MD4) 与 AES-CCM/GCM 认证与加密正常可用。
     */
    private fun installBouncyCastleProvider() {
        runCatching {
            val providerName = BouncyCastleProvider.PROVIDER_NAME
            val existingIdx = Security.getProviders().indexOfFirst { it.name == providerName }
            Security.removeProvider(providerName)
            val fullProvider = BouncyCastleProvider()
            if (existingIdx >= 0) {
                Security.insertProviderAt(fullProvider, existingIdx + 1)
            } else {
                Security.addProvider(fullProvider)
            }
        }
    }
}

/**
 * 极简手工依赖容器：单 app 模块下比 Hilt 更轻，且不会给 CI 引入注解处理器风险。
 */
class AppContainer(private val app: Application) {

    val application: Application get() = app

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: XPlayerDatabase by lazy { XPlayerDatabase.get(app) }

    val settingsRepository: SettingsRepository by lazy { SettingsRepository(app) }

    val videoRepository: VideoRepository by lazy { VideoRepository(app, database) }

    val playbackRepository: PlaybackRepository by lazy { PlaybackRepository(database.playbackHistoryDao()) }

    val folderRepository: FolderRepository by lazy { FolderRepository(database.folderBlacklistDao()) }

    val streamRepository: StreamRepository by lazy { StreamRepository(database.streamUrlDao()) }

    val shaderRepository: ShaderRepository by lazy { ShaderRepository(app, database.mpvShaderDao()) }

    val networkStreamProxy: NetworkStreamProxy by lazy { NetworkStreamProxy() }

    val networkSourceRepository: NetworkSourceRepository by lazy {
        NetworkSourceRepository(app, database.networkSourceDao(), networkStreamProxy)
    }

    val hongguoRepository: HongguoRepository by lazy { HongguoRepository(app) }

    val mediaScanner: MediaScanner by lazy {
        MediaScanner(app, appScope, videoRepository, folderRepository)
    }
}
