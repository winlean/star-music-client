package com.zxhhyj.music.ui.screen.medialib

import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.music.platform.MediaFilePicker
import com.zxhhyj.music.platform.MediaFilePickerKind
import com.zxhhyj.music.platform.MediaFilePickerResult
import com.zxhhyj.sae.platform.MediaImportRollback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

sealed interface LocalMediaImportResult {
    data object Imported : LocalMediaImportResult
    data object Cancelled : LocalMediaImportResult
    data object Busy : LocalMediaImportResult
    data class Failure(val message: String) : LocalMediaImportResult
}

/** 串行化选择与增量提交；取消选择时保持现状。/ Serializes picking and incremental commits; picker cancellation leaves the library untouched. */
class LocalMediaImportController(
    private val picker: MediaFilePicker,
    private val savePaths: suspend (List<String>) -> MediaImportRollback,
    private val commitSelection: suspend (List<String>) -> ProviderResult<Unit>,
) {
    val supportedKinds: Set<MediaFilePickerKind> get() = picker.supportedKinds
    private val mutex = Mutex()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()

    suspend fun importMedia(kind: MediaFilePickerKind, title: String): LocalMediaImportResult {
        if (kind !in supportedKinds) return LocalMediaImportResult.Failure("Unsupported local import mode")
        if (!mutex.tryLock()) return LocalMediaImportResult.Busy
        _busy.value = true
        var change: MediaImportRollback? = null
        // 导入失败回滚必须尽力完成，不能因调用方取消留下半导入状态；此处置于显式失败分支，不属于 finally/catch 调用栈。
        // The failed-import rollback must best-effort finish even if the caller is cancelled; it runs on an explicit failure branch outside a finally/catch stack.
        @Suppress("level:nonCancellableCleanup")
        suspend fun failure(message: String): LocalMediaImportResult.Failure {
            val rollback = change
            change = null
            return try {
                withContext(NonCancellable) { rollback?.rollback() }
                LocalMediaImportResult.Failure(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LocalMediaImportResult.Failure("$message; unable to restore import roots: ${e.message}")
            }
        }
        try {
            when (val selection = picker.pick(kind, title)) {
                MediaFilePickerResult.Cancelled -> return LocalMediaImportResult.Cancelled
                is MediaFilePickerResult.Failure -> return LocalMediaImportResult.Failure(selection.message)
                is MediaFilePickerResult.Selected -> {
                    if (selection.paths.isEmpty() || selection.paths.any { it.isBlank() }) {
                        return LocalMediaImportResult.Failure("The file picker returned no usable paths")
                    }
                    val paths = selection.paths.distinct()
                    change = savePaths(paths)
                    return when (val result = commitSelection(paths)) {
                        is ProviderResult.Success -> {
                            change = null
                            LocalMediaImportResult.Imported
                        }
                        is ProviderResult.Failure -> failure(result.error.message)
                    }
                }
            }
        } catch (e: CancellationException) {
            try {
                withContext(NonCancellable) { change?.rollback() }
            } catch (rollbackCancelled: CancellationException) {
                e.addSuppressed(rollbackCancelled)
                throw e
            } catch (rollbackFailure: Exception) {
                e.addSuppressed(rollbackFailure)
                throw e
            }
            throw e
        } catch (e: Exception) {
            return failure(e.message ?: "Unable to import local media")
        } finally {
            _busy.value = false
            mutex.unlock()
        }
    }
}
