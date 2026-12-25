package com.zxhhyj.music.platform

data class IapProductQuery(
    val productId: String,
    val productType: String,
)

data class IapProductInfo(
    val productId: String,
    val name: String,
    val description: String,
    val localPrice: String,
    val microPrice: Long,
    val currency: String,
)

sealed interface IapPurchaseResult {
    data class Success(val purchaseData: String) : IapPurchaseResult
    data object Cancelled : IapPurchaseResult
    data class AlreadyOwned(val message: String? = null) : IapPurchaseResult
    data class NotLoggedIn(val message: String? = null) : IapPurchaseResult
    data class Failed(val code: Int? = null, val message: String) : IapPurchaseResult
}

/**
 * 平台应用内购买网关（HarmonyOS 侧由 ArkTS `@kit.IAPKit` 实现；Android / Web 暂返回 null）。
 */
interface InAppPurchaseGateway {
    val isSupported: Boolean

    suspend fun checkEnvironment(): Result<Unit>

    suspend fun queryProducts(queries: List<IapProductQuery>): Result<List<IapProductInfo>>

    suspend fun createPurchase(
        productId: String,
        productType: String,
        developerPayload: String,
    ): IapPurchaseResult

    suspend fun finishPurchase(
        productType: String,
        purchaseToken: String,
        purchaseOrderId: String,
    ): Result<Unit>

    suspend fun queryPurchases(
        productTypes: List<String>,
        includeEntitlements: Boolean = true,
    ): Result<List<String>>
}

expect fun platformInAppPurchase(): InAppPurchaseGateway?
