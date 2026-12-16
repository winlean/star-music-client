package com.zxhhyj.music.domain.settings

/** 歌曲排序方式；领域层定义，UI 与 data 共同引用。 / Song sort order shared by data and UI layers. */
enum class SongSortEnum {
    SONG_NAME,
    SONG_DURATION,
    SINGER_NAME,
    DATE_MODIFIED,
}
