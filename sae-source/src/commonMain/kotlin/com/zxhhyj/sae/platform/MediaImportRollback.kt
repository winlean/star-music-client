package com.zxhhyj.sae.platform

/** 扫描失败时仅撤回本次新增根，不影响已有或其它操作添加的根。 / Rolls back only roots introduced by this import when scanning fails, preserving existing and unrelated additions. */
fun interface MediaImportRollback {
    suspend fun rollback()
}
