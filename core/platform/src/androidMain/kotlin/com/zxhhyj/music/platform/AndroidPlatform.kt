package com.zxhhyj.music.platform

import android.app.Activity
import android.app.Application
import android.os.Bundle

/**
 * Android 平台全局入口。
 *
 * 迁移说明：原工程到处使用 `MainApplication.context`（Application 单例）。
 * KMP 之后 Application 实例由本对象持有，供 `platform` 契约的 actual 实现使用
 * （例如 `createKeyValueStore` 需要 SharedPreferences、`PlatformInfo` 需要 PackageManager）。
 */
object AndroidPlatform {

    /**
     * 在 [MainApplication.onCreate] 里初始化；所有 platform actual 都假设它已经就绪。
     */
    lateinit var application: Application
        private set

    /**
     * 当前处于前台（最近创建/恢复）的 Activity。
     *
     * 用于 `exitApplication()` / `openUrl()` / `openMail()` 等没有 Context 参数的契约实现。
     */
    @Volatile
    private var currentActivity: Activity? = null

    /**
     * 当前 Activity；没有前台 Activity 时返回 null。
     */
    fun activityOrNull(): Activity? = currentActivity

    fun init(application: Application) {
        this.application = application
        application.registerActivityLifecycleCallbacks(object :
            Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                currentActivity = activity
            }

            override fun onActivityStarted(activity: Activity) {
                currentActivity = activity
            }

            override fun onActivityResumed(activity: Activity) {
                currentActivity = activity
            }

            override fun onActivityPaused(activity: Activity) {}

            override fun onActivityStopped(activity: Activity) {}

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

            override fun onActivityDestroyed(activity: Activity) {
                if (currentActivity === activity) {
                    currentActivity = null
                }
            }
        })
    }
}
