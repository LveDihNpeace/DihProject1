package com.example.waveplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.waveplayer.data.Group
import com.example.waveplayer.data.ListStyle
import com.example.waveplayer.data.Song
import com.example.waveplayer.viewmodel.ScanState

fun fmt(ms: Long): String {
    val s = (ms / 1000).toInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/**
 * Lightweight placeholder (icon on a flat surface) is drawn under the image, so there is no empty frame while loading.
 * [border] adds a 1 dp hairline over the picture so very dark covers keep a visible edge on a dark background.
 */
@Composable
fun Art(
    model: Any?, size: Dp, shape: Shape = RoundedCornerShape(14.dp), modifier: Modifier = Modifier,
    border: Boolean = false,
) {
    Box(
        modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.MusicNote, null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.outline)
        AsyncImage(model, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (border) Box(Modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape))
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions()
    }
}

/** Small info line under the shell header. The header is the only place that shows the page title. */
@Composable
fun PageInfo(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/**
 * Actions of the three-dot menu on a song row. Create it with remember so rows can still be skipped.
 * [onRemoveFromPlaylist] is only set inside a custom playlist; it adds the "Hapus dari playlist" item.
 */
@Stable
class SongMenu(
    val onAddToPlaylist: (Song) -> Unit,
    val onRemoveFromPlaylist: ((Song) -> Unit)? = null,
)

/**
 * Size of a song row for each [ListStyle]. [vertical] is the padding above and below the artwork and the text; the 48 dp
 * action buttons are NOT inside that padding, so Compact (40 dp art + 2 x 4 dp) is exactly [minHeight] = 48 dp and
 * Comfortable (56 dp art + 2 x 8 dp) is 72 dp. Rows use heightIn(min), so they grow with the system font size.
 * Shared with the "missing song" row of custom playlists so every list row lines up.
 */
internal class SongRowMetrics(
    val minHeight: Dp, val vertical: Dp, val art: Dp, val artRadius: Dp, val gap: Dp, val highlightRadius: Dp,
    val compact: Boolean,
)

private val ComfortableMetrics = SongRowMetrics(72.dp, 8.dp, 56.dp, 14.dp, 14.dp, 16.dp, compact = false)
private val CompactMetrics = SongRowMetrics(48.dp, 4.dp, 40.dp, 10.dp, 12.dp, 12.dp, compact = true)

internal fun songRowMetrics(style: ListStyle): SongRowMetrics =
    if (style == ListStyle.COMPACT) CompactMetrics else ComfortableMetrics

/**
 * One song. All parameters are stable (Immutable Song, primitives, remembered lambdas), so a row is skipped during
 * recomposition unless something it shows changed. "Is this the playing song" is a derived state per row: when the
 * playing song changes, every composed row re-evaluates a cheap comparison, but only the two rows whose answer flips
 * (the old and the new song) recompose; the rest of the list is untouched.
 * The playing song is marked by more than colour: a tinted container, a small equaliser icon and a TalkBack state.
 * Without a [menu] the row has the heart only.
 */
@Composable
fun SongRow(
    song: Song, index: Int, style: ListStyle, favorite: Boolean,
    currentId: State<Long?>, onPlay: (Int) -> Unit, onFav: (Long) -> Unit,
    menu: SongMenu? = null,
) {
    val m = songRowMetrics(style)
    val isCurrent by remember(song.id, currentId) { derivedStateOf { currentId.value == song.id } }
    val primary = MaterialTheme.colorScheme.primary
    val subtitle = remember(song.artist, song.durationMs) { "${song.artist} • ${fmt(song.durationMs)}" }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = m.minHeight)
            .clip(RoundedCornerShape(m.highlightRadius))
            .then(if (isCurrent) Modifier.background(primary.copy(alpha = 0.10f)) else Modifier)
            .clickable(onClickLabel = "Putar ${song.title}") { onPlay(index) }
            .semantics { if (isCurrent) stateDescription = "Sedang diputar" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Art(
            song.artUri, m.art, RoundedCornerShape(m.artRadius),
            Modifier.padding(start = 8.dp, top = m.vertical, bottom = m.vertical), border = true,
        )
        Column(Modifier.padding(start = m.gap, top = m.vertical, bottom = m.vertical).weight(1f)) {
            Text(
                song.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = if (m.compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) primary else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isCurrent) Icon(Icons.Default.GraphicEq, null, Modifier.padding(end = 4.dp).size(16.dp), tint = primary)
                Text(
                    subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = if (m.compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton({ onFav(song.id) }) {
            Icon(
                if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = if (favorite) "Hapus dari favorit" else "Tambahkan ke favorit",
                modifier = Modifier.size(22.dp),
                tint = if (favorite) primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (menu != null) SongMenuButton(song, favorite, menu, onFav)
    }
}

/** The ⋮ button and its dropdown. The heart next to it keeps working as before; the menu repeats Favorites. */
@Composable
private fun SongMenuButton(song: Song, favorite: Boolean, menu: SongMenu, onFav: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) {
            Icon(
                Icons.Default.MoreVert, contentDescription = "Menu untuk ${song.title}", modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(if (favorite) "Hapus dari favorit" else "Tambahkan ke favorit") },
                onClick = { open = false; onFav(song.id) },
            )
            DropdownMenuItem(
                text = { Text("Tambahkan ke playlist") },
                onClick = { open = false; menu.onAddToPlaylist(song) },
            )
            val remove = menu.onRemoveFromPlaylist
            if (remove != null) {
                DropdownMenuItem(
                    text = { Text("Hapus dari playlist") },
                    onClick = { open = false; remove(song) },
                )
            }
        }
    }
}

@Composable
fun GroupRow(group: Group, style: ListStyle, showArtist: Boolean, onPlay: (Group) -> Unit) {
    val compact = style == ListStyle.COMPACT
    val first = group.songs.first()
    Row(
        Modifier.fillMaxWidth().clickable { onPlay(group) }
            .padding(horizontal = 16.dp, vertical = if (compact) 3.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Art(first.artUri, if (compact) 42.dp else 56.dp, RoundedCornerShape(if (compact) 10.dp else 14.dp))
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(group.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                (if (showArtist) "${first.artist} • " else "") + "${group.songs.size} lagu",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ScanCard(scan: ScanState, songCount: Int, onScan: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$songCount lagu", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (scan.message.isBlank()) "Belum dipindai" else scan.message,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(onScan, enabled = !scan.isScanning) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pindai ulang")
                }
            }
            if (scan.isScanning) {
                Spacer(Modifier.height(12.dp))
                if (scan.total > 0) LinearProgressIndicator(
                    progress = { scan.done.toFloat() / scan.total }, modifier = Modifier.fillMaxWidth(),
                ) else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
