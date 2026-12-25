@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.zxhhyj.music.platform

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.posix.memcpy
import kotlin.experimental.ExperimentalNativeApi

/**
 * Kotlin ↔ ArkTS 华为 IAP 支付通道（请求/应答）。
 *
 * 与 [OhosMediaBridge] 同一套 NAPI 往返机制：ArkTS 注册 `StarIapBridge` 回调，
 * Kotlin 发起 JSON 请求并等待 `StarIapResult` 异步答复。
 */
internal object OhosIapBridge {
    private val pending = mutableMapOf<Int, CompletableDeferred<String>>()
    private var nextRequestId = 0
    private var invoker: CPointer<CFunction<(Int, CPointer<ByteVar>?) -> Unit>>? = null

    fun attach(pointer: COpaquePointer?) {
        invoker = pointer?.reinterpret()
    }

    fun complete(requestId: Int, payload: String) {
        pending.remove(requestId)?.complete(payload)
    }

    suspend fun call(request: String): String? = withContext(Dispatchers.Main) {
        val submit = invoker ?: return@withContext null
        val requestId = nextRequestId++
        val reply = CompletableDeferred<String>()
        pending[requestId] = reply
        try {
            val payload = request.encodeToByteArray()
            val terminated = ByteArray(payload.size + 1).also { payload.copyInto(it) }
            memScoped {
                val buffer = allocArray<ByteVar>(terminated.size)
                terminated.usePinned { pinned ->
                    memcpy(buffer, pinned.addressOf(0), terminated.size.convert())
                }
                submit(requestId, buffer)
            }
            reply.await()
        } finally {
            pending.remove(requestId)
        }
    }
}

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
        val raw = OhosIapBridge.call(json.encodeToString(request)) ?: return null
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
