package com.xplayer.app.ui.network

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.xplayer.app.R
import com.xplayer.app.data.local.StreamUrlEntity
import com.xplayer.app.data.repository.StreamRepository

internal val STREAM_URL_REGEX = Regex("^(https?|rtsps?|rtmp|mms|udp|rtp)://\\S+$", RegexOption.IGNORE_CASE)

@Composable
fun DirectStreamEditorDialog(
    initial: StreamUrlEntity?,
    onDismiss: () -> Unit,
    onSave: (url: String, title: String?, rawHeaders: String) -> Unit,
) {
    var urlInput by remember(initial) { mutableStateOf(initial?.url.orEmpty()) }
    var titleInput by remember(initial) { mutableStateOf(initial?.customTitle.orEmpty()) }
    var headersInput by remember(initial) {
        mutableStateOf(StreamRepository.formatHeadersText(initial?.headersJson))
    }
    var urlError by remember(initial) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_network_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = {
                        urlInput = it
                        urlError = false
                    },
                    label = { Text(stringResource(R.string.network_url)) },
                    placeholder = { Text(stringResource(R.string.home_network_hint)) },
                    isError = urlError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                if (urlError) {
                    Text(
                        text = stringResource(R.string.home_network_invalid),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    label = { Text(stringResource(R.string.network_name)) },
                    placeholder = { Text(stringResource(R.string.network_name_hint)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = headersInput,
                    onValueChange = { headersInput = it },
                    label = { Text(stringResource(R.string.network_headers)) },
                    placeholder = { Text(stringResource(R.string.network_headers_hint)) },
                    minLines = 2,
                    maxLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = urlInput.trim()
                    if (!STREAM_URL_REGEX.matches(trimmed)) {
                        urlError = true
                    } else {
                        onSave(trimmed, titleInput.trim().takeIf { it.isNotEmpty() }, headersInput)
                    }
                },
            ) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
