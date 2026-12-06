@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.waveplayer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.waveplayer.data.NameError
import com.example.waveplayer.data.Playlist
import com.example.waveplayer.data.PlaylistNames
import com.example.waveplayer.data.PlaylistResult
import com.example.waveplayer.data.Song
import kotlinx.coroutines.launch

private const val MAX_RAW_INPUT = 120

/**
 * "Tambahkan ke playlist" for one [song]: "Buat playlist baru" first, then the existing custom playlists with their
 * song counts. Picking a playlist hands it to [onPick] (the caller adds the song and closes the sheet). Creating a
 * playlist calls [onCreate], which creates it AND adds the song in one storage transaction; validation errors come
 * back as results and are shown inline without closing the dialog. When [unavailable] is set (stored playlists
 * unreadable) only that message is shown, so nothing can be written over the stored data.
 */
@Composable
fun AddToPlaylistSheet(
    song: Song,
    playlists: List<Playlist>,
    unavailable: String?,
    onDismiss: () -> Unit,
    onPick: (Playlist) -> Unit,
    onCreate: suspend (String) -> PlaylistResult,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var creating by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf(false) } // a double tap picks only once

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text(
                "Tambahkan ke playlist", style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Text(
                song.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 12.dp),
            )
            if (unavailable != null) {
                Text(
                    unavailable, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                )
            } else {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { creating = true }
                        .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Add, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(16.dp))
                    Text("Buat playlist baru", style = MaterialTheme.typography.bodyLarge)
                }
                playlists.forEach { p ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .clickable { if (!picked) { picked = true; onPick(p) } }
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${p.entries.size} lagu", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (creating && unavailable == null) {
        CreatePlaylistDialog(
            existingNames = playlists.map { it.name },
            onCancel = { creating = false },
            onCreate = onCreate,
            onCreated = onDismiss,
        )
    }
}

@Composable
private fun CreatePlaylistDialog(
    existingNames: List<String>,
    onCancel: () -> Unit,
    onCreate: suspend (String) -> PlaylistResult,
    onCreated: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var submitError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val normalized = PlaylistNames.normalize(name)
    // Live check while typing (the repository repeats it inside the write, so it stays authoritative).
    val liveError: NameError? = if (name.isEmpty()) null else PlaylistNames.validate(name, existingNames)
    val shownError = submitError ?: liveError?.message
    val canSubmit = !busy && name.isNotEmpty() && liveError == null

    fun submit() {
        if (!canSubmit) return
        busy = true
        scope.launch {
            when (val r = onCreate(normalized)) {
                is PlaylistResult.Created -> onCreated()
                is PlaylistResult.InvalidName -> { submitError = r.error.message; busy = false }
                is PlaylistResult.Failed -> { submitError = r.message; busy = false }
                else -> { submitError = "Playlist tidak dapat dibuat. Coba lagi."; busy = false }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text("Playlist baru") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { if (it.length <= MAX_RAW_INPUT) { name = it; submitError = null } },
                label = { Text("Nama playlist") },
                singleLine = true,
                enabled = !busy,
                isError = shownError != null,
                supportingText = {
                    Text(shownError ?: "${PlaylistNames.length(normalized)}/${PlaylistNames.MAX}")
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
        },
        confirmButton = { TextButton(onClick = { submit() }, enabled = canSubmit) { Text("Buat") } },
        dismissButton = { TextButton(onClick = onCancel, enabled = !busy) { Text("Batal") } },
    )
}
