package com.zxhhyj.music.data.membership

import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.platform.IapProductInfo
import com.zxhhyj.music.platform.IapProductQuery
import com.zxhhyj.music.platform.IapPurchaseResult
import com.zxhhyj.music.platform.InAppPurchaseGateway
import com.zxhhyj.music.platform.platformInAppPurchase
import com.zxhhyj.music.protocol.music.PaymentChannels
import com.zxhhyj.music.protocol.music.PlanDto
import com.zxhhyj.music.protocol.music.SubscriptionDto
import com.zxhhyj.starmusic.cloud.CloudHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

enum class MembershipPurchaseStatus {
    SUCCESS,
    CANCELLED,
    UNSUPPORTED_PLATFORM,
    IAP_UNAVAILABLE,
    NOT_LOGGED_IN_HUAWEI,
    CHANNEL_NOT_CONFIGURED,
    PRODUCT_NOT_CONFIGURED,
    FAILED,
}

data class MembershipPurchaseOutcome(
    val status: MembershipPurchaseStatus,
    val subscription: SubscriptionDto? = null,
    val message: String? = null,
)

data class MembershipSnapshot(
    val plans: List<PlanDto>,
    val subscription: SubscriptionDto?,
    val storeProducts: Map<String, IapProductInfo> = emptyMap(),
    val iapSupported: Boolean = false,
)

/**
 * 会员套餐与购买流程协调器（协调服务端订单接口与平台内购通道）。
 */
