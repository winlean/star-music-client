package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.sae.data.media.provider.navidrome.NavidromeConfig
import com.zxhhyj.music.domain.library.toConfigJson
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.add
import com.zxhhyj.music.resources.close
import com.zxhhyj.music.resources.password
import com.zxhhyj.music.resources.settings_save
import com.zxhhyj.music.resources.settings_saved
import com.zxhhyj.music.resources.source_edit_title
import com.zxhhyj.music.resources.source_provider_navidrome
import com.zxhhyj.music.resources.navidrome_added
import com.zxhhyj.music.resources.navidrome_connecting
import com.zxhhyj.music.resources.navidrome_dialog_title
import com.zxhhyj.music.resources.navidrome_name_optional
import com.zxhhyj.music.resources.navidrome_server_url_label
import com.zxhhyj.music.resources.navidrome_username_label
import com.zxhhyj.music.ui.navigation.BlockPageNavigationWhileActive
import com.zxhhyj.music.ui.screen.medialib.postScanFeedback
import com.zxhhyj.music.ui.screen.medialib.providerErrorToastText
import com.zxhhyj.music.ui.screen.medialib.runSourceChange
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.util.StableHash
import com.zxhhyj.ui.basic.AppAlertDialog
import com.zxhhyj.ui.basic.AppOutlinedTextField
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.ComposeToast
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * 管理 Navidrome 来源：填服务器地址与账号，先 `ping` 再入库，最后触发一次扫描。
 *
 * `source == null` 时新增，否则编辑已有来源并预填配置。
 * Manages a Navidrome source: test, persist, then scan. When [source] is present the form edits it
 * with the existing configuration pre-filled instead of creating a new source.
 */
@Composable
fun NavidromeSourceDialog(
    onDismiss: () -> Unit,
    source: MediaSource? = null,
) {
    BlockPageNavigationWhileActive()
    val scope = rememberCoroutineScope()
    val editing = source != null
    val defaultSourceName = stringResource(Res.string.source_provider_navidrome)
    val stateKey = if (editing) "navidrome_edit_${source.id}" else "navidrome_add"

    var name by rememberComponentState("$stateKey.name") { source?.displayName.orEmpty() }
    var baseUrl by rememberComponentState("$stateKey.base_url") {
        source?.config?.get("baseUrl")?.jsonPrimitive?.contentOrNull.orEmpty()
    }
    var username by rememberComponentState("$stateKey.username") {
        source?.config?.get("username")?.jsonPrimitive?.contentOrNull.orEmpty()
    }
    var password by rememberComponentState("$stateKey.password") {
        source?.config?.get("password")?.jsonPrimitive?.contentOrNull.orEmpty()
    }
    var busy by rememberComponentState("$stateKey.busy") { false }

    fun sourceId(): String =
        "navidrome:" + StableHash.sha256Hex(baseUrl.trim() + "|" + username.trim())

    fun buildSource(): MediaSource = MediaSource(
        // 编辑时沿用原 id，避免改名或换地址后丢失已有索引与歌单引用。
        // Keep the original id while editing so renames and address changes keep index and playlist references.
        id = source?.id ?: sourceId(),
        providerType = MediaLibraryController.PROVIDER_NAVIDROME,
        displayName = name.ifBlank { defaultSourceName },
        config = NavidromeConfig(
            baseUrl = baseUrl.trim(),
            username = username.trim(),
            password = password,
        ).toConfigJson(),
    )

    AppAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Text(
                text = if (editing) {
                    stringResource(
                        Res.string.source_edit_title,
                        stringResource(Res.string.source_provider_navidrome),
                    )
                } else {
                    stringResource(Res.string.navidrome_dialog_title)
                },
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.navidrome_name_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppOutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(Res.string.navidrome_server_url_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppOutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(Res.string.navidrome_username_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppOutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(Res.string.password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busy) Text(stringResource(Res.string.navidrome_connecting))
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && baseUrl.isNotBlank(),
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val candidate = buildSource()
                            if (editing) {
                                if (!runSourceChange { MediaLibraryController.addSource(candidate) }) return@launch
                                val result = MediaLibraryController.scan(candidate.id)
                                if (result is ScanResult.Committed) {
                                    ComposeToast.postToast(getString(Res.string.settings_saved))
                                } else {
                                    postScanFeedback(result)
                                }
                                onDismiss()
                            } else {
                                when (val test = MediaLibraryController.testSource(candidate)) {
                                    is ProviderResult.Failure ->
                                        ComposeToast.postToast(providerErrorToastText(test.error))

                                    is ProviderResult.Success -> {
                                        if (!runSourceChange { MediaLibraryController.addSource(candidate) }) {
                                            return@launch
                                        }
                                        when (val result = MediaLibraryController.scan(candidate.id)) {
                                            is ScanResult.Committed -> {
                                                name = ""
                                                baseUrl = ""
                                                username = ""
                                                password = ""
                                                ComposeToast.postToast(getString(Res.string.navidrome_added))
                                            }

                                            else -> postScanFeedback(result)
                                        }
                                    }
                                }
                            }
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(
                    stringResource(
                        if (editing) Res.string.settings_save else Res.string.add,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(Res.string.close))
            }
        },
    )
}
