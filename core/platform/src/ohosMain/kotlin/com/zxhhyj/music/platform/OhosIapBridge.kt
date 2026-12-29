@file:OptIn(ExperimentalForeignApi::class)

package com.zxhhyj.music.platform

import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val OhosIapBridge = OhosRequestBridge()

fun attachIapBridge(invoker: COpaquePointer?) {
    OhosIapBridge.attach(invoker)
}

fun deliverIapResult(requestId: Int, payload: String) {
    OhosIapBridge.complete(requestId, payload)
}

private object OhosInAppPurchaseGateway : InAppPurchaseGateway {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    override val isSupported: Boolean = true

    override suspend fun checkEnvironment(): Result<Unit> {
        val reply = send(IapBridgeRequest(op = "checkEnvironment"))
            ?: return Result.failure(IllegalStateException("HarmonyOS IAP bridge unavailable"))
        return if (reply.status == "ok") {
            Result.success(Unit)
        } else {
            Result.failure(IapBridgeException(reply.code, reply.message ?: "IAP unavailable"))
        }
    }

    override suspend fun queryProducts(queries: List<IapProductQuery>): Result<List<IapProductInfo>> {
        if (queries.isEmpty()) return Result.success(emptyList())
        val reply = send(
            IapBridgeRequest(
                op = "queryProducts",
                queries = queries.map { IapQueryItem(it.productId, it.productType) },
            ),
        ) ?: return Result.failure(IllegalStateException("HarmonyOS IAP bridge unavailable"))
        return if (reply.status == "ok") {
            Result.success(
                reply.products.map {
                    IapProductInfo(
                        productId = it.productId,
                        name = it.name,
                        description = it.description,
                        localPrice = it.localPrice,
                        microPrice = it.microPrice,
                        currency = it.currency,
                    )
                },
            )
        } else {
            Result.failure(IapBridgeException(reply.code, reply.message ?: "queryProducts failed"))
        }
    }

    override suspend fun createPurchase(
        productId: String,
        productType: String,
        developerPayload: String,
    ): IapPurchaseResult {
        val reply = send(
            IapBridgeRequest(
                op = "createPurchase",
                productId = productId,
                productType = productType,
                developerPayload = developerPayload,
            ),
        ) ?: return IapPurchaseResult.Failed(null, "HarmonyOS IAP bridge unavailable")

        return when (reply.status) {
            "ok" -> {
                val data = reply.purchaseData
                if (data.isNullOrBlank()) {
                    IapPurchaseResult.Failed(reply.code, "Empty purchaseData from Huawei IAP")
                } else {
                    IapPurchaseResult.Success(data)
                }
            }
            "cancelled" -> IapPurchaseResult.Cancelled
            "already_owned" -> IapPurchaseResult.AlreadyOwned(reply.message)
            "not_logged_in" -> IapPurchaseResult.NotLoggedIn(reply.message)
            else -> IapPurchaseResult.Failed(reply.code, reply.message ?: "Huawei IAP purchase failed")
        }
    }

    override suspend fun finishPurchase(
        productType: String,
        purchaseToken: String,
        purchaseOrderId: String,
    ): Result<Unit> {
        val reply = send(
            IapBridgeRequest(
                op = "finishPurchase",
                productType = productType,
                purchaseToken = purchaseToken,
                purchaseOrderId = purchaseOrderId,
            ),
        ) ?: return Result.failure(IllegalStateException("HarmonyOS IAP bridge unavailable"))
        return if (reply.status == "ok") {
            Result.success(Unit)
        } else {
            Result.failure(IapBridgeException(reply.code, reply.message ?: "finishPurchase failed"))
        }
    }

    override suspend fun queryPurchases(
        productTypes: List<String>,
        includeEntitlements: Boolean,
    ): Result<List<String>> {
        val reply = send(
            IapBridgeRequest(
                op = "queryPurchases",
                productTypes = productTypes,
                includeEntitlements = includeEntitlements,
            ),
        ) ?: return Result.failure(IllegalStateException("HarmonyOS IAP bridge unavailable"))
        return if (reply.status == "ok") {
            Result.success(reply.purchaseDataList)
        } else {
            Result.failure(IapBridgeException(reply.code, reply.message ?: "queryPurchases failed"))
        }
    }

    private suspend fun send(request: IapBridgeRequest): IapBridgeReply? {
        // Interactive purchases may wait for user confirmation. Never retry a timed-out purchase here.
        val timeoutMs = if (request.op == "createPurchase") 15 * 60_000L else 90_000L
        val raw = OhosIapBridge.call(json.encodeToString(request), timeoutMs) ?: return null
        return runCatching { json.decodeFromString(IapBridgeReply.serializer(), raw) }.getOrNull()
    }
}

class IapBridgeException(val code: Int?, message: String) : Exception(message)

@Serializable
private data class IapBridgeRequest(
    val op: String,
    val queries: List<IapQueryItem> = emptyList(),
    val productId: String? = null,
    val productType: String? = null,
    val developerPayload: String? = null,
    val purchaseToken: String? = null,
    val purchaseOrderId: String? = null,
    val productTypes: List<String> = emptyList(),
    val includeEntitlements: Boolean = true,
)

@Serializable
private data class IapQueryItem(
    val productId: String,
    val productType: String,
)

@Serializable
private data class IapBridgeReply(
    val status: String,
    val code: Int? = null,
    val message: String? = null,
    val products: List<IapProductReply> = emptyList(),
    val purchaseData: String? = null,
    val purchaseDataList: List<String> = emptyList(),
)

@Serializable
private data class IapProductReply(
    val productId: String,
    val name: String = "",
    val description: String = "",
    val localPrice: String = "",
    val microPrice: Long = 0L,
    val currency: String = "CNY",
)

actual fun platformInAppPurchase(): InAppPurchaseGateway? = OhosInAppPurchaseGateway
