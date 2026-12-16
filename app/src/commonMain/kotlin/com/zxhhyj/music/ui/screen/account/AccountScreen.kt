package com.zxhhyj.music.ui.screen.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.music.domain.library.MediaDownloadController
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.model.auth.AuthError
import com.zxhhyj.music.domain.model.auth.AuthErrorCode
import com.zxhhyj.music.domain.model.auth.LoginStage
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.protocol.music.QuotaDto
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.account
import com.zxhhyj.music.resources.account_info
import com.zxhhyj.music.resources.account_not_logged_in
import com.zxhhyj.music.resources.account_password_minimum
import com.zxhhyj.music.resources.account_user_id
import com.zxhhyj.music.resources.auth_error_credential_unavailable
import com.zxhhyj.music.resources.auth_error_http
import com.zxhhyj.music.resources.auth_error_login_failed
import com.zxhhyj.music.resources.auth_error_logout_failed
import com.zxhhyj.music.resources.auth_error_missing_token
import com.zxhhyj.music.resources.auth_error_register_failed
import com.zxhhyj.music.resources.auth_error_storage_failed
import com.zxhhyj.music.resources.auth_error_verification_failed
import com.zxhhyj.music.resources.back
import com.zxhhyj.music.resources.email
import com.zxhhyj.music.resources.login
import com.zxhhyj.music.resources.logout
import com.zxhhyj.music.resources.music_server_url
import com.zxhhyj.music.resources.password
import com.zxhhyj.music.resources.register_account
import com.zxhhyj.music.resources.star_music_cloud
import com.zxhhyj.music.resources.star_music_cloud_cache_cleared
import com.zxhhyj.music.resources.star_music_cloud_clear_cache
import com.zxhhyj.music.resources.star_music_cloud_clear_cache_hint
import com.zxhhyj.music.resources.star_music_cloud_quota
import com.zxhhyj.music.resources.star_music_cloud_quota_detail
import com.zxhhyj.music.resources.star_music_cloud_quota_error
import com.zxhhyj.music.resources.star_music_cloud_sign_in_hint
import com.zxhhyj.music.resources.star_music_cloud_sync
import com.zxhhyj.music.resources.star_music_cloud_sync_failed
import com.zxhhyj.music.resources.star_music_cloud_sync_success
import com.zxhhyj.music.resources.star_music_cloud_syncing
import com.zxhhyj.music.resources.star_music_cloud_traffic
import com.zxhhyj.music.resources.verification_code
import com.zxhhyj.music.resources.verify_and_login
import com.zxhhyj.music.ui.feature.PlatformCloudUploadAction
import com.zxhhyj.music.ui.feature.cloudUploadInProgress
import com.zxhhyj.music.ui.screen.settings.SettingsField
import com.zxhhyj.music.ui.screen.settings.SettingsSection
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * 账号页：登录 / 注册 / 验证码，以及登录后的云曲库入口。
 *
 * 布局按设置页的规矩来——`SettingsSection` 负责卡片内边距，字段由 `SettingsField` 提供「标签 + 输入框」，
 * 纵向节奏统一交给分组的 `spacedBy`；这样每个字段、按钮、提示的左边缘都在同一条线上，
 * 也不会出现两个输入框贴在一起的情况。
 * Sections own the card padding, `SettingsField` owns label + input, so every control shares one left edge.
 */
