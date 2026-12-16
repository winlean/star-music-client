package com.zxhhyj.sae.platform

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 恢复系统已持久化的 URI 读授权。仅在本进程缓存成功激活的根；失败或取消可以重试。
 * Restores persisted read grants, caching only successfully activated roots for this process.
 * The platform remains responsible for checking and granting access.
 */
class LocalUriGrantRestorer(
    private val activateUris: suspend (List<String>) -> List<String>,
    private val openUri: suspend (String) -> String?,
) {
    private val lock = Mutex()
    private val activated = mutableSetOf<String>()

    /** Returns roots that could not be activated; newly picked roots can be rechecked. */
    suspend fun restore(roots: List<String>, force: Boolean = false): List<String> =
        restoreAttempt(roots, force).missing

    /**
     * 首次直接播放/读取标签时也恢复授权，不依赖先扫描。目录授权必须使用原始根 URI，而不是子文件 URI。
     * Restore grants even when opening an indexed track before any scan. Folder grants belong to the
     * original picked root URI, not the individual descendant file.
     */
    suspend fun openSavedPath(uri: String, roots: List<String>): String? {
        if (uri.isBlank()) return null
        val matchingRoots = roots.filter { root ->
            root.isNotBlank() && (uri == root || uri.startsWith(root.trimEnd('/') + "/"))
        }
        // Legacy/canonicalized entries might not match a recorded root verbatim. Only ask the OS
        // to restore existing grants, never request broader access or translate to raw file paths.
        val candidates = matchingRoots.ifEmpty { roots + uri }
        val attempt = restoreAttempt(candidates, force = false)
        openUri(uri)?.let { return it }

        // A previously active grant can become stale. Recheck only the roots skipped above and
        // retry the open once; failed activations themselves are never cached.
        if (attempt.cached.isEmpty()) return null
        restoreAttempt(attempt.cached, force = true)
        return openUri(uri)
    }

    private data class RestoreAttempt(val missing: List<String>, val cached: List<String>)

    private suspend fun restoreAttempt(roots: List<String>, force: Boolean): RestoreAttempt = lock.withLock {
        val unique = roots.filter(String::isNotBlank).distinct()
        val pending = if (force) unique else unique.filterNot { it in activated }
        val cached = if (force) emptyList() else unique.filter { it in activated }
        if (pending.isEmpty()) return@withLock RestoreAttempt(emptyList(), cached)

        // Do not preserve a stale success if a forced refresh fails or is cancelled.
        activated.removeAll(pending.toSet())
        val missing = activateUris(pending).toSet()
        activated.addAll(pending.filterNot { it in missing })
        RestoreAttempt(pending.filter { it in missing }, cached)
    }
}
