package com.example.waveplayer.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.waveplayer.data.Song

private class SmartPlaylist(val route: PlaylistRoute, val title: String, val songs: List<Song>, val icon: ImageVector)

/** A user-made playlist as the Hub shows it: [count] is the number of stored songs, [songs] are the resolved ones (cover). */
@Immutable
class CustomPlaylistItem(val id: Long, val name: String, val count: Int, val songs: List<Song>)

/**
 * Playlist hub: Smart Playlists (Favorites, Recently Played) as a two-column grid of cover tiles with song counts.
 * The cover is a 2x2 collage of the playlist's album art (one cover if fewer than four different albums, an icon
 * tile when the list is empty). "Playlist saya" lists user-made playlists and only appears when there are some.
 * There is no create button here: playlists are created from a song's "Tambahkan ke playlist" menu.
 * [customError] is shown instead when the stored playlists could not be read.
 */
@Composable
fun PlaylistHubScreen(
    favorites: List<Song>, recent: List<Song>, onOpen: (PlaylistRoute) -> Unit,
    custom: List<CustomPlaylistItem> = emptyList(), onOpenCustom: (Long) -> Unit = {},
    customError: String? = null,
) {
    val lists = remember(favorites, recent) {
        listOf(
            SmartPlaylist(PlaylistRoute.FAVORITES, "Favorites", favorites, Icons.Default.Favorite),
            SmartPlaylist(PlaylistRoute.RECENT, "Recently Played", recent, Icons.Default.History),
        )
    }
    val gridState = rememberLazyGridState()
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().topFade { gridState.scrolledPx() },
        state = gridState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "label", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "Smart Playlists", style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        items(lists, key = { it.route.name }) { p -> SmartPlaylistTile(p, onOpen) }
        if (customError != null) {
            item(key = "custom_error", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    customError, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
        if (custom.isNotEmpty()) {
            item(key = "label_custom", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Playlist saya", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            items(custom, key = { "custom_${it.id}" }) { c ->
                PlaylistTile(c.name, c.count, c.songs, Icons.Default.MusicNote) { onOpenCustom(c.id) }
            }
        }
    }
}

@Composable
private fun SmartPlaylistTile(p: SmartPlaylist, onOpen: (PlaylistRoute) -> Unit) {
    PlaylistTile(p.title, p.songs.size, p.songs, p.icon) { onOpen(p.route) }
}

/** Cover tile shared by Smart Playlists and user-made playlists (same look, same behaviour). */
@Composable
private fun PlaylistTile(title: String, count: Int, songs: List<Song>, icon: ImageVector, onClick: () -> Unit) {
    Column(
        Modifier.clip(MaterialTheme.shapes.large)
            .clickable(onClickLabel = "Buka $title", role = Role.Button, onClick = onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
        ) {
            PlaylistCover(songs, icon)
            // Small badge so the playlist type is recognisable even when the cover is album art.
            Box(
                Modifier.align(Alignment.BottomStart).padding(10.dp).size(32.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, Modifier.size(18.dp), tint = Color.White) }
        }
        Text(
            title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, top = 10.dp),
        )
        Text(
            "$count lagu", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun PlaylistCover(songs: List<Song>, icon: ImageVector) {
    val arts = remember(songs) { songs.distinctBy { it.albumId }.take(4).map { it.artUri } }
    when {
        arts.size >= 4 -> Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                CoverImage(arts[0], Modifier.weight(1f).fillMaxHeight())
                CoverImage(arts[1], Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                CoverImage(arts[2], Modifier.weight(1f).fillMaxHeight())
                CoverImage(arts[3], Modifier.weight(1f).fillMaxHeight())
            }
        }
        arts.isNotEmpty() -> CoverImage(arts[0], Modifier.fillMaxSize())
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CoverImage(uri: Uri, modifier: Modifier) {
    AsyncImage(uri, null, modifier, contentScale = ContentScale.Crop)
}
