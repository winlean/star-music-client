package com.zxhhyj.music

import android.app.Application
import com.zxhhyj.music.app.service.StarMusicService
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
        initializeAndroidApp(this) { StarMusicService.start(this) }
    }
}
