package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.domain.playback.PlayerTimerManager
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.eq
import com.zxhhyj.music.resources.audio_path
import com.zxhhyj.music.resources.ic_material_speaker
import com.zxhhyj.music.resources.ic_material_equalizer
import com.zxhhyj.music.resources.ic_material_lyrics
import com.zxhhyj.music.resources.ic_material_timer
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.timer
import com.zxhhyj.music.ui.format.toTimeString
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SheetDestination

private const val EQUALIZER_ACTION_ID = "audio.equalizer"

/** 播放菜单条目；均衡器仅在播放器提供均衡器时加入。 / Player menu entries; the equalizer is added only when the player provides one. */
internal fun playerMenuActions(
    equalizerAvailable: Boolean,
    audioPathAvailable: Boolean,
): List<PlayerMenuAction> = buildList<PlayerMenuAction> {
    add(
        PlayerMenuAction(
            id = "playback.timer",
            target = PlayerMenuTarget.OpenSheet(SheetDestination.Timer),
            group = 0,
            title = Res.string.timer,
            icon = Res.drawable.ic_material_timer,
            summary = {
                if (PlayerTimerManager.currentTimerType == PlayerTimerManager.TimerType.Off) null
                else PlayerTimerManager.currentRemainingTime.toTimeString()
            },
        ),
    )
    add(
        PlayerMenuAction(
            id = "playback.lyrics",
            target = PlayerMenuTarget.OpenPage(ScreenDestination.Lyric),
            group = 1,
            title = Res.string.lyric,
            icon = Res.drawable.ic_material_lyrics,
        ),
    )
    if (audioPathAvailable) {
        add(
            PlayerMenuAction(
                id = "audio.path",
                target = PlayerMenuTarget.OpenPage(ScreenDestination.AudioOutput),
                group = 1,
                title = Res.string.audio_path,
                icon = Res.drawable.ic_material_speaker,
            ),
        )
    }
    if (equalizerAvailable) {
        add(
            PlayerMenuAction(
                id = EQUALIZER_ACTION_ID,
                target = PlayerMenuTarget.ReplaceWithSheet(SheetDestination.Equalizer),
                group = 1,
                title = Res.string.eq,
                icon = Res.drawable.ic_material_equalizer,
            ),
        )
    }
}