@Composable
fun AccountScreen() {
    val scope = rememberCoroutineScope()
    var email by rememberComponentState("account_email") { SettingsController.LastLoginEmail }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val busy = AuthController.busy
    val error = AuthController.error
    val stage = AuthController.stage
    val user = AuthController.user

    LaunchedEffect(Unit) {
        if (AuthController.user == null) AuthController.restoreSession()
    }

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.account)) })
        },
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = insets,
        ) {
            item(key = "account") {
                SettingsSection(stringResource(Res.string.account_info)) {
                    AccountHeader(
                        title = user?.email ?: stringResource(Res.string.account_not_logged_in),
                        subtitle = user?.sub?.let { stringResource(Res.string.account_user_id, it) },
                        signedIn = user != null,
                        logoutEnabled = !busy && !cloudUploadInProgress,
                        onLogout = { scope.launch { AuthController.logout() } },
                    )
                }
            }

            if (user == null) {
                item(key = "login") {
                    SettingsSection(stringResource(Res.string.login)) {
                        Text(
                            text = stringResource(Res.string.star_music_cloud_sign_in_hint),
                            style = StarTheme.typography.caption,
                            color = StarTheme.colors.onSurfaceVariant,
                        )
                        SettingsField(
                            label = stringResource(Res.string.music_server_url),
                            value = SettingsController.MusicServerUrl,
                            onValueChange = { SettingsController.MusicServerUrl = it },
                            enabled = !busy && stage == LoginStage.CREDENTIALS,
                        )

                        when (stage) {
                            LoginStage.CREDENTIALS, LoginStage.LOGGED_IN -> CredentialFields(
                                email = email,
                                onEmailChange = { email = it },
                                password = password,
                                onPasswordChange = { password = it },
                                busy = busy,
                                onSubmit = {
                                    scope.launch {
                                        if (AuthController.login(email, password)) {
                                            password = ""
                                        }
                                    }
                                },
                                onRegister = { scope.launch { AuthController.register(email, password) } },
                            )

                            LoginStage.CODE -> VerificationFields(
                                password = password,
                                onPasswordChange = { password = it },
                                code = code,
                                onCodeChange = { code = it },
                                busy = busy,
                                onSubmit = {
                                    scope.launch {
                                        if (AuthController.verify(code, password)) {
                                            code = ""
                                            password = ""
                                        }
                                    }
                                },
                                onBack = { AuthController.resetFlow() },
                            )
                        }

                        error?.let {
                            Text(
                                text = it.displayText(),
                                style = StarTheme.typography.caption,
                                color = StarTheme.colors.error,
                            )
                        }

                        if (busy) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }

            if (user != null) {
                item(key = "cloud") { CloudLibrarySection(user.sub) }
            }
        }
    }
}

/** 账号卡片的头部：邮箱 + 账号 ID 在左，退出登录在右，两者垂直居中对齐。 */
@Composable
private fun AccountHeader(
    title: String,
    subtitle: String?,
    signedIn: Boolean,
    logoutEnabled: Boolean,
    onLogout: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs),
        ) {
            Text(
                text = title,
                style = StarTheme.typography.body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = StarTheme.typography.caption,
                    color = StarTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (signedIn) {
            Spacer(Modifier.width(StarTheme.spacing.sm))
            TextButton(enabled = logoutEnabled, onClick = onLogout) {
                Text(stringResource(Res.string.logout), style = StarTheme.typography.caption)
            }
        }
    }
}

@Composable
private fun CredentialFields(
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    busy: Boolean,
    onSubmit: () -> Unit,
    onRegister: () -> Unit,
) {
    SettingsField(
        label = stringResource(Res.string.email),
        value = email,
        onValueChange = onEmailChange,
        keyboardType = KeyboardType.Email,
        enabled = !busy,
    )
    SettingsField(
        label = stringResource(Res.string.password),
        value = password,
        onValueChange = onPasswordChange,
        isSecret = true,
        description = stringResource(Res.string.account_password_minimum),
        enabled = !busy,
    )
    Button(
        enabled = !busy && email.isNotBlank() && password.isNotBlank(),
        onClick = onSubmit,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.login))
    }
    TextButton(
        enabled = !busy && email.isNotBlank() && password.length >= 12,
        onClick = onRegister,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.register_account), style = StarTheme.typography.caption)
    }
}

@Composable
private fun VerificationFields(
    password: String,
    onPasswordChange: (String) -> Unit,
    code: String,
    onCodeChange: (String) -> Unit,
    busy: Boolean,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsField(
        label = stringResource(Res.string.password),
        value = password,
        onValueChange = onPasswordChange,
        isSecret = true,
        enabled = !busy,
    )
    SettingsField(
        label = stringResource(Res.string.verification_code),
        value = code,
        onValueChange = onCodeChange,
        keyboardType = KeyboardType.NumberPassword,
        enabled = !busy,
    )
    Button(
        enabled = !busy && code.length == 6 && password.length >= 12,
        onClick = onSubmit,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.verify_and_login))
    }
    TextButton(
        enabled = !busy,
        onClick = onBack,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.back), style = StarTheme.typography.caption)
    }
}

