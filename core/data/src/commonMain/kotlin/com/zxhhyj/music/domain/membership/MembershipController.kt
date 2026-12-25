package com.zxhhyj.music.domain.membership

import com.zxhhyj.music.data.membership.MembershipPurchaseOutcome
import com.zxhhyj.music.data.membership.MembershipRepository
import com.zxhhyj.music.data.membership.MembershipSnapshot
import com.zxhhyj.music.protocol.music.PlanDto

/**
 * 会员套餐与购买的领域入口；UI 只依赖本控制器，不直接依赖 data 层或平台桥接。
 */
object MembershipController {
    private val repository by lazy { MembershipRepository() }

    val isHuaweiIapSupported: Boolean
        get() = repository.isHuaweiIapSupported

    suspend fun loadSnapshot(): MembershipSnapshot = repository.loadSnapshot()

    suspend fun purchaseWithHuaweiIap(plan: PlanDto): MembershipPurchaseOutcome =
        repository.purchasePlanWithHuaweiIap(plan)

    suspend fun restoreHuaweiPurchases(): MembershipPurchaseOutcome =
        repository.restoreHuaweiPurchases()

    suspend fun purchaseWithExternalChannel(plan: PlanDto, channel: String): MembershipPurchaseOutcome =
        repository.requestExternalOrder(plan, channel)
}
