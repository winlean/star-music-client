package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.component.MusicMenuSheet

@Composable
internal fun MusicMenuList(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    MusicMenuSheet(title, subtitle, leading, trailing) {
        MusicLazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            content = content,
        )
    }
}