@Composable
private fun CloudLibrarySection(userId: String) {
    val scope = rememberCoroutineScope()
    val sources by MediaLibraryController.sources.collectAsState()
    val states by MediaLibraryController.states.collectAsState()
    val source = sources.firstOrNull {
        it.providerType == MediaLibraryController.PROVIDER_STAR_MUSIC_CLOUD
    }
    val state = source?.let { states[it.id] }
    var requesting by remember(userId) { mutableStateOf(false) }
    var syncFailed by remember(userId) { mutableStateOf(false) }
    var quota by remember(userId) { mutableStateOf<QuotaDto?>(null) }
    var quotaFailed by remember(userId) { mutableStateOf(false) }
    var monthlyTraffic by remember(userId) { mutableStateOf<Long?>(null) }
    var clearingCache by remember(userId) { mutableStateOf(false) }
    var clearedFiles by remember(userId) { mutableStateOf<Int?>(null) }

    suspend fun reloadQuota() {
        try {
            quota = StarMusicCloudApi.quota()
            quotaFailed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            quotaFailed = true
        }
        monthlyTraffic = try {
            StarMusicCloudApi.usage().days.sumOf { it.bytesOut }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    LaunchedEffect(userId) { reloadQuota() }
    val syncing = requesting || state?.status == MediaLibraryController.STATUS_SYNCING

    SettingsSection(stringResource(Res.string.star_music_cloud)) {
        quota?.let {
            Text(
                text = stringResource(
                    Res.string.star_music_cloud_quota,
                    it.usedBytes / 1048576L,
                    it.quotaBytes / 1048576L,
                ),
                style = StarTheme.typography.body,
            )
        }
        quota?.let {
            Text(
                text = stringResource(
                    Res.string.star_music_cloud_quota_detail,
                    it.remainingBytes / 1048576L,
                    it.pendingBytes / 1048576L,
                ),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
            )
        }
        monthlyTraffic?.let {
            Text(
                text = stringResource(Res.string.star_music_cloud_traffic, it / 1048576L),
                style = StarTheme.typography.body,
            )
        }
        if (quotaFailed) {
            Text(
                text = stringResource(Res.string.star_music_cloud_quota_error),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.error,
            )
        }
        when {
            syncing -> Text(
                text = stringResource(Res.string.star_music_cloud_syncing),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
            )

            syncFailed || state?.status == MediaLibraryController.STATUS_ERROR -> Text(
                text = stringResource(Res.string.star_music_cloud_sync_failed),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.error,
            )

            state?.status == MediaLibraryController.STATUS_READY -> Text(
                text = stringResource(Res.string.star_music_cloud_sync_success),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
            )
        }
        Button(
            enabled = !syncing,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                scope.launch {
                    requesting = true
                    try {
                        syncFailed = MediaLibraryController.syncStarMusicCloud() !is ScanResult.Committed
                        reloadQuota()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        syncFailed = true
                    } finally {
                        requesting = false
                    }
                }
            },
        ) { Text(stringResource(Res.string.star_music_cloud_sync)) }
        Text(
            text = stringResource(Res.string.star_music_cloud_clear_cache_hint),
            style = StarTheme.typography.caption,
            color = StarTheme.colors.onSurfaceVariant,
        )
        TextButton(
            enabled = !clearingCache,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                scope.launch {
                    clearingCache = true
                    try {
                        clearedFiles = MediaDownloadController.clearAllCached()
                    } finally {
                        clearingCache = false
                    }
                }
            },
        ) { Text(stringResource(Res.string.star_music_cloud_clear_cache)) }
        clearedFiles?.let {
            Text(
                text = stringResource(Res.string.star_music_cloud_cache_cleared, it),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
            )
        }
        PlatformCloudUploadAction {
            val result = MediaLibraryController.syncStarMusicCloud()
            reloadQuota()
            check(result is ScanResult.Committed)
        }
    }
}

/** 认证失败类型的界面文案；服务端原始 message 仅作为补充信息展示。 / Localized copy for typed auth failures. */
@Composable
private fun AuthError.displayText(): String {
    val base = when (code) {
        AuthErrorCode.LOGIN_FAILED -> stringResource(Res.string.auth_error_login_failed)
        AuthErrorCode.REGISTER_FAILED -> stringResource(Res.string.auth_error_register_failed)
        AuthErrorCode.MISSING_TOKEN -> stringResource(Res.string.auth_error_missing_token)
        AuthErrorCode.VERIFICATION_FAILED -> stringResource(Res.string.auth_error_verification_failed)
        AuthErrorCode.LOGOUT_FAILED -> stringResource(Res.string.auth_error_logout_failed)
        AuthErrorCode.CREDENTIAL_UNAVAILABLE -> stringResource(Res.string.auth_error_credential_unavailable)
        AuthErrorCode.STORAGE_FAILED -> stringResource(Res.string.auth_error_storage_failed)
        AuthErrorCode.HTTP -> stringResource(Res.string.auth_error_http, httpStatus ?: 0)
    }
    return if (serverMessage.isNullOrBlank()) base else "$base：$serverMessage"
}
