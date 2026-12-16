package com.zxhhyj.sae.domain.model.media

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** 媒体源配置。 / Configured media source. */
@Serializable
data class MediaSource(
    val id: String,
    val providerType: String,
    val displayName: String,
    val enabled: Boolean = true,
    val config: JsonObject = JsonObject(emptyMap()),
    val credentialId: String? = null,
)

/** 媒体源同步状态。 / Sync state of one media source. */
@Serializable
data class MediaSourceState(
    val sourceId: String,
    val status: String,
    val cursor: String? = null,
    val lastSyncAtEpochMs: Long = 0L,
    val errorCode: String? = null,
    val errorMessage: String? = null,
)

