package com.zxhhyj.music

import android.app.Application
import com.zxhhyj.music.app.service.StarMusicService
import com.zxhhyj.music.data.local.database.installPendingAndroidBackupRestore
import kotlin.system.exitProcess

class MainApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread.setDefaultUncaughtExceptionHandler { _, error ->
            error.printStackTrace()
            CrashActivity.startActivity(this, error.stackTraceToString())
            android.os.Process.killProcess(android.os.Process.myPid())
            exitProcess(1)
        }
        // 在启动数据库初始化前原子应用系统恢复的备份快照，避免并发开库竞态。
        runCatching { installPendingAndroidBackupRestore(filesDir) }
            .onFailure { it.printStackTrace() }
        initializeAndroidApp(this) { StarMusicService.start(this) }
    }
}
