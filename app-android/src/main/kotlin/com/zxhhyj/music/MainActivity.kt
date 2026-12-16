package com.zxhhyj.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.zxhhyj.music.data.library.libraryData
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.app.StarMusicAppContent

/** Android 窗口承载已装配的根界面。 / The Android window hosts the assembled root UI. */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { StarMusicAppContent() }
    }

    override fun onStop() {
        super.onStop()
        // 退到后台时把待写数据落盘，降低进程被回收时丢失最后一次修改的概率。
        // Flush pending writes when backgrounded so process death does not lose the last edit.
        libraryData.flushAsync()
        AppInitializer.flushKeyValueStoresAsync()
    }

}
