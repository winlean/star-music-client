package com.zxhhyj.music.ui.screen.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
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
import com.zxhhyj.music.ui.component.MusicLazyColumn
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
import com.zxhhyj.music.resources.auth_error_limited
import com.zxhhyj.music.resources.auth_error_busy
import com.zxhhyj.music.resources.auth_error_login_failed
import com.zxhhyj.music.resources.auth_error_logout_failed
import com.zxhhyj.music.resources.auth_error_missing_token
import com.zxhhyj.music.resources.auth_error_register_failed
import com.zxhhyj.music.resources.auth_error_storage_failed
import com.zxhhyj.music.resources.auth_error_verification_failed
import com.zxhhyj.music.resources.email
import com.zxhhyj.music.resources.login
import com.zxhhyj.music.resources.logout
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
import com.zxhhyj.music.ui.feature.PlatformCloudUploadAction
import com.zxhhyj.music.ui.feature.cloudUploadInProgress
import com.zxhhyj.music.ui.screen.settings.SettingsField
import com.zxhhyj.music.ui.screen.settings.SettingsSection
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.resources.account_back_to_login
import com.zxhhyj.music.resources.account_email_invalid
import com.zxhhyj.music.resources.account_have_account
import com.zxhhyj.music.resources.account_login_title
import com.zxhhyj.music.resources.account_no_account
import com.zxhhyj.music.resources.account_register_title
import com.zxhhyj.music.resources.account_send_code
import com.zxhhyj.music.resources.account_verify_and_register
import com.zxhhyj.music.resources.account_verify_email
import com.zxhhyj.music.resources.account_verify_hint
import com.zxhhyj.music.resources.ic_app_logo
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.StarSegmentedControl
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import org.jetbrains.compose.resources.painterResource


private enum class AccountMode { Login, Register }

/** 只做基本格式检查，最终由服务端校验。 / Basic shape check only; the server remains authoritative. */
private fun isValidEmail(value: String): Boolean {
    val trimmed = value.trim()
    val at = trimmed.indexOf('@')
    return at > 0 && at < trimmed.lastIndex && trimmed.none(Char::isWhitespace)
}

/**
 * 账号页：未登录时只有登录 / 注册两种模式；邮箱验证码是注册的第二步。
 * 登录页只输入邮箱和密码，API 地址等部署信息不再出现在用户界面里。
 *
 * Account screen: signed out shows only sign-in / sign-up; the email code is the second registration step.
 * The login form only asks for email and password — deployment details such as the API address are internal.
 */
