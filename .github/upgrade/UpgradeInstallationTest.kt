package com.zxhhyj.music

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import com.zxhhyj.music.app.AppInitializer
import java.io.File
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Launched once against each installed app by android-upgrade.sh. */
class UpgradeInstallationTest {
    @Test
    fun preserveUserData() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val version = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        val marker = File(context.filesDir, "upgrade-baseline")
        val fixture = instrumentation.context.assets.open("CloudAlpha.flac").use { it.readBytes() }
        val activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        try {
            runBlocking {
                withTimeout(120_000L) {
                    AppInitializer.awaitPlaybackReady()
                    when (InstrumentationRegistry.getArguments().getString("upgradePhase")) {
                        "seed" -> {
                            check(version == 2000001L && !marker.exists())
                            UpgradeState.login()
                            UpgradeState.seed(fixture)
                            marker.writeText("seeded")
                        }
                        "verify" -> {
                            check(version == 2000002L && marker.readText() == "seeded")
                            UpgradeState.verify(fixture)
                            marker.writeText("verified")
                        }
                        else -> error("Missing upgrade phase")
                    }
                }
            }
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