internal class MembershipRepository(
    private val gateway: InAppPurchaseGateway? = platformInAppPurchase(),
    private val api: MembershipApi = CloudMembershipApi,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val isHuaweiIapSupported: Boolean
        get() = gateway?.isSupported == true

    suspend fun loadSnapshot(): MembershipSnapshot {
        val plans = api.plans()
        val subscription = api.subscription()
        val storeProducts = loadHuaweiProducts(plans)
        return MembershipSnapshot(
            plans = plans,
            subscription = subscription,
            storeProducts = storeProducts,
            iapSupported = isHuaweiIapSupported,
        )
    }

    private suspend fun loadHuaweiProducts(plans: List<PlanDto>): Map<String, IapProductInfo> {
        val gw = gateway ?: return emptyMap()
        if (!gw.isSupported) return emptyMap()
        val queries = plans.mapNotNull { plan ->
            val pid = plan.huaweiProductId?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            IapProductQuery(productId = pid, productType = plan.huaweiProductType)
        }
        if (queries.isEmpty()) return emptyMap()
        return gw.queryProducts(queries)
            .getOrElse { emptyMap<String, IapProductInfo>().let { return emptyMap() } }
            .associateBy { it.productId }
    }

    suspend fun purchasePlanWithHuaweiIap(plan: PlanDto): MembershipPurchaseOutcome {
        val gw = gateway ?: return MembershipPurchaseOutcome(MembershipPurchaseStatus.UNSUPPORTED_PLATFORM)
        if (!gw.isSupported) {
            return MembershipPurchaseOutcome(MembershipPurchaseStatus.UNSUPPORTED_PLATFORM)
        }
        val productId = plan.huaweiProductId?.trim()?.takeIf { it.isNotEmpty() }
            ?: return MembershipPurchaseOutcome(MembershipPurchaseStatus.PRODUCT_NOT_CONFIGURED)

        val envCheck = gw.checkEnvironment()
        if (envCheck.isFailure) {
            return MembershipPurchaseOutcome(
                status = MembershipPurchaseStatus.IAP_UNAVAILABLE,
                message = envCheck.exceptionOrNull()?.message,
            )
        }

        val created = try {
            api.createOrder(plan.code, PaymentChannels.HUAWEI_IAP)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: CloudHttpException) {
            return MembershipPurchaseOutcome(
                status = if (http.status == 503) {
                    MembershipPurchaseStatus.PRODUCT_NOT_CONFIGURED
                } else {
                    MembershipPurchaseStatus.FAILED
                },
                message = parseServerError(http.body) ?: "HTTP ${http.status}",
            )
        } catch (e: Exception) {
            return MembershipPurchaseOutcome(MembershipPurchaseStatus.FAILED, message = e.message)
        }

        val iapParams = created.huaweiIap
            ?: return MembershipPurchaseOutcome(MembershipPurchaseStatus.PRODUCT_NOT_CONFIGURED)

        return when (
            val purchase = gw.createPurchase(
                productId = iapParams.productId.ifBlank { productId },
                productType = iapParams.productType,
                developerPayload = iapParams.developerPayload,
            )
        ) {
            IapPurchaseResult.Cancelled -> MembershipPurchaseOutcome(MembershipPurchaseStatus.CANCELLED)
            is IapPurchaseResult.NotLoggedIn ->
                MembershipPurchaseOutcome(MembershipPurchaseStatus.NOT_LOGGED_IN_HUAWEI, message = purchase.message)
            is IapPurchaseResult.AlreadyOwned -> {
                // 已拥有/存在未完结订单时，自动走一次恢复补发流程
                val restored = restoreHuaweiPurchases()
                if (restored.status == MembershipPurchaseStatus.SUCCESS) restored
                else MembershipPurchaseOutcome(MembershipPurchaseStatus.FAILED, message = purchase.message)
            }
            is IapPurchaseResult.Failed ->
                MembershipPurchaseOutcome(MembershipPurchaseStatus.FAILED, message = purchase.message)
            is IapPurchaseResult.Success -> verifyAndFinish(created.order.id, purchase.purchaseData, gw)
        }
    }

    private suspend fun verifyAndFinish(
        orderId: String,
        purchaseData: String,
        gw: InAppPurchaseGateway,
    ): MembershipPurchaseOutcome {
        val verified = try {
            api.verifyHuaweiIap(orderId, purchaseData)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: CloudHttpException) {
            return MembershipPurchaseOutcome(
                status = MembershipPurchaseStatus.FAILED,
                message = parseServerError(http.body) ?: "HTTP ${http.status}",
            )
        } catch (e: Exception) {
            return MembershipPurchaseOutcome(MembershipPurchaseStatus.FAILED, message = e.message)
        }

        // 服务端已发货，立即调用 finishPurchase 完成华为闭环（即使失败也不会影响已落库的权益）
        gw.finishPurchase(
            productType = verified.productType,
            purchaseToken = verified.purchaseToken,
            purchaseOrderId = verified.purchaseOrderId,
        )

        return MembershipPurchaseOutcome(
            status = MembershipPurchaseStatus.SUCCESS,
            subscription = verified.subscription,
        )
    }

    suspend fun restoreHuaweiPurchases(): MembershipPurchaseOutcome {
        val gw = gateway ?: return MembershipPurchaseOutcome(MembershipPurchaseStatus.UNSUPPORTED_PLATFORM)
        if (!gw.isSupported) {
            return MembershipPurchaseOutcome(MembershipPurchaseStatus.UNSUPPORTED_PLATFORM)
        }
        val rawPurchases = gw.queryPurchases(
            productTypes = listOf("non_renewable", "consumable", "auto_renewable"),
            includeEntitlements = true,
        ).getOrElse { error ->
            return MembershipPurchaseOutcome(MembershipPurchaseStatus.FAILED, message = error.message)
        }
        if (rawPurchases.isEmpty()) {
            val currentSub = runCatching { api.subscription() }.getOrNull()
            return MembershipPurchaseOutcome(MembershipPurchaseStatus.SUCCESS, subscription = currentSub)
        }

        val restored = try {
            api.restoreHuaweiIap(rawPurchases)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: CloudHttpException) {
            return MembershipPurchaseOutcome(
                status = MembershipPurchaseStatus.FAILED,
                message = parseServerError(http.body) ?: "HTTP ${http.status}",
            )
        } catch (e: Exception) {
            return MembershipPurchaseOutcome(MembershipPurchaseStatus.FAILED, message = e.message)
        }

        // 对已恢复凭证尝试逐一调用 finishPurchase 清理华为未完结队列
        val paidTxns = restored.restoredOrders.mapNotNull { it.channelTxn }.toSet()
        for (rawPurchase in rawPurchases) {
            val finishArgs = extractHuaweiFinishArgs(rawPurchase) ?: continue
            if (paidTxns.isEmpty() || finishArgs.purchaseOrderId in paidTxns) {
                gw.finishPurchase(
                    productType = finishArgs.productType,
                    purchaseToken = finishArgs.purchaseToken,
                    purchaseOrderId = finishArgs.purchaseOrderId,
                )
            }
        }

        return MembershipPurchaseOutcome(
            status = MembershipPurchaseStatus.SUCCESS,
            subscription = restored.subscription,
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun extractHuaweiFinishArgs(rawPurchaseData: String): HuaweiFinishArgs? = runCatching {
        val root = json.parseToJsonElement(rawPurchaseData).jsonObject
        val jws = (root["jwsPurchaseOrder"] as? JsonPrimitive)?.content ?: return null
        val parts = jws.split('.')
        if (parts.size != 3) return null
        val payloadBytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(parts[1])
        val payload = json.parseToJsonElement(payloadBytes.decodeToString()).jsonObject
        val token = (payload["purchaseToken"] as? JsonPrimitive)?.content ?: return null
        val orderId = (payload["purchaseOrderId"] as? JsonPrimitive)?.content ?: return null
        val typeInt = (payload["productType"] as? JsonPrimitive)?.intOrNull
            ?: (payload["type"] as? JsonPrimitive)?.intOrNull
        val productType = when (typeInt) {
            0 -> "consumable"
            2 -> "auto_renewable"
            else -> "non_renewable"
        }
        HuaweiFinishArgs(productType, token, orderId)
    }.getOrNull()

    private data class HuaweiFinishArgs(
        val productType: String,
        val purchaseToken: String,
        val purchaseOrderId: String,
    )

    suspend fun requestExternalOrder(plan: PlanDto, channel: String): MembershipPurchaseOutcome {
        return try {
            api.createOrder(plan.code, channel)
            MembershipPurchaseOutcome(MembershipPurchaseStatus.CHANNEL_NOT_CONFIGURED)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (http: CloudHttpException) {
            MembershipPurchaseOutcome(
                status = if (http.status == 503) {
                    MembershipPurchaseStatus.CHANNEL_NOT_CONFIGURED
                } else {
                    MembershipPurchaseStatus.FAILED
                },
                message = parseServerError(http.body) ?: "HTTP ${http.status}",
            )
        } catch (e: Exception) {
            MembershipPurchaseOutcome(MembershipPurchaseStatus.FAILED, message = e.message)
        }
    }

    private fun parseServerError(body: String): String? =
        runCatching { json.decodeFromString(ApiErrorBody.serializer(), body).error }.getOrNull()

    @Serializable
    private data class ApiErrorBody(val error: String? = null)
}

internal interface MembershipApi {
    suspend fun plans(): List<PlanDto>
    suspend fun subscription(): SubscriptionDto?
    suspend fun createOrder(plan: String, channel: String): com.zxhhyj.music.protocol.music.CreateOrderResponse
    suspend fun verifyHuaweiIap(orderId: String, purchaseData: String): com.zxhhyj.music.protocol.music.VerifyHuaweiIapResponse
    suspend fun restoreHuaweiIap(purchases: List<String>): com.zxhhyj.music.protocol.music.RestoreHuaweiIapResponse
}

private object CloudMembershipApi : MembershipApi {
    override suspend fun plans(): List<PlanDto> = StarMusicCloudApi.plans().plans
    override suspend fun subscription(): SubscriptionDto? = StarMusicCloudApi.subscription().subscription
    override suspend fun createOrder(plan: String, channel: String) = StarMusicCloudApi.createOrder(plan, channel)
    override suspend fun verifyHuaweiIap(orderId: String, purchaseData: String) =
        StarMusicCloudApi.verifyHuaweiIap(orderId, purchaseData)
    override suspend fun restoreHuaweiIap(purchases: List<String>) =
        StarMusicCloudApi.restoreHuaweiIap(purchases)
}
