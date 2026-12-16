package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

import android.os.Environment
import com.zxhhyj.music.platform.AndroidPlatform
import java.io.File

/**
 * 原 `logic/config/FilesDir.kt` 的两个目录常量，迁移为 [platform] 契约的 actual。
 *
 * - `externalStorageDir`（Environment.getExternalStorageDirectory）→ [platformExternalStoragePath]
 * - `coverFilesDir`（getExternalFilesDir("cover-v1")）→ [coverFilesDirPath]
 */
actual val platformExternalStoragePath: String
    get() = Environment.getExternalStorageDirectory().absolutePath

/**
 * 封面缓存目录；外部私有目录不可用时回退到 `cacheDir/cover`。
 * 目录会被自动创建，保证返回值非空且可用。
 */
actual val coverFilesDirPath: String
    get() {
        val context = AndroidPlatform.application
        val dir = context.getExternalFilesDir(COVER_CACHE_DIR_NAME)
            ?: File(context.cacheDir, COVER_CACHE_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir.absolutePath
    }

@Composable
actual fun appFontFamily(): FontFamily? = null
