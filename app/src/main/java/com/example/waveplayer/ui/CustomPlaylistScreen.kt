package com.example.waveplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.waveplayer.data.AppSettings
import com.example.waveplayer.data.Playlist
import com.example.waveplayer.data.PlaylistEntry
import com.example.waveplayer.data.ResolvedPlaylist
import com.example.waveplayer.data.Song

/**
 * Detail page of a custom playlist. Reuses [SongListScreen]; the title is shown by the navigation header.
 * Songs play through [onPlay] like every other list (the player gets a copy, so removing a song here never changes
 * the queue that is already playing). Missing songs are only listed once the library has loaded ([libraryReady]).
 */
@Composable
fun CustomPlaylistScreen(
    playlist: Playlist, resolved: ResolvedPlaylist, libraryReady: Boolean,
    favorites: Set<Long>, currentId: State<Long?>, settings: AppSettings,
    onPlay: PlayAction, onFav: (Long) -> Unit,
    onAddToPlaylist: (Song) -> Unit, onRemoveEntries: (List<Long>) -> Unit, onDelete: () -> Unit,
) {
    val listState = rememberLazyListState()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    val menu = remember(resolved, onAddToPlaylist, onRemoveEntries) {
        SongMenu(
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = { song -> resolved.entryIdsBySongId[song.id]?.let(onRemoveEntries) },
        )
    }
    val showMissing = libraryReady && resolved.missing.isNotEmpty()
    val info = "${playlist.entries.size} lagu" + if (showMissing) " • ${resolved.missing.size} tidak ditemukan" else ""
    val emptyText = if (playlist.entries.isEmpty()) {
        "Playlist ini masih kosong. Ketuk ⋮ pada sebuah lagu lalu pilih \"Tambahkan ke playlist\"."
    } else ""

    SongListScreen(
        emptyText = emptyText, songs = resolved.songs, favorites = favorites, currentId = currentId,
        settings = settings, listState = listState, onPlay = onPlay, onFav = onFav,
        menu = menu, info = info,
        headerAction = {
            IconButton({ confirmDelete = true }) {
                Icon(Icons.Default.Delete, "Hapus playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        extraItems = { if (showMissing) missingItems(resolved.missing, onRemoveEntries) },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus playlist?") },
            text = { Text("Playlist \"${playlist.name}\" akan dihapus. Lagu tidak dihapus dari perangkat.") },
            confirmButton = {
                TextButton({ confirmDelete = false; onDelete() }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton({ confirmDelete = false }) { Text("Batal") }
            },
        )
    }
}

private fun LazyListScope.missingItems(missing: List<PlaylistEntry>, onRemoveEntries: (List<Long>) -> Unit) {
    items(missing, key = { "missing_${it.id}" }, contentType = { "missing" }) { e ->
        MissingSongRow(e) { onRemoveEntries(listOf(e.id)) }
    }
}

/** A stored song that is not in the library right now. It stays in the playlist until the user removes it. */
@Composable
private fun MissingSongRow(entry: PlaylistEntry, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Warning, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.outline)
        }
        Column(Modifier.padding(start = 14.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${entry.artist} • Tidak ditemukan di perangkat", maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
        }
        IconButton(onRemove) {
            Icon(Icons.Default.Close, "Hapus dari playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
