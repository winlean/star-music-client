package com.zxhhyj.music

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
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

    @SuppressLint("ResourceAsColor")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StarMusicTheme {
                EdgeToEdgeTransparent()
                AppScaffold(
                    topBar = {
                        AppCenterTopBar(title = { Text(text = stringResource(Res.string.crash_info)) })
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .background(StarTheme.colors.background)
                        .systemBarsPadding()
                        .clipToBounds()
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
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

    /**
     * 透明系统栏（原实现：在 composition 里对 Activity 调用 enableEdgeToEdge(android.R.color.transparent)）。
     */
    @Composable
    private fun EdgeToEdgeTransparent() {
        val activity = LocalContext.current as? ComponentActivity ?: this
        val dark = isSystemInDarkMode
        LaunchedEffect(activity, dark) {
            val style = if (dark) {
                SystemBarStyle.dark(android.R.color.transparent)
            } else {
                SystemBarStyle.light(android.R.color.transparent, android.R.color.transparent)
            }
            activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        }
    }
}