@Composable
fun AccountScreen() {
    val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf(SettingsController.LastLoginEmail) }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(AccountMode.Login) }
    val busy = AuthController.busy
    val error = AuthController.error
    val stage = AuthController.stage
    val user = AuthController.user
    var quotaRefreshSignal by remember(user?.sub) { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        if (AuthController.user == null) AuthController.restoreSession()
    }
    LaunchedEffect(user != null) {
        if (user != null) {
            password = ""
            code = ""
        }
    }

    fun clearError() {
        if (AuthController.error != null) AuthController.clearError()
    }

    fun switchToLogin() {
        clearError()
        if (AuthController.stage == LoginStage.CODE) AuthController.resetFlow()
        code = ""
        mode = AccountMode.Login
    }

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.account)) })
        },
    ) { insets ->
        Box(modifier = Modifier.fillMaxSize()) {
            MusicLazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                contentPadding = insets,
            ) {
                if (user == null) {
                    item(key = "auth-hero") {
                        AuthHero(mode = mode, stage = stage)
                    }
                    item(key = "auth-form") {
                        AuthFormCard(
                            mode = mode,
                            stage = stage,
                            email = email,
                            password = password,
                            code = code,
                            busy = busy,
                            error = error,
                            onEmailChange = { email = it; clearError() },
                            onPasswordChange = { password = it; clearError() },
                            onCodeChange = { code = it; clearError() },
                            onModeChange = { next ->
                                clearError()
                                if (AuthController.stage == LoginStage.CODE) {
                                    AuthController.resetFlow()
                                    code = ""
                                }
                                mode = next
                            },
                            onLogin = {
                                scope.launch {
                                    if (AuthController.login(email.trim(), password)) password = ""
                                }
                            },
                            onSendCode = { scope.launch { AuthController.register(email.trim(), password) } },
                            onVerify = {
                                scope.launch {
                                    if (AuthController.verify(code.trim(), password)) {
                                        code = ""
                                        password = ""
                                    }
                                }
                            },
                            onBackToLogin = ::switchToLogin,
                        )
                    }
                    item(key = "auth-form-bottom") {
                        Spacer(modifier = Modifier.height(StarTheme.spacing.xl))
                    }
                } else {
                    item(key = "account") {
                        SettingsSection(stringResource(Res.string.account_info)) {
                            AccountHeader(
                                title = user.email ?: stringResource(Res.string.account_not_logged_in),
                                subtitle = stringResource(Res.string.account_user_id, user.sub),
                                signedIn = true,
                                logoutEnabled = !busy && !cloudUploadInProgress,
                                onLogout = {
                                    mode = AccountMode.Login
                                    password = ""
                                    code = ""
                                    scope.launch { AuthController.logout() }
                                },
                            )
                        }
                    }
                    item(key = "membership") {
                        MembershipSection(
                            userId = user.sub,
                            onMembershipUpdated = { quotaRefreshSignal++ },
                        )
                    }
                    item(key = "cloud") { CloudLibrarySection(user.sub, quotaRefreshSignal) }
                }
            }
        }
    }
}

@Composable
private fun AuthHero(mode: AccountMode, stage: LoginStage) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .padding(top = StarTheme.spacing.xl, bottom = StarTheme.spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppCard(
            modifier = Modifier.size(72.dp),
            shape = StarTheme.shapes.brand,
            backgroundColor = StarTheme.colors.primary,
        ) {
            Image(
                painter = painterResource(Res.drawable.ic_app_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(modifier = Modifier.height(StarTheme.spacing.md))
        Text(
            text = stringResource(
                when {
                    stage == LoginStage.CODE -> Res.string.account_verify_email
                    mode == AccountMode.Register -> Res.string.account_register_title
                    else -> Res.string.account_login_title
                }
            ),
            style = StarTheme.typography.pageTitle,
            color = StarTheme.colors.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(StarTheme.spacing.xs))
        Text(
            text = stringResource(Res.string.star_music_cloud_sign_in_hint),
            style = StarTheme.typography.caption,
            color = StarTheme.colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AuthFormCard(
    mode: AccountMode,
    stage: LoginStage,
    email: String,
    password: String,
    code: String,
    busy: Boolean,
    error: AuthError?,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onModeChange: (AccountMode) -> Unit,
    onLogin: () -> Unit,
    onSendCode: () -> Unit,
    onVerify: () -> Unit,
    onBackToLogin: () -> Unit,
) {
    val emailInvalid = email.isNotBlank() && !isValidEmail(email)
    RoundColumn {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        ) {
            if (stage == LoginStage.CODE) {
                VerificationFields(
                    email = email,
                    password = password,
                    code = code,
                    busy = busy,
                    onCodeChange = onCodeChange,
                    onVerify = onVerify,
                    onBackToLogin = onBackToLogin,
                )
            } else {
                StarSegmentedControl(
                    items = AccountMode.entries,
                    selected = mode,
                    onSelect = onModeChange,
                    enabled = { !busy },
                    modifier = Modifier.fillMaxWidth(),
                    label = { tab ->
                        stringResource(
                            if (tab == AccountMode.Login) Res.string.login else Res.string.register_account
                        )
                    },
                )
                when (mode) {
                    AccountMode.Login -> LoginFields(
                        email = email,
                        emailInvalid = emailInvalid,
                        password = password,
                        busy = busy,
                        onEmailChange = onEmailChange,
                        onPasswordChange = onPasswordChange,
                        onLogin = onLogin,
                        onGoRegister = { onModeChange(AccountMode.Register) },
                    )

                    AccountMode.Register -> RegisterFields(
                        email = email,
                        emailInvalid = emailInvalid,
                        password = password,
                        busy = busy,
                        onEmailChange = onEmailChange,
                        onPasswordChange = onPasswordChange,
                        onSendCode = onSendCode,
                        onGoLogin = onBackToLogin,
                    )
                }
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

@Composable
private fun LoginFields(
    email: String,
    emailInvalid: Boolean,
    password: String,
    busy: Boolean,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onLogin: () -> Unit,
    onGoRegister: () -> Unit,
) {
    SettingsField(
        label = stringResource(Res.string.email),
        value = email,
        onValueChange = onEmailChange,
        keyboardType = KeyboardType.Email,
        isError = emailInvalid,
        description = if (emailInvalid) stringResource(Res.string.account_email_invalid) else null,
        enabled = !busy,
    )
    SettingsField(
        label = stringResource(Res.string.password),
        value = password,
        onValueChange = onPasswordChange,
        isSecret = true,
        enabled = !busy,
    )
    Button(
        enabled = !busy && !emailInvalid && email.isNotBlank() && password.isNotBlank(),
        onClick = onLogin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.login))
    }
    TextButton(
        enabled = !busy,
        onClick = onGoRegister,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.account_no_account), style = StarTheme.typography.caption)
    }
}

@Composable
private fun RegisterFields(
    email: String,
    emailInvalid: Boolean,
    password: String,
    busy: Boolean,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSendCode: () -> Unit,
    onGoLogin: () -> Unit,
) {
    SettingsField(
        label = stringResource(Res.string.email),
        value = email,
        onValueChange = onEmailChange,
        keyboardType = KeyboardType.Email,
        isError = emailInvalid,
        description = if (emailInvalid) stringResource(Res.string.account_email_invalid) else null,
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
        enabled = !busy && !emailInvalid && email.isNotBlank() && password.length >= 12,
        onClick = onSendCode,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.account_send_code))
    }
    TextButton(
        enabled = !busy,
        onClick = onGoLogin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.account_have_account), style = StarTheme.typography.caption)
    }
}

