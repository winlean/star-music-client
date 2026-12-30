package com.zxhhyj.music.di

import androidx.compose.runtime.snapshotFlow
import com.zxhhyj.music.app.startup.cloudLibraryRestorePending
import com.zxhhyj.music.domain.library.AlbumCatalogRepository
import com.zxhhyj.music.domain.library.AlbumDetailContent
import com.zxhhyj.music.domain.library.AlbumDetailRepository
import com.zxhhyj.music.domain.library.AlbumDetailArtist
import com.zxhhyj.music.domain.library.ArtistCatalogRepository
import com.zxhhyj.music.domain.library.ArtistDetailAlbum
import com.zxhhyj.music.domain.library.ArtistDetailContent
import com.zxhhyj.music.domain.library.ArtistDetailRepository
import com.zxhhyj.music.domain.library.CatalogLoadState
import com.zxhhyj.music.domain.library.LibraryCatalogRepository
import com.zxhhyj.music.domain.library.MediaLibraryRepository
import com.zxhhyj.music.domain.library.MediaLibrarySettingsController
import com.zxhhyj.music.domain.library.MediaPlaybackRepository
import com.zxhhyj.music.domain.library.MediaSourceRepository
import com.zxhhyj.music.domain.library.MediaSearchResults
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.library.SearchRepository
import com.zxhhyj.music.feature.search.impl.SearchHistoryRepository
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.library.MediaLibrarySettingsRepository
import com.zxhhyj.music.domain.library.MediaLibrarySettingsState
import com.zxhhyj.music.domain.library.MediaLibrarySourceRow
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.ui.screen.medialib.localMediaImportBusy
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.music.domain.library.MediaCatalogState
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.PlaylistController
import com.zxhhyj.music.domain.library.PlaylistDetailContent
import com.zxhhyj.music.domain.library.PlaylistDetailRepository
import com.zxhhyj.music.domain.library.MediaReference
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.koin.core.module.Module
import org.koin.dsl.module

/** 把应用级目录状态映射到领域状态。/ Map the app-level catalog state onto the domain state. */
internal fun MediaCatalogState.toDomain(): CatalogLoadState = when (this) {
    MediaCatalogState.Loading -> CatalogLoadState.Loading
    is MediaCatalogState.Ready -> CatalogLoadState.Ready
    is MediaCatalogState.Failed -> CatalogLoadState.Failed(cause.message)
}

private class ControllerMediaSourceRepository : MediaSourceRepository {
    override val catalog = MediaLibraryController.catalog.map { it.toDomain() }

    override val states get() = MediaLibraryController.states
    override val importingLocal get() = localMediaImportBusy

    override fun source(sourceId: String) = MediaLibraryController.currentCatalog.source(sourceId)
    override fun songs(sourceId: String): List<SongBean> = MediaLibraryController.currentCatalog.sourceSongs(sourceId)

    override suspend fun scan(sourceId: String, fullRescan: Boolean): ScanResult =
        MediaLibraryController.scan(sourceId, fullRescan)
    override suspend fun setEnabled(sourceId: String, enabled: Boolean) =
        MediaLibraryController.setSourceEnabled(sourceId, enabled)
    override suspend fun removeSource(sourceId: String) = MediaLibraryController.removeSource(sourceId)
}
// Playlist edits do not reload the media catalog. Notify both screens even when it stays Ready.
internal fun playlistCatalog(
    catalog: Flow<CatalogLoadState> = MediaLibraryController.catalog.map { it.toDomain() },
    readPlaylists: () -> List<PlayListBean> = { PlaylistController.playList },
): Flow<CatalogLoadState> = catalog.combine(snapshotFlow(readPlaylists)) { state, _ -> state }

private class ControllerPlaylistDetailRepository : PlaylistDetailRepository {
    override val catalog = playlistCatalog()

    override fun content(id: String): PlaylistDetailContent? = playlist(id)?.let { playList ->
        PlaylistDetailContent(playList, references(playList))
    }

