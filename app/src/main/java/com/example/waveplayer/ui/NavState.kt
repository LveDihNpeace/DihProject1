package com.example.waveplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** The four top-level destinations of the navigation panel. */
enum class Destination { SONGS, PLAYLIST, SCAN, SETTINGS }

/** Pages inside the Playlist destination. CUSTOM is a user-made playlist, identified by [NavState.customPlaylistId]. */
enum class PlaylistRoute { HUB, FAVORITES, RECENT, CUSTOM }

/** What the system Back button should do right now. */
enum class BackTarget { NOW_PLAYING, PANEL, PLAYLIST_HUB, SONGS, NONE }

/**
 * Single source of truth for Back. Exactly one target applies at a time, so the BackHandlers that act on it
 * can never compete: Now Playing, then the open panel, then Playlist sub-page -> Hub, then any other page -> Songs.
 */
fun backTarget(
    nowPlayingOpen: Boolean,
    panelShown: Boolean,
    destination: Destination,
    route: PlaylistRoute,
): BackTarget = when {
    nowPlayingOpen -> BackTarget.NOW_PLAYING
    panelShown -> BackTarget.PANEL
    destination == Destination.PLAYLIST && route != PlaylistRoute.HUB -> BackTarget.PLAYLIST_HUB
    destination != Destination.SONGS -> BackTarget.SONGS
    else -> BackTarget.NONE
}

/**
 * Custom navigation state (no navigation library). Songs is the start page.
 * Only [destination], [playlistRoute] and [customPlaylistId] are saved across rotation / process death; the panel
 * starts closed and Now Playing starts hidden, exactly like before.
 *
 * [panelOpen] is the logical open/closed flag. It is written only by [TopNavState], which animates the panel to match.
 */
@Stable
class NavState(
    initialDestination: Destination = Destination.SONGS,
    initialRoute: PlaylistRoute = PlaylistRoute.HUB,
    initialCustomPlaylistId: Long? = null,
) {
    var destination by mutableStateOf(initialDestination)
        private set
    var playlistRoute by mutableStateOf(initialRoute)
        private set
    /** Only meaningful while [playlistRoute] is [PlaylistRoute.CUSTOM]; null otherwise. */
    var customPlaylistId by mutableStateOf(initialCustomPlaylistId)
        private set
    var panelOpen by mutableStateOf(false)
        internal set
    var nowPlayingOpen by mutableStateOf(false)
        private set
    var startLyrics by mutableStateOf(false)
        private set

    /** Choosing Playlist always lands on the Hub, even when a sub-page was open. */
    fun select(d: Destination) {
        if (d == Destination.PLAYLIST) {
            playlistRoute = PlaylistRoute.HUB
            customPlaylistId = null
        }
        destination = d
    }

    fun openPlaylistRoute(r: PlaylistRoute) {
        destination = Destination.PLAYLIST
        playlistRoute = r
        customPlaylistId = null
    }

    fun openCustomPlaylist(id: Long) {
        destination = Destination.PLAYLIST
        playlistRoute = PlaylistRoute.CUSTOM
        customPlaylistId = id
    }

    fun backToHub() {
        playlistRoute = PlaylistRoute.HUB
        customPlaylistId = null
    }

    fun openNowPlaying(withLyrics: Boolean) {
        startLyrics = withLyrics
        nowPlayingOpen = true
    }

    fun closeNowPlaying() {
        nowPlayingOpen = false
        startLyrics = false
    }

    companion object {
        /**
         * Saved as "DESTINATION|ROUTE|ID". The old two-part "DESTINATION|ROUTE" still restores. Unknown names fall
         * back to Songs / Hub, and a CUSTOM route without a valid positive id falls back to the Hub.
         */
        val Saver: Saver<NavState, String> = Saver(
            save = { "${it.destination.name}|${it.playlistRoute.name}|${it.customPlaylistId ?: ""}" },
            restore = { saved ->
                val parts = saved.split('|')
                val destination = Destination.values().firstOrNull { it.name == parts.getOrNull(0) } ?: Destination.SONGS
                val route = PlaylistRoute.values().firstOrNull { it.name == parts.getOrNull(1) } ?: PlaylistRoute.HUB
                val id = parts.getOrNull(2)?.toLongOrNull()?.takeIf { it > 0L }
                if (route == PlaylistRoute.CUSTOM && id != null) NavState(destination, route, id)
                else NavState(destination, if (route == PlaylistRoute.CUSTOM) PlaylistRoute.HUB else route)
            },
        )
    }
}

@Composable
fun rememberNavState(): NavState = rememberSaveable(saver = NavState.Saver) { NavState() }
