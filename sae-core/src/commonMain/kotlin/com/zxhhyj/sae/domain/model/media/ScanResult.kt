package com.zxhhyj.sae.domain.model.media

/** 一次扫描或索引导入的结果；取消始终通过协程传播。 / Outcome of a scan or index import; cancellation always propagates through the coroutine. */
sealed interface ScanResult {
    data class Committed(val report: ScanReport) : ScanResult
    data class Rejected(val reason: ScanRejection) : ScanResult
    data class Failed(val error: ScanError) : ScanResult
    data object Busy : ScanResult
}

/** 未执行索引提交的原因。 / Why no index commit was attempted. */
enum class ScanRejection {
    SOURCE_NOT_FOUND,
    SOURCE_DISABLED,
    SOURCE_CHANGED,
    PROVIDER_UNAVAILABLE,
    NO_ITEMS,
    INVALID_ITEMS,
}

/** 区分媒体源读取错误与索引提交阶段错误。 / Distinguishes provider reads from failures in the index commit phase. */
sealed interface ScanError {
    val message: String

    data class Provider(val error: ProviderError) : ScanError {
        override val message: String get() = error.message
    }

    data class IndexWrite(val cause: Throwable) : ScanError {
        override val message: String get() = cause.message ?: "Media index write failed"
    }
}

/** 此次扫描快照或增量导入实际提交的音轨数。 / Number of tracks committed by this scan snapshot or incremental import. */
data class ScanReport(val sourceId: String, val itemCount: Int)

/** 一个源在批量扫描中的结果。 / Outcome for one source in a batch. */
data class SourceScanResult(val sourceId: String, val result: ScanResult)

/** 批量扫描开始时配置的各源结果，按配置顺序排列。 / Outcomes for sources configured when the batch started, in configuration order. */
data class BatchScanReport(val results: List<SourceScanResult>)
