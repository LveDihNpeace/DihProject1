package com.example.waveplayer.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.waveplayer.data.PlaylistRepository
import com.example.waveplayer.data.PlaylistResult
import com.example.waveplayer.data.PlaylistState
import com.example.waveplayer.data.Song
import com.example.waveplayer.data.toPlaylistEntry
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Custom playlists. Writes are suspend functions that return a [PlaylistResult], so the UI can show inline
 * validation errors and Snackbar feedback. They never touch the player or its queue.
 */
class PlaylistViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = PlaylistRepository(app)

    val state: StateFlow<PlaylistState> =
        repo.state.stateIn(viewModelScope, SharingStarted.Eagerly, PlaylistState.Loading)

    suspend fun createAndAdd(name: String, song: Song): PlaylistResult = repo.createAndAdd(name, song.toPlaylistEntry())
    suspend fun addSong(playlistId: Long, song: Song): PlaylistResult = repo.addSong(playlistId, song.toPlaylistEntry())
    suspend fun removeEntries(playlistId: Long, entryIds: Collection<Long>): PlaylistResult =
        repo.removeEntries(playlistId, entryIds)
    suspend fun deletePlaylist(playlistId: Long): PlaylistResult = repo.deletePlaylist(playlistId)
}
