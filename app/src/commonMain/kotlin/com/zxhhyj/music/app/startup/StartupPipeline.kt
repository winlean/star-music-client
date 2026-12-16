package com.zxhhyj.music.app.startup

import kotlinx.coroutines.CancellationException

/** 一个启动步骤：名称用于日志与完成信号路由。 / One startup step; the name is used for logs and readiness routing. */
class StartupStep(
    val name: String,
    val run: suspend () -> Unit,
)

/** Settings must load successfully before dependent tasks; other startup failures remain isolated. */
class StartupPipeline(private val steps: List<StartupStep>) {

    suspend fun run(
        onCompleted: (StartupStep) -> Unit = {},
        onFailed: (StartupStep, Throwable) -> Unit = { _, _ -> },
    ) {
        for (step in steps) {
            try {
                step.run()
                onCompleted(step)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onFailed(step, e)
                if (step.name == SETTINGS) throw e
            }
        }
    }

    companion object {
        const val SETTINGS = "settings"
        const val LIBRARY = "library"
        const val MEDIA_INDEX = "media-index"
        const val AUTH = "auth"
        const val PLAYBACK = "playback"
    }
}
