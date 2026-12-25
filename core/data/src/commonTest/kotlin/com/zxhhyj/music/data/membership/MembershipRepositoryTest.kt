package com.zxhhyj.music.data.membership

import com.zxhhyj.music.platform.IapProductInfo
import com.zxhhyj.music.platform.IapProductQuery
import com.zxhhyj.music.platform.IapPurchaseResult
import com.zxhhyj.music.platform.InAppPurchaseGateway
import com.zxhhyj.music.protocol.music.CreateOrderResponse
import com.zxhhyj.music.protocol.music.HuaweiIapOrderParamsDto
import com.zxhhyj.music.protocol.music.OrderDto
import com.zxhhyj.music.protocol.music.PaymentChannels
import com.zxhhyj.music.protocol.music.PlanDto
import com.zxhhyj.music.protocol.music.RestoreHuaweiIapResponse
import com.zxhhyj.music.protocol.music.SubscriptionDto
import com.zxhhyj.music.protocol.music.VerifyHuaweiIapResponse
import com.zxhhyj.starmusic.cloud.CloudHttpException
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MembershipRepositoryTest {

    private val goPlan = PlanDto(
        code = "go",
        name = "Go",
        priceCents = 500,
        quotaBytes = 5L shl 30,
        trafficBytes = 20L shl 30,
        maxDevices = 3,
        allowStream = true,
        maxBitrate = 320_000,
        allowDownload = true,
        durationDays = 30,
        huaweiProductId = "star_music_go_30d",
        huaweiProductType = "non_renewable",
    )

    private class FakeGateway(
        override val isSupported: Boolean = true,
        var envResult: Result<Unit> = Result.success(Unit),
        var purchaseResult: IapPurchaseResult = IapPurchaseResult.Cancelled,
        var ownedPurchases: List<String> = emptyList(),
    ) : InAppPurchaseGateway {
        val finishedCalls = mutableListOf<Triple<String, String, String>>()

        override suspend fun checkEnvironment(): Result<Unit> = envResult

        override suspend fun queryProducts(queries: List<IapProductQuery>): Result<List<IapProductInfo>> =
            Result.success(
                queries.map {
                    IapProductInfo(
                        productId = it.productId,
                        name = "Go 30d",
                        description = "desc",
                        localPrice = "¥5.00",
                        microPrice = 5_000_000L,
                        currency = "CNY",
                    )
                },
            )

        override suspend fun createPurchase(
            productId: String,
            productType: String,
            developerPayload: String,
        ): IapPurchaseResult = purchaseResult

        override suspend fun finishPurchase(
            productType: String,
            purchaseToken: String,
            purchaseOrderId: String,
        ): Result<Unit> {
            finishedCalls += Triple(productType, purchaseToken, purchaseOrderId)
            return Result.success(Unit)
        }

        override suspend fun queryPurchases(
            productTypes: List<String>,
            includeEntitlements: Boolean,
        ): Result<List<String>> = Result.success(ownedPurchases)
    }

    private class FakeApi(
        var plansList: List<PlanDto> = emptyList(),
        var currentSub: SubscriptionDto? = null,
        var onCreateOrder: (String, String) -> CreateOrderResponse = { _, _ -> error("unexpected") },
        var onVerify: (String, String) -> VerifyHuaweiIapResponse = { _, _ -> error("unexpected") },
        var onRestore: (List<String>) -> RestoreHuaweiIapResponse = { error("unexpected") },
    ) : MembershipApi {
        override suspend fun plans(): List<PlanDto> = plansList
        override suspend fun subscription(): SubscriptionDto? = currentSub
        override suspend fun createOrder(plan: String, channel: String): CreateOrderResponse =
            onCreateOrder(plan, channel)
        override suspend fun verifyHuaweiIap(orderId: String, purchaseData: String): VerifyHuaweiIapResponse =
            onVerify(orderId, purchaseData)
        override suspend fun restoreHuaweiIap(purchases: List<String>): RestoreHuaweiIapResponse =
            onRestore(purchases)
    }

    @Test
    fun huaweiIapPurchaseCreatesOrderVerifiesAndFinishesPurchase() = runTest {
        val gw = FakeGateway(
            purchaseResult = IapPurchaseResult.Success("""{"jwsPurchaseOrder":"h.p.s"}"""),
        )
        val sub = SubscriptionDto("go", 1000L, 2_593_000L, PaymentChannels.HUAWEI_IAP)
        val api = FakeApi(
            plansList = listOf(goPlan),
            onCreateOrder = { plan, channel ->
                assertEquals("go", plan)
                assertEquals(PaymentChannels.HUAWEI_IAP, channel)
                CreateOrderResponse(
                    order = OrderDto("ord_1", "go", 500, "CNY", PaymentChannels.HUAWEI_IAP, null, "created", 30, 1000L),
                    huaweiIap = HuaweiIapOrderParamsDto("star_music_go_30d", "non_renewable", "ord_1"),
                )
            },
            onVerify = { orderId, purchaseData ->
                assertEquals("ord_1", orderId)
                assertTrue("jwsPurchaseOrder" in purchaseData)
                VerifyHuaweiIapResponse(
                    order = OrderDto("ord_1", "go", 500, "CNY", PaymentChannels.HUAWEI_IAP, "hw_1", "paid", 30, 1000L, 1001L),
                    subscription = sub,
                    purchaseToken = "tok_1",
                    purchaseOrderId = "hw_1",
                    productType = "non_renewable",
                    acknowledged = true,
                )
            },
        )
        val repo = MembershipRepository(gw, api)
        val snapshot = repo.loadSnapshot()
        assertEquals("¥5.00", snapshot.storeProducts["star_music_go_30d"]?.localPrice)

        val outcome = repo.purchasePlanWithHuaweiIap(goPlan)
        assertEquals(MembershipPurchaseStatus.SUCCESS, outcome.status)
        assertEquals("go", outcome.subscription?.plan)
        assertEquals(listOf(Triple("non_renewable", "tok_1", "hw_1")), gw.finishedCalls)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun restorePurchasesExtractsTokenAndCallsFinishPurchase() = runTest {
        val payloadJson = """{"purchaseOrderId":"hw_2","purchaseToken":"tok_2","productType":3}"""
        val payloadB64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(payloadJson.encodeToByteArray())
        val purchaseData = """{"jwsPurchaseOrder":"hdr.$payloadB64.sig"}"""
        val gw = FakeGateway(ownedPurchases = listOf(purchaseData))
        val sub = SubscriptionDto("go", 1000L, 2_593_000L, PaymentChannels.HUAWEI_IAP)
        val api = FakeApi(
            onRestore = { list ->
                assertEquals(listOf(purchaseData), list)
                RestoreHuaweiIapResponse(
                    restoredOrders = listOf(
                        OrderDto("ord_2", "go", 500, "CNY", PaymentChannels.HUAWEI_IAP, "hw_2", "paid", 30, 1000L, 1001L),
                    ),
                    subscription = sub,
                )
            },
        )
        val repo = MembershipRepository(gw, api)
        val outcome = repo.restoreHuaweiPurchases()
        assertEquals(MembershipPurchaseStatus.SUCCESS, outcome.status)
        assertEquals(listOf(Triple("non_renewable", "tok_2", "hw_2")), gw.finishedCalls)
    }

    @Test
    fun externalChannelReturnsChannelNotConfiguredOn503() = runTest {
        val api = FakeApi(
            onCreateOrder = { _, _ -> throw CloudHttpException(503, """{"error":"payment channel is not configured"}""") },
        )
        val repo = MembershipRepository(FakeGateway(isSupported = false), api)
        val outcome = repo.requestExternalOrder(goPlan, PaymentChannels.WECHAT)
        assertEquals(MembershipPurchaseStatus.CHANNEL_NOT_CONFIGURED, outcome.status)
    }
}
