package com.zxhhyj.music.ui.screen.account

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.data.membership.MembershipPurchaseOutcome
import com.zxhhyj.music.data.membership.MembershipPurchaseStatus
import com.zxhhyj.music.data.membership.MembershipSnapshot
import com.zxhhyj.music.domain.membership.MembershipController
import com.zxhhyj.music.protocol.music.PaymentChannels
import com.zxhhyj.music.protocol.music.PlanDto
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.membership_benefits
import com.zxhhyj.music.resources.membership_bitrate_kbps
import com.zxhhyj.music.resources.membership_bitrate_lossless
import com.zxhhyj.music.resources.membership_buy_alipay
import com.zxhhyj.music.resources.membership_buy_huawei_iap
import com.zxhhyj.music.resources.membership_buy_wechat
import com.zxhhyj.music.resources.membership_channel_not_configured
import com.zxhhyj.music.resources.membership_current_plan
import com.zxhhyj.music.resources.membership_expires_at
import com.zxhhyj.music.resources.membership_iap_not_logged_in
import com.zxhhyj.music.resources.membership_iap_unavailable
import com.zxhhyj.music.resources.membership_iap_unsupported
import com.zxhhyj.music.resources.membership_load_error
import com.zxhhyj.music.resources.membership_loading
import com.zxhhyj.music.resources.membership_not_configured_tag
import com.zxhhyj.music.resources.membership_plan_free
import com.zxhhyj.music.resources.membership_price_yuan
import com.zxhhyj.music.resources.membership_processing
import com.zxhhyj.music.resources.membership_product_not_configured
import com.zxhhyj.music.resources.membership_purchase_cancelled
import com.zxhhyj.music.resources.membership_purchase_failed
import com.zxhhyj.music.resources.membership_purchase_success
import com.zxhhyj.music.resources.membership_restore_huawei
import com.zxhhyj.music.resources.membership_restore_success
import com.zxhhyj.music.resources.membership_source
import com.zxhhyj.music.resources.membership_source_alipay
import com.zxhhyj.music.resources.membership_source_huawei_iap
import com.zxhhyj.music.resources.membership_source_manual
import com.zxhhyj.music.resources.membership_source_wechat
import com.zxhhyj.music.resources.membership_title
import com.zxhhyj.music.resources.retry
import com.zxhhyj.music.ui.screen.settings.SettingsSection
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.CircularProgressIndicator
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MembershipSection(
    userId: String,
    onMembershipUpdated: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var snapshot by remember(userId) { mutableStateOf<MembershipSnapshot?>(null) }
    var loading by remember(userId) { mutableStateOf(true) }
    var loadError by remember(userId) { mutableStateOf(false) }
    var busyPlanCode by remember(userId) { mutableStateOf<String?>(null) }
    var restoring by remember(userId) { mutableStateOf(false) }
    var feedback by remember(userId) { mutableStateOf<Pair<String, Boolean>?>(null) }

    suspend fun reload() {
        loading = true
        loadError = false
        try {
            snapshot = MembershipController.loadSnapshot()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(userId) { reload() }

    suspend fun applyOutcome(outcome: MembershipPurchaseOutcome, isRestore: Boolean = false) {
        when (outcome.status) {
            MembershipPurchaseStatus.SUCCESS -> {
                val msg = getString(
                    if (isRestore) Res.string.membership_restore_success
                    else Res.string.membership_purchase_success,
                )
                feedback = msg to false
                reload()
                onMembershipUpdated()
            }
            MembershipPurchaseStatus.CANCELLED ->
                feedback = getString(Res.string.membership_purchase_cancelled) to false
            MembershipPurchaseStatus.UNSUPPORTED_PLATFORM ->
                feedback = getString(Res.string.membership_iap_unsupported) to true
            MembershipPurchaseStatus.IAP_UNAVAILABLE ->
                feedback = getString(Res.string.membership_iap_unavailable) to true
            MembershipPurchaseStatus.NOT_LOGGED_IN_HUAWEI ->
                feedback = getString(Res.string.membership_iap_not_logged_in) to true
            MembershipPurchaseStatus.PRODUCT_NOT_CONFIGURED ->
                feedback = getString(Res.string.membership_product_not_configured) to true
            MembershipPurchaseStatus.CHANNEL_NOT_CONFIGURED ->
                feedback = getString(Res.string.membership_channel_not_configured) to true
            MembershipPurchaseStatus.FAILED ->
                feedback = getString(
                    Res.string.membership_purchase_failed,
                    outcome.message ?: "unknown",
                ) to true
        }
    }

    val busy = busyPlanCode != null || restoring

    SettingsSection(stringResource(Res.string.membership_title)) {
        when {
            loading && snapshot == null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(Res.string.membership_loading),
                        style = StarTheme.typography.caption,
                        color = StarTheme.colors.onSurfaceVariant,
                    )
                }
            }

            loadError && snapshot == null -> {
                Text(
                    text = stringResource(Res.string.membership_load_error),
                    style = StarTheme.typography.caption,
                    color = StarTheme.colors.error,
                )
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { scope.launch { reload() } },
                ) { Text(stringResource(Res.string.retry)) }
            }

            snapshot != null -> {
                val data = snapshot!!
                val sub = data.subscription
                val activePlanName = if (sub != null) {
                    data.plans.firstOrNull { it.code == sub.plan }?.name ?: sub.plan
                } else {
                    stringResource(Res.string.membership_plan_free)
                }
                Text(
                    text = stringResource(Res.string.membership_current_plan, activePlanName),
                    style = StarTheme.typography.body,
                )
                if (sub != null) {
                    Text(
                        text = stringResource(Res.string.membership_expires_at, formatUtcDate(sub.expiresAt)),
                        style = StarTheme.typography.caption,
                        color = StarTheme.colors.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(Res.string.membership_source, localizedSource(sub.source)),
                        style = StarTheme.typography.caption,
                        color = StarTheme.colors.onSurfaceVariant,
                    )
                }

                val paidPlans = data.plans.filter { it.priceCents > 0 }
                paidPlans.forEach { plan ->
                    val storeProduct = plan.huaweiProductId?.let { data.storeProducts[it] }
                    val priceLabel = storeProduct?.localPrice?.takeIf { it.isNotBlank() }
                        ?: stringResource(
                            Res.string.membership_price_yuan,
                            formatCents(plan.priceCents),
                            plan.durationDays,
                        )
                    val bitrateText = if (plan.maxBitrate <= 0) {
                        stringResource(Res.string.membership_bitrate_lossless)
                    } else {
                        stringResource(Res.string.membership_bitrate_kbps, plan.maxBitrate / 1000)
                    }
                    val benefitsText = stringResource(
                        Res.string.membership_benefits,
                        formatStorage(plan.quotaBytes),
                        formatStorage(plan.trafficBytes),
                        bitrateText,
                        plan.maxDevices,
                    )
                    val canBuyHuawei = data.iapSupported && !plan.huaweiProductId.isNullOrBlank()

                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(StarTheme.shapes.card)
                            .border(
                                width = 1.dp,
                                color = StarTheme.colors.outline.copy(alpha = 0.7f),
                                shape = StarTheme.shapes.card,
                            ),
                        shape = StarTheme.shapes.card,
                        backgroundColor = StarTheme.colors.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(StarTheme.spacing.md),
                            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = plan.name,
                                    style = StarTheme.typography.body,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(StarTheme.spacing.sm))
                                Text(
                                    text = priceLabel,
                                    style = StarTheme.typography.label,
                                    color = StarTheme.colors.primary,
                                )
                            }
                            Text(
                                text = benefitsText,
                                style = StarTheme.typography.caption,
                                color = StarTheme.colors.onSurfaceVariant,
                            )
                            if (data.iapSupported) {
                                if (canBuyHuawei) {
                                    Button(
                                        enabled = !busy,
                                        modifier = Modifier.fillMaxWidth(),
                                        onClick = {
                                            busyPlanCode = plan.code
                                            feedback = null
                                            scope.launch {
                                                try {
                                                    val outcome = MembershipController.purchaseWithHuaweiIap(plan)
                                                    applyOutcome(outcome)
                                                } finally {
                                                    busyPlanCode = null
                                                }
                                            }
                                        },
                                    ) {
                                        Text(stringResource(Res.string.membership_buy_huawei_iap))
                                    }
                                } else {
                                    Text(
                                        text = stringResource(Res.string.membership_not_configured_tag),
                                        style = StarTheme.typography.caption,
                                        color = StarTheme.colors.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
                                ) {
                                    TextButton(
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            busyPlanCode = plan.code
                                            feedback = null
                                            scope.launch {
                                                try {
                                                    val outcome = MembershipController.purchaseWithExternalChannel(
                                                        plan,
                                                        PaymentChannels.WECHAT,
                                                    )
                                                    applyOutcome(outcome)
                                                } finally {
                                                    busyPlanCode = null
                                                }
                                            }
                                        },
                                    ) { Text(stringResource(Res.string.membership_buy_wechat)) }
                                    TextButton(
                                        enabled = !busy,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            busyPlanCode = plan.code
                                            feedback = null
                                            scope.launch {
                                                try {
                                                    val outcome = MembershipController.purchaseWithExternalChannel(
                                                        plan,
                                                        PaymentChannels.ALIPAY,
                                                    )
                                                    applyOutcome(outcome)
                                                } finally {
                                                    busyPlanCode = null
                                                }
                                            }
                                        },
                                    ) { Text(stringResource(Res.string.membership_buy_alipay)) }
                                }
                            }
                        }
                    }
                }

                if (data.iapSupported) {
                    TextButton(
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            restoring = true
                            feedback = null
                            scope.launch {
                                try {
                                    val outcome = MembershipController.restoreHuaweiPurchases()
                                    applyOutcome(outcome, isRestore = true)
                                } finally {
                                    restoring = false
                                }
                            }
                        },
                    ) {
                        Text(
                            text = stringResource(Res.string.membership_restore_huawei),
                            style = StarTheme.typography.caption,
                        )
                    }
                }

                if (busy) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(Res.string.membership_processing),
                            style = StarTheme.typography.caption,
                            color = StarTheme.colors.onSurfaceVariant,
                        )
                    }
                }

                feedback?.let { (text, isError) ->
                    Text(
                        text = text,
                        style = StarTheme.typography.caption,
                        color = if (isError) StarTheme.colors.error else StarTheme.colors.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun localizedSource(source: String): String = when (source) {
    PaymentChannels.HUAWEI_IAP -> stringResource(Res.string.membership_source_huawei_iap)
    PaymentChannels.WECHAT -> stringResource(Res.string.membership_source_wechat)
    PaymentChannels.ALIPAY -> stringResource(Res.string.membership_source_alipay)
    else -> stringResource(Res.string.membership_source_manual)
}

private fun formatCents(cents: Int): String {
    val yuan = cents / 100
    val rem = cents % 100
    return if (rem == 0) yuan.toString() else "$yuan.${rem.toString().padStart(2, '0')}"
}

private fun formatStorage(bytes: Long): String {
    val gb = 1024L * 1024 * 1024
    val mb = 1024L * 1024
    return when {
        bytes >= gb -> "${bytes / gb} GB"
        bytes >= mb -> "${bytes / mb} MB"
        else -> "$bytes B"
    }
}

private fun formatUtcDate(epochMillis: Long): String {
    var days = epochMillis / 86_400_000L
    var rem = epochMillis % 86_400_000L
    if (rem < 0) {
        rem += 86_400_000L
        days -= 1
    }
    val z = days + 719_468L
    val era = (if (z >= 0) z else z - 146_096L) / 146_097L
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1_460L + doe / 36_524L - doe / 146_096L) / 365L
    val y = yoe + era * 400L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = doy - (153L * mp + 2L) / 5L + 1L
    val m = if (mp < 10L) mp + 3L else mp - 9L
    val year = if (m <= 2L) y + 1L else y
    fun pad(v: Long) = if (v < 10L) "0$v" else v.toString()
    return "$year-${pad(m)}-${pad(d)}"
}
