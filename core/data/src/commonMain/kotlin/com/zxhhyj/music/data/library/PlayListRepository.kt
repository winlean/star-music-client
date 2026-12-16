package com.zxhhyj.music.data.library

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.decodeSongKey
import com.zxhhyj.music.domain.model.song.encodeSongKey
import com.zxhhyj.music.domain.model.song.storageKey
import kotlin.random.Random

/** 从库快照读取歌单并异步持久化编辑。/ Reads playlists from the library snapshot and persists edits asynchronously. */
object PlayListRepository {

    val playList: List<PlayListBean> get() = libraryData.playList

    private val editor = PlaylistEditor({ playList }, { libraryData.updatePlaylists(it) })

    fun saveGenerated(name: String, songs: List<SongBean>): PlayListBean = editor.saveGenerated(name, songs)

    fun create(name: String, songs: List<SongBean> = emptyList()): PlayListBean = editor.create(name, songs)

    fun addSongs(uuid: String, songs: List<SongBean>): Int = editor.addSongs(uuid, songs)

    fun removeSongs(uuid: String, songs: List<SongBean>): Int = editor.removeSongs(uuid, songs)

    fun rename(uuid: String, name: String) = editor.rename(uuid, name)

    fun removeReference(uuid: String, key: String, occurrence: Int) = editor.removeReference(uuid, key, occurrence)

    fun remove(uuid: String) = editor.remove(uuid)
}

/** 每次编辑从当前快照计算一次更新。/ Computes a single update from the current snapshot for each edit. */
class PlaylistEditor(
    private val read: () -> List<PlayListBean>,
    private val write: (List<PlayListBean>) -> Unit,
) {
    /** 同名生成歌单在原位置覆盖，否则在末尾创建。/ Replaces a generated playlist in place by name, or appends a new one. */
    fun saveGenerated(name: String, songs: List<SongBean>): PlayListBean {
        require(songs.isNotEmpty()) { "AI playlist is empty" }
        val snapshot = read()
        val keys = songs.map(SongBean::storageKey).distinct()
        val index = snapshot.indexOfFirst { it.name == name }
        if (index < 0) {
            return PlayListBean(randomUuid(), name, keys).also { write(snapshot + it) }
        }
        val current = snapshot[index]
        val updated = current.copy(songDataList = keys)
        if (updated != current) write(snapshot.toMutableList().apply { this[index] = updated })
        return updated
    }

    fun create(name: String, songs: List<SongBean>): PlayListBean {
        val snapshot = read()
        val current = snapshot.firstOrNull { it.name == name }
        val keys = appendSongs(current?.songDataList.orEmpty(), songs)
        if (current == null) {
            return PlayListBean(randomUuid(), name, keys).also { write(snapshot + it) }
        }
        val updated = current.copy(songDataList = keys)
        if (updated != current) moveToEnd(snapshot, updated)
        return updated
    }

    fun addSongs(uuid: String, songs: List<SongBean>): Int {
        if (songs.isEmpty()) return 0
        val (before, after) = edit(uuid) { it.copy(songDataList = appendSongs(it.songDataList, songs)) } ?: return 0
        return after.songDataList.size - before.songDataList.size
    }

    fun removeSongs(uuid: String, songs: List<SongBean>): Int {
        if (songs.isEmpty()) return 0
        val remaining = songs.groupingBy(SongBean::storageKey).eachCount().toMutableMap()
        val (before, after) = edit(uuid) { current ->
            val keys = current.songDataList.filter { stored ->
                val key = stored.canonicalSongKey()
                val count = remaining[key] ?: return@filter true
                if (count == 1) remaining.remove(key) else remaining[key] = count - 1
                false
            }
            current.copy(songDataList = keys)
        } ?: return 0
        return before.songDataList.size - after.songDataList.size
    }

    fun rename(uuid: String, name: String) {
        edit(uuid) { it.copy(name = name) }
    }

    fun removeReference(uuid: String, key: String, occurrence: Int) {
        if (occurrence < 0) return
        edit(uuid) { current ->
            var seen = 0
            val index = current.songDataList.indexOfFirst { it == key && seen++ == occurrence }
            if (index < 0) current else current.copy(
                songDataList = current.songDataList.toMutableList().apply { removeAt(index) },
            )
        }
    }

    fun remove(uuid: String) {
        val snapshot = read()
        val updated = snapshot.filterNot { it.uuid == uuid }
        if (updated.size != snapshot.size) write(updated)
    }

    private inline fun edit(
        uuid: String,
        transform: (PlayListBean) -> PlayListBean,
    ): Pair<PlayListBean, PlayListBean>? {
        val snapshot = read()
        val current = snapshot.lastOrNull { it.uuid == uuid } ?: return null
        val updated = transform(current)
        if (updated == current) return null
        moveToEnd(snapshot, updated)
        return current to updated
    }

    private fun moveToEnd(snapshot: List<PlayListBean>, updated: PlayListBean) {
        write(snapshot.filterNot { it.uuid == updated.uuid } + updated)
    }

    private fun appendSongs(stored: List<String>, songs: List<SongBean>): List<String> {
        if (songs.isEmpty()) return stored
        val known = stored.mapTo(hashSetOf(), String::canonicalSongKey)
        return stored + songs.map(SongBean::storageKey).filter(known::add)
    }

    private fun randomUuid(): String = buildString {
        append(Random.nextLong().toULong().toString(16))
        append('-')
        append(Random.nextLong().toULong().toString(16))
    }
}

private fun String.canonicalSongKey(): String {
    val (sourceId, itemKey) = decodeSongKey(this)
    return encodeSongKey(sourceId, itemKey)
}
