package com.xplayer.app.ui.network

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.xplayer.app.R
import com.xplayer.app.data.local.NetworkProtocol
import com.xplayer.app.data.local.NetworkSourceEntity
import com.xplayer.app.data.network.PinnedFolder
import com.xplayer.app.data.network.PinnedFolderCodec
import com.xplayer.app.data.network.SftpClientAdapter
import com.xplayer.app.data.network.normalizeRemotePath

private val PROTOCOL_ORDER = listOf(
    NetworkProtocol.SMB,
    NetworkProtocol.WEBDAV,
    NetworkProtocol.FTP,
    NetworkProtocol.SFTP,
    NetworkProtocol.EMBY,
    NetworkProtocol.JELLYFIN,
    NetworkProtocol.M3U,
)

private val SMB_COMMON_SHARES = listOf("Movies", "Video", "Media", "Public", "D$")

@Composable
fun NetworkSourceEditorDialog(
    initial: NetworkSourceEntity?,
    defaultProtocol: NetworkProtocol,
    prefillHost: String? = null,
    prefillPort: Int = 0,
    prefillName: String? = null,
    prefillTls: Boolean = false,
    testState: ConnectionTestState,
    onTest: (NetworkSourceEntity) -> Unit,
    onDismiss: () -> Unit,
    onSave: (NetworkSourceEntity) -> Unit,
) {
    var protocol by remember(initial, defaultProtocol) {
        mutableStateOf(initial?.protocol ?: defaultProtocol)
    }
    var name by remember(initial, prefillName) {
        mutableStateOf(initial?.name ?: prefillName.orEmpty())
    }
    var host by remember(initial, prefillHost) {
        mutableStateOf(initial?.host ?: prefillHost.orEmpty())
    }
    var portText by remember(initial, prefillPort) {
        mutableStateOf(
            when {
                initial != null && initial.port > 0 -> initial.port.toString()
                prefillPort > 0 -> prefillPort.toString()
                else -> ""
            },
        )
    }
    var useTls by remember(initial, prefillTls) {
        mutableStateOf(initial?.useTls ?: prefillTls)
    }
    var ignoreSsl by remember(initial) {
        mutableStateOf(initial?.ignoreSsl ?: false)
    }
    var shareName by remember(initial) {
        mutableStateOf(initial?.shareName.orEmpty())
    }
    var basePath by remember(initial, protocol) {
        mutableStateOf(
            initial?.basePath ?: if (protocol == NetworkProtocol.WEBDAV) "/dav" else "/",
        )
    }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf(initial?.password.orEmpty()) }
    var domain by remember(initial) { mutableStateOf(initial?.domain.orEmpty()) }
    var anonymous by remember(initial) { mutableStateOf(initial?.anonymous ?: false) }
    var passiveMode by remember(initial) { mutableStateOf(initial?.passiveMode ?: true) }
    var encoding by remember(initial) { mutableStateOf(initial?.encoding ?: "UTF-8") }
    var privateKey by remember(initial) {
        mutableStateOf(SftpClientAdapter.extractPrivateKey(initial?.extraJson).orEmpty())
    }

    val pinnedFolders = remember(initial) {
        mutableStateListOf<PinnedFolder>().apply {
            addAll(PinnedFolderCodec.decode(initial?.pinnedFoldersJson))
        }
    }
    var newFolderLabel by remember { mutableStateOf("") }
    var newFolderPath by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(initial != null || protocol == NetworkProtocol.FTP) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun buildDraft(): NetworkSourceEntity? {
        val cleanHost = host.trim()
        if (cleanHost.isEmpty()) {
            validationError = context.getString(R.string.network_err_host)
            return null
        }
        if (protocol == NetworkProtocol.SMB && shareName.trim().isEmpty()) {
            validationError = context.getString(R.string.network_err_smb_share)
            return null
        }
        val cleanName = name.trim().ifEmpty {
            when (protocol) {
                NetworkProtocol.SMB -> "${cleanHost.substringAfterLast('/')} (${shareName.trim()})"
                else -> cleanHost.removePrefix("https://").removePrefix("http://").substringBefore('/')
            }
        }
        val extra = when (protocol) {
            NetworkProtocol.SFTP -> SftpClientAdapter.encodeExtraKey(privateKey)
            NetworkProtocol.M3U -> if (cleanHost.contains("#EXTINF")) cleanHost else initial?.extraJson
            else -> initial?.extraJson
        }
        return NetworkSourceEntity(
            id = initial?.id ?: 0L,
            name = cleanName,
            protocol = protocol,
            host = cleanHost,
            port = portText.trim().toIntOrNull()?.coerceIn(0, 65535) ?: 0,
            useTls = useTls,
            ignoreSsl = ignoreSsl,
            shareName = shareName.trim(),
            basePath = basePath.trim().ifEmpty { "/" },
            username = username.trim(),
            password = password,
            domain = domain.trim(),
            anonymous = anonymous,
            passiveMode = passiveMode,
            encoding = encoding,
            pinnedFoldersJson = PinnedFolderCodec.encode(pinnedFolders),
            extraJson = extra,
            lastConnectedAt = initial?.lastConnectedAt ?: 0L,
            createdAt = initial?.createdAt ?: 0L,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial != null) {
                    stringResource(R.string.network_edit_source)
                } else {
                    stringResource(R.string.network_add_source)
                },
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PROTOCOL_ORDER.forEach { item ->
                        FilterChip(
                            selected = protocol == item,
                            onClick = {
                                if (protocol != item) {
                                    protocol = item
                                    validationError = null
                                    if (initial == null && basePath == "/dav" && item != NetworkProtocol.WEBDAV) {
                                        basePath = "/"
                                    } else if (initial == null && basePath == "/" && item == NetworkProtocol.WEBDAV) {
                                        basePath = "/dav"
                                    }
                                }
                            },
                            label = { Text(item.displayLabel) },
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.network_source_name)) },
                    placeholder = {
                        Text(
                            when (protocol) {
                                NetworkProtocol.SMB -> "Windows 共享"
                                NetworkProtocol.WEBDAV -> "Alist / 群晖 WebDAV"
                                NetworkProtocol.FTP -> "家庭 FTP"
                                NetworkProtocol.SFTP -> "NAS SSH"
                                NetworkProtocol.EMBY, NetworkProtocol.JELLYFIN -> "家庭影库"
                                NetworkProtocol.M3U -> "IPTV 直播"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = {
                            host = it
                            validationError = null
                        },
                        label = {
                            Text(
                                if (protocol == NetworkProtocol.M3U) {
                                    stringResource(R.string.network_m3u_url)
                                } else {
                                    stringResource(R.string.network_host)
                                },
                            )
                        },
                        placeholder = {
                            Text(
                                when (protocol) {
                                    NetworkProtocol.WEBDAV -> "192.168.1.10 或 https://pan.site"
                                    NetworkProtocol.M3U -> "https://example.com/tv.m3u"
                                    NetworkProtocol.EMBY, NetworkProtocol.JELLYFIN -> "http://192.168.1.10:8096"
                                    else -> "192.168.1.10"
                                },
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.weight(1f),
                    )
                    if (protocol != NetworkProtocol.M3U) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { value ->
                                if (value.all { it.isDigit() } && value.length <= 5) portText = value
                            },
                            label = { Text(stringResource(R.string.network_port)) },
                            placeholder = {
                                Text(
                                    when {
                                        protocol == NetworkProtocol.WEBDAV && !useTls -> "5244"
                                        protocol.defaultPort > 0 -> protocol.defaultPort.toString()
                                        else -> ""
                                    },
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(86.dp),
                        )
                    }
                }

                if (protocol == NetworkProtocol.SMB) {
                    OutlinedTextField(
                        value = shareName,
                        onValueChange = {
                            shareName = it
                            validationError = null
                        },
                        label = { Text(stringResource(R.string.network_smb_share)) },
                        placeholder = { Text("Movies") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SMB_COMMON_SHARES.forEach { preset ->
                            FilterChip(
                                selected = shareName.equals(preset, ignoreCase = true),
                                onClick = {
                                    shareName = preset
                                    validationError = null
                                },
                                label = { Text(preset) },
                            )
                        }
                    }
                }

                if (protocol in setOf(
                        NetworkProtocol.SMB,
                        NetworkProtocol.WEBDAV,
                        NetworkProtocol.FTP,
                        NetworkProtocol.SFTP,
                    )
                ) {
                    OutlinedTextField(
                        value = basePath,
                        onValueChange = { basePath = it },
                        label = {
                            Text(
                                if (protocol == NetworkProtocol.WEBDAV) {
                                    stringResource(R.string.network_webdav_folder)
                                } else {
                                    stringResource(R.string.network_base_path)
                                },
                            )
                        },
                        placeholder = {
                            Text(if (protocol == NetworkProtocol.WEBDAV) "/dav/电影" else "/")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (protocol != NetworkProtocol.M3U) {
                    if (protocol in setOf(NetworkProtocol.SMB, NetworkProtocol.WEBDAV, NetworkProtocol.FTP)) {
                        SwitchOptionRow(
                            title = stringResource(R.string.network_anonymous),
                            checked = anonymous,
                            onCheckedChange = { anonymous = it },
                        )
                    }
                    if (!anonymous || protocol !in setOf(NetworkProtocol.SMB, NetworkProtocol.WEBDAV, NetworkProtocol.FTP)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text(stringResource(R.string.network_username)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text(stringResource(R.string.network_password)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // 常用快捷文件夹设置（WebDAV 设置多个目录 / SMB 共享子目录快捷直达）
                if (protocol in setOf(
                        NetworkProtocol.WEBDAV,
                        NetworkProtocol.SMB,
                        NetworkProtocol.FTP,
                        NetworkProtocol.SFTP,
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.network_preset_folders),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (pinnedFolders.isEmpty()) {
                            Text(
                                text = stringResource(R.string.network_preset_folders_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            pinnedFolders.forEachIndexed { idx, folder ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folder.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = folder.path,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = { pinnedFolders.removeAt(idx) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = stringResource(R.string.common_delete),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = newFolderLabel,
                                onValueChange = { newFolderLabel = it },
                                placeholder = { Text(stringResource(R.string.network_folder_alias)) },
                                singleLine = true,
                                modifier = Modifier.weight(0.9f),
                            )
                            OutlinedTextField(
                                value = newFolderPath,
                                onValueChange = { newFolderPath = it },
                                placeholder = { Text("/Movies") },
                                singleLine = true,
                                modifier = Modifier.weight(1.3f),
                            )
                            IconButton(
                                onClick = {
                                    val p = newFolderPath.trim()
                                    if (p.isNotEmpty()) {
                                        val norm = normalizeRemotePath(p)
                                        val lbl = newFolderLabel.trim().ifEmpty {
                                            norm.substringAfterLast('/').ifEmpty { norm }
                                        }
                                        if (pinnedFolders.none { normalizeRemotePath(it.path) == norm }) {
                                            pinnedFolders += PinnedFolder(label = lbl, path = norm)
                                        }
                                        newFolderLabel = ""
                                        newFolderPath = ""
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = stringResource(R.string.network_folder_add),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = if (showAdvanced) {
                        stringResource(R.string.network_hide_advanced)
                    } else {
                        stringResource(R.string.network_show_advanced)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 4.dp),
                )

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (protocol in setOf(
                                NetworkProtocol.WEBDAV,
                                NetworkProtocol.FTP,
                                NetworkProtocol.EMBY,
                                NetworkProtocol.JELLYFIN,
                            )
                        ) {
                            SwitchOptionRow(
                                title = if (protocol == NetworkProtocol.FTP) {
                                    stringResource(R.string.network_use_ftps)
                                } else {
                                    stringResource(R.string.network_use_https)
                                },
                                checked = useTls,
                                onCheckedChange = { useTls = it },
                            )
                            SwitchOptionRow(
                                title = stringResource(R.string.network_ignore_ssl),
                                checked = ignoreSsl,
                                onCheckedChange = { ignoreSsl = it },
                            )
                        }
                        if (protocol == NetworkProtocol.SMB) {
                            OutlinedTextField(
                                value = domain,
                                onValueChange = { domain = it },
                                label = { Text(stringResource(R.string.network_domain)) },
                                placeholder = { Text("WORKGROUP") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (protocol == NetworkProtocol.FTP) {
                            SwitchOptionRow(
                                title = stringResource(R.string.network_ftp_pasv),
                                checked = passiveMode,
                                onCheckedChange = { passiveMode = it },
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.network_ftp_encoding),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                listOf("UTF-8", "GBK").forEach { cs ->
                                    FilterChip(
                                        selected = encoding == cs,
                                        onClick = { encoding = cs },
                                        label = { Text(cs) },
                                    )
                                }
                            }
                        }
                        if (protocol == NetworkProtocol.SFTP) {
                            OutlinedTextField(
                                value = privateKey,
                                onValueChange = { privateKey = it },
                                label = { Text(stringResource(R.string.network_sftp_key)) },
                                placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                validationError?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                when (testState) {
                    ConnectionTestState.Idle -> Unit
                    ConnectionTestState.Testing -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.network_testing),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    is ConnectionTestState.Success -> {
                        Text(
                            text = stringResource(R.string.network_test_ok, testState.itemCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    is ConnectionTestState.Failure -> {
                        Text(
                            text = stringResource(R.string.network_test_fail, testState.message),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { buildDraft()?.let(onTest) },
                    enabled = testState != ConnectionTestState.Testing,
                ) {
                    Text(stringResource(R.string.network_test))
                }
                TextButton(
                    onClick = { buildDraft()?.let(onSave) },
                ) {
                    Text(stringResource(R.string.common_save))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@Composable
private fun SwitchOptionRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