    override fun playlist(id: String): PlayListBean? =
        PlaylistController.playList.firstOrNull { it.uuid == id }

    override fun references(playList: PlayListBean): List<MediaReference> =
        MediaLibraryController.currentCatalog.references(playList.songDataList)

    override fun removeReference(playList: PlayListBean, key: String, occurrence: Int) =
        PlaylistController.removeReference(playList, key, occurrence)

    override fun retryLoad() = MediaLibraryController.retryLoad()
}
private class ControllerArtistDetailRepository : ArtistDetailRepository {
    override val catalog = MediaLibraryController.catalog.map { it.toDomain() }

    override val sources get() = MediaLibraryController.sources

    override fun content(artistName: String): ArtistDetailContent = ArtistDetailContent(
        songs = songs(artistName),
        albums = MediaLibraryController.currentCatalog.artist(artistName)
            .mapNotNull { it.albumName?.takeIf(String::isNotBlank) }
            .distinct()
            .map { name ->
                val tracks = albumSongs(name)
                ArtistDetailAlbum(name, tracks.firstOrNull()?.coverUrl, tracks.size)
            },
    )

    override fun songs(artistName: String): List<SongBean> = MediaLibraryController.currentCatalog.artist(artistName)
    override fun albumSongs(albumName: String): List<SongBean> =
        MediaLibraryController.currentCatalog.album(albumName)

    override fun retryLoad() = MediaLibraryController.retryLoad()
}
private class ControllerAlbumDetailRepository : AlbumDetailRepository {
    override val catalog = MediaLibraryController.catalog.map { it.toDomain() }

    override val sources get() = MediaLibraryController.sources

    override fun content(albumName: String): AlbumDetailContent = AlbumDetailContent(
        songs = songs(albumName),
        artists = MediaLibraryController.currentCatalog.album(albumName)
            .mapNotNull { it.artistName?.takeIf(String::isNotBlank) }
            .distinct()
            .map { name ->
                val tracks = artistSongs(name)
                AlbumDetailArtist(name, tracks.firstOrNull()?.coverUrl, tracks.size)
            },
    )

    override fun songs(albumName: String): List<SongBean> = MediaLibraryController.currentCatalog.album(albumName)
    override fun artistSongs(artistName: String): List<SongBean> =
        MediaLibraryController.currentCatalog.artist(artistName)

    override fun retryLoad() = MediaLibraryController.retryLoad()
}
private class ControllerLibraryCatalogRepository : LibraryCatalogRepository {
    override val catalog = playlistCatalog()

    override fun playlists() = PlaylistController.playList
    override fun retryLoad() = MediaLibraryController.retryLoad()
}

/** Local songs and restored cached tracks can render immediately, even during remote refresh. */
internal fun MediaCatalogState.browseState(restoringCloud: Boolean): CatalogLoadState =
    if (restoringCloud && this is MediaCatalogState.Ready && catalog.songs.isEmpty()) {
        CatalogLoadState.Loading
    } else toDomain()

private fun currentBrowseState(): CatalogLoadState {
    val pending = cloudLibraryRestorePending.value
    return MediaLibraryController.catalog.value.browseState(pending)
}

private val browseCatalog = MediaLibraryController.catalog.combine(cloudLibraryRestorePending) { _, _ ->
    // Read the latest snapshot on either change, including when restore completed before collection.
    currentBrowseState()
}

private class ControllerAlbumCatalogRepository : AlbumCatalogRepository {
    override val catalog = browseCatalog

    override fun names(): List<String> = MediaLibraryController.currentCatalog.albums.filterNotNull()
    override fun retryLoad() = MediaLibraryController.retryLoad()
}

private class ControllerArtistCatalogRepository : ArtistCatalogRepository {
    override val catalog = browseCatalog

    override fun names(): List<String> = MediaLibraryController.currentCatalog.artists.filterNotNull()
    override fun retryLoad() = MediaLibraryController.retryLoad()
}


