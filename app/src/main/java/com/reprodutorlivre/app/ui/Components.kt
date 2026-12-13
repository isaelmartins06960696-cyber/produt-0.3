package com.reprodutorlivre.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reprodutorlivre.app.PlayerViewModel
import com.reprodutorlivre.app.data.CoverStore
import com.reprodutorlivre.app.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val artCache = object : LruCache<String, ImageBitmap>(32 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4 / 1024
}

private fun loadArt(ctx: Context, t: Track): ImageBitmap? {
    CoverStore.fileFor(t)?.let { f ->
        try {
            BitmapFactory.decodeFile(f.path)?.let { return it.asImageBitmap() }
        } catch (e: Exception) {
        }
    }
    return try {
        ctx.contentResolver.loadThumbnail(t.uri, Size(400, 400), null).asImageBitmap()
    } catch (e: Exception) {
        null
    }
}

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun Artwork(track: Track?, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val ver by CoverStore.version.collectAsState()
    val bmp by produceState<ImageBitmap?>(initialValue = track?.let { artCache.get("${it.id}:$ver") }, track?.id, ver) {
        val t = track
        value = if (t == null) null else artCache.get("${t.id}:$ver") ?: withContext(Dispatchers.IO) {
            val b = loadArt(ctx, t)
            if (b != null) artCache.put("${t.id}:$ver", b)
            b
        }
    }
    val shape = RoundedCornerShape(8.dp)
    val bm = bmp
    if (bm != null) {
        Image(
            bitmap = bm,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(size).clip(shape)
        )
    } else {
        Box(
            modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun TrackRow(
    vm: PlayerViewModel,
    track: Track,
    extraLine: String? = null,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    var coverEdit by remember { mutableStateOf(false) }
    val current = vm.currentId == track.id
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        headlineContent = {
            Text(
                track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = {
            Column {
                Text("${track.artist} • ${track.album}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (extraLine != null) {
                    Text(
                        extraLine, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        leadingContent = { Artwork(track, 48.dp) },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Mais opções") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Tocar a seguir") }, onClick = { menu = false; vm.playNext(track) })
                    DropdownMenuItem(text = { Text("Adicionar à fila") }, onClick = { menu = false; vm.addToQueue(track) })
                    DropdownMenuItem(text = { Text("Adicionar à playlist") }, onClick = { menu = false; pick = true })
                    DropdownMenuItem(text = { Text("Editar capa") }, onClick = { menu = false; coverEdit = true })
                    if (onRemove != null) {
                        DropdownMenuItem(text = { Text("Remover da playlist") }, onClick = { menu = false; onRemove() })
                    }
                }
            }
        },
        modifier = Modifier.clickable(onClick = onClick)
    )
    if (pick) PlaylistPickerDialog(vm, track) { pick = false }
    if (coverEdit) CoverEditorDialog(vm, track) { coverEdit = false }
}

@Composable
fun PlaylistPickerDialog(vm: PlayerViewModel, track: Track, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adicionar à playlist") },
        text = {
            Column {
                vm.playlists.forEach { pl ->
                    TextButton(onClick = { vm.addToPlaylist(pl.id, track.id); onDismiss() }) { Text(pl.name) }
                }
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it },
                    label = { Text("Nova playlist") }, singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = newName.isNotBlank(),
                onClick = { vm.createPlaylist(newName, track.id); onDismiss() }
            ) { Text("Criar e adicionar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
fun TrackList(
    vm: PlayerViewModel,
    list: List<Track>,
    onRemove: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier) {
        itemsIndexed(list, key = { _, t -> t.id }) { i, t ->
            TrackRow(vm, t, null, onRemove?.let { f -> { f(t) } }) { vm.playList(list, i) }
        }
    }
}

@Composable
fun TrackListScreen(
    vm: PlayerViewModel,
    title: String,
    list: List<Track>,
    onBack: () -> Unit,
    onRemove: ((Track) -> Unit)? = null
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.playList(list, 0) }, enabled = list.isNotEmpty()) { Text("Tocar") }
            OutlinedButton(onClick = { vm.playShuffled(list) }, enabled = list.isNotEmpty()) { Text("Aleatório") }
        }
        TrackList(vm, list, onRemove)
    }
}
