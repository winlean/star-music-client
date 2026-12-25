package com.zxhhyj.music

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import com.zxhhyj.ui.basic.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.zxhhyj.music.platform.PlatformEdgeToEdge
import com.zxhhyj.music.platform.enableMusicEdgeToEdge
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.crash_info
import com.zxhhyj.music.ui.theme.StarMusicTheme
import com.zxhhyj.music.ui.theme.isSystemInDarkMode
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.ItemTint
import org.jetbrains.compose.resources.stringResource

/**
 * 崩溃信息页：展示未捕获异常的堆栈。
 */
class CrashActivity : ComponentActivity() {
    companion object {
        const val CRASH_ACTIVITY_KEY = "CRASH_ACTIVITY_KEY"

        /**
         * 启动 CrashActivity
         * @param context 上下文
         * @param log 报错信息
         */
        fun startActivity(context: Context, log: String) {
            context.startActivity(Intent(context, CrashActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(CRASH_ACTIVITY_KEY, log)
            })
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableMusicEdgeToEdge()
        setContent {
            StarMusicTheme {
                PlatformEdgeToEdge(light = !isSystemInDarkMode)
                AppScaffold(
                    topBar = {
                        AppCenterTopBar(title = { Text(text = stringResource(Res.string.crash_info)) })
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .background(StarTheme.colors.background)
                        .safeDrawingPadding()
                        .clipToBounds()
                ) { insets ->
                    MusicLazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = insets) {
                        item {
                            RoundColumn {
                                ItemTint {
                                    Text(text = "${intent.extras?.getString(CRASH_ACTIVITY_KEY)}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

}