private class ControllerMediaLibraryRepository : MediaLibraryRepository {
    override val currentState get() = currentBrowseState()
    override val catalog = browseCatalog

    override fun songs(): List<SongBean> = MediaLibraryController.currentCatalog.songs
    override fun hideSongs(songs: Collection<SongBean>) = MediaLibraryController.addHiddenSongs(songs)
    override fun retryLoad() = MediaLibraryController.retryLoad()
}
private class ControllerSearchRepository : SearchRepository {
    override val catalog = MediaLibraryController.catalog.map { it.toDomain() }

    override fun search(query: String): MediaSearchResults = MediaLibraryController.currentCatalog.search(query)

    override suspend fun searchRemote(query: String): List<SongBean> =
        MediaLibraryController.searchProviders(query)
            .flatMap { hit -> hit.items.map { it.toSongBean() } }
            .distinctBy { it.storageKey() }

    override fun retryLoad() = MediaLibraryController.retryLoad()
}

private class ControllerSearchHistoryRepository : SearchHistoryRepository {
    override fun load(): List<String> = SettingsController.SearchHistory

    override fun save(queries: List<String>) {
        SettingsController.SearchHistory = queries
    }
}

private class PlayerManagerPlaybackRepository : MediaPlaybackRepository {
    override fun play(songs: List<SongBean>, index: Int) = PlayerManager.play(songs, index)
}
private class ControllerMediaLibrarySettingsRepository : MediaLibrarySettingsRepository {
    override val catalog = MediaLibraryController.catalog.map { it.toDomain() }

    override val sources = MediaLibraryController.catalog.flatMapLatest { state ->
        if (state is MediaCatalogState.Ready) {
            MediaLibraryController.states.map { states ->
                state.catalog.sources.map { source ->
                    MediaLibrarySourceRow(
                        source = source,
                        state = states[source.id],
                        songCount = state.catalog.sourceSongs(source.id).size,
                    )
                }
            }
        } else {
            flowOf(emptyList())
        }
    }.distinctUntilChanged()

    override val pageState get() = MediaLibrarySettingsController.state
    override val importingLocal get() = localMediaImportBusy
    override val excludeShortSongsEnabled get() = SettingsController.EnableExcludeSongsUnderOneMinute

    override suspend fun scan(sourceId: String, fullRescan: Boolean): ScanResult =
        MediaLibraryController.scan(sourceId, fullRescan)
    override suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) =
        MediaLibrarySettingsController.setSourceEnabled(sourceId, enabled)
    override suspend fun removeSource(sourceId: String) = MediaLibraryController.removeSource(sourceId)
    override suspend fun setExcludeShortSongs(enabled: Boolean) =
        MediaLibrarySettingsController.setExcludeShortSongs(enabled)
}
/**
 * 数据/领域绑定模块：把各 controller 包在 :core:domain 的契约后面。 * Data/domain bindings module: wraps controllers behind the `:core:domain` repository interfaces
 * (to be moved into `:core:data` later).
 */
internal val libraryModule: Module = module {
    single<LibraryCatalogRepository> { ControllerLibraryCatalogRepository() }
    single<AlbumDetailRepository> { ControllerAlbumDetailRepository() }
    single<ArtistDetailRepository> { ControllerArtistDetailRepository() }
    single<PlaylistDetailRepository> { ControllerPlaylistDetailRepository() }
    single<MediaSourceRepository> { ControllerMediaSourceRepository() }
    single<AlbumCatalogRepository> { ControllerAlbumCatalogRepository() }
    single<ArtistCatalogRepository> { ControllerArtistCatalogRepository() }
    single<MediaLibrarySettingsRepository> { ControllerMediaLibrarySettingsRepository() }
    single<SearchRepository> { ControllerSearchRepository() }
    single<SearchHistoryRepository> { ControllerSearchHistoryRepository() }
    single<MediaLibraryRepository> { ControllerMediaLibraryRepository() }
    single<MediaPlaybackRepository> { PlayerManagerPlaybackRepository() }
}