@Composable
private fun VerificationFields(
    email: String,
    password: String,
    code: String,
    busy: Boolean,
    onCodeChange: (String) -> Unit,
    onVerify: () -> Unit,
    onBackToLogin: () -> Unit,
) {
    Text(
        text = stringResource(Res.string.account_verify_hint, email),
        style = StarTheme.typography.caption,
        color = StarTheme.colors.onSurfaceVariant,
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
        onClick = onVerify,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.account_verify_and_register))
    }
    TextButton(
        enabled = !busy,
        onClick = onBackToLogin,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(Res.string.account_back_to_login), style = StarTheme.typography.caption)
    }
}

/** 账号卡片的头部：邮箱 + 账号 ID 在左，退出登录在右。 / Account header: email + ID on the left, sign out on the right. */
@Composable
private fun AccountHeader(
    title: String,
    subtitle: String,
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
            Text(
                text = subtitle,
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
private fun CloudLibrarySection(userId: String, refreshSignal: Int = 0) {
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

    LaunchedEffect(userId, refreshSignal) { reloadQuota() }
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
        PlatformCloudUploadAction(onQuotaExceeded = {
            quota = null
            reloadQuota()
        }) {
            val result = MediaLibraryController.syncStarMusicCloud()
            reloadQuota()
            check(result is ScanResult.Committed)
        }
    }
}

/** 认证失败类型的界面文案；服务端原始 message 仅作为补充信息展示。 / Localized copy for typed auth failures. */
@Composable
private fun AuthError.displayText(): String {
    when (httpStatus) {
        429 -> return stringResource(Res.string.auth_error_limited)
        503 -> return stringResource(Res.string.auth_error_busy)
    }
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
