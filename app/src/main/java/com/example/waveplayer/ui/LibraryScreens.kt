@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.waveplayer.ui

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.waveplayer.data.AppSettings
import com.example.waveplayer.data.Group
import com.example.waveplayer.data.ListStyle
import com.example.waveplayer.data.Song

typealias PlayAction = (List<Song>, Int) -> Unit

/** Small breathing room above the first and below the last song row. */
private val ListPadding = PaddingValues(top = 4.dp, bottom = 8.dp)

/** Song rows with stable keys and content types; [play] is remembered by the caller so rows can be skipped. */
private fun LazyListScope.songItems(
    songs: List<Song>, favorites: Set<Long>, style: ListStyle,
    currentId: State<Long?>, play: (Int) -> Unit, onFav: (Long) -> Unit, menu: SongMenu? = null,
) {
    itemsIndexed(songs, key = { _, s -> s.id }, contentType = { _, _ -> "song" }) { i, s ->
        SongRow(s, i, style, s.id in favorites, currentId, play, onFav, menu)
    }
}

@Composable
fun HomeScreen(
    songs: List<Song>, favorites: Set<Long>, currentId: State<Long?>, settings: AppSettings,
    listState: LazyListState, onPlay: PlayAction, onFav: (Long) -> Unit, onNavigate: (Screen) -> Unit,
) {
    val play = remember(songs, onPlay) { { i: Int -> onPlay(songs, i) } }
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        item(key = "header", contentType = "header") {
            ScreenHeader("WavePlayer", "${songs.size} lagu") {
                IconButton({ onNavigate(Screen.RECENT) }) { Icon(Icons.Default.History, "Terakhir diputar") }
                IconButton({ onNavigate(Screen.FAVORITES) }) { Icon(Icons.Default.Favorite, "Favorit") }
                IconButton({ onNavigate(Screen.SETTINGS) }) { Icon(Icons.Default.Settings, "Pengaturan") }
            }
        }
        if (songs.isEmpty()) {
            item(key = "empty") {
                Text(
                    "Belum ada lagu. Buka Settings lalu ketuk \"Pindai ulang\".",
                    modifier = Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        songItems(songs, favorites, settings.listStyle, currentId, play, onFav)
    }
}

@Composable
fun SongsScreen(
    songs: List<Song>, favorites: Set<Long>, currentId: State<Long?>, settings: AppSettings,
    listState: LazyListState, onPlay: PlayAction, onFav: (Long) -> Unit, menu: SongMenu? = null,
) {
    val play = remember(songs, onPlay) { { i: Int -> onPlay(songs, i) } }
    Column(Modifier.fillMaxSize()) {
        PageInfo("${songs.size} lagu")
        if (songs.isEmpty()) {
            Text(
                "Belum ada lagu. Buka Scan Music untuk memindai.",
                modifier = Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(
            Modifier.weight(1f).topFade { listState.scrolledPx() },
            state = listState, contentPadding = ListPadding,
        ) {
            songItems(songs, favorites, settings.listStyle, currentId, play, onFav, menu)
        }
    }
}

@Composable
fun GroupsScreen(
    title: String, groups: List<Group>, showArtist: Boolean, settings: AppSettings,
    listState: LazyListState, onPlayGroup: (Group) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, "${groups.size} item")
        LazyColumn(Modifier.weight(1f), state = listState) {
            items(groups, key = { it.key }, contentType = { "group" }) { g ->
                GroupRow(g, settings.listStyle, showArtist, onPlayGroup)
            }
        }
    }
}

/**
 * Shared list page (Favorites, Recently Played, custom playlists). The optional parameters default to the
 * original behaviour: [info] is the song count, there is no header action, and no extra rows.
 * [extraItems] adds rows after the songs (used for missing songs in a custom playlist).
 */
@Composable
fun SongListScreen(
    emptyText: String, songs: List<Song>, favorites: Set<Long>, currentId: State<Long?>,
    settings: AppSettings, listState: LazyListState, onPlay: PlayAction, onFav: (Long) -> Unit,
    menu: SongMenu? = null,
    info: String = "${songs.size} lagu",
    headerAction: (@Composable () -> Unit)? = null,
    extraItems: LazyListScope.() -> Unit = {},
) {
    val play = remember(songs, onPlay) { { i: Int -> onPlay(songs, i) } }
    Column(Modifier.fillMaxSize()) {
        if (headerAction == null) {
            PageInfo(info)
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PageInfo(info, Modifier.weight(1f))
                headerAction()
            }
        }
        if (songs.isEmpty() && emptyText.isNotEmpty()) {
            Text(emptyText, modifier = Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(
            Modifier.weight(1f).topFade { listState.scrolledPx() },
            state = listState, contentPadding = ListPadding,
        ) {
            songItems(songs, favorites, settings.listStyle, currentId, play, onFav, menu)
            extraItems()
        }
    }
}
