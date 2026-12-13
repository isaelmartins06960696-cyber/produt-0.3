package com.reprodutorlivre.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.reprodutorlivre.app.PlayerViewModel
import com.reprodutorlivre.app.data.Track

@Composable
fun LibraryScreen(vm: PlayerViewModel) {
    var sub by rememberSaveable { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.openExternalMany(uris)
    }
    val d = detail
    if (d != null) {
        TrackListScreen(vm, d.first, d.second, onBack = { detail = null })
        return
    }
    val labels = listOf("Músicas", "Álbuns", "Artistas", "Gêneros", "Pastas")
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = sub, edgePadding = 8.dp) {
            labels.forEachIndexed { i, l -> Tab(selected = sub == i, onClick = { sub = i }, text = { Text(l) }) }
        }
        if (vm.loading && vm.tracks.isEmpty()) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
            }
        } else if (vm.tracks.isEmpty()) {
            Column(Modifier.padding(24.dp)) {
                Text("Nenhuma música encontrada neste aparelho.")
                vm.libraryError?.let { Text("Detalhe: $it", Modifier.padding(top = 8.dp)) }
                Button(onClick = { vm.loadLibrary() }, modifier = Modifier.padding(top = 16.dp)) { Text("Atualizar biblioteca") }
                OutlinedButton(onClick = { picker.launch(arrayOf("audio/*", "application/ogg")) }, modifier = Modifier.padding(top = 8.dp)) { Text("Abrir arquivo de áudio") }
            }
        } else when (sub) {
            0 -> {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.playShuffled(vm.tracks) }) { Text("Tocar tudo em aleatório") }
                    OutlinedButton(onClick = { picker.launch(arrayOf("audio/*", "application/ogg")) }) { Text("Abrir arquivo") }
                }
                TrackList(vm, vm.tracks)
            }
            else -> {
                val groups = remember(vm.tracks, sub) {
                    val map = when (sub) {
                        1 -> vm.tracks.groupBy { it.album.ifBlank { "Álbum desconhecido" } }
                        2 -> vm.tracks.groupBy { it.artist }
                        3 -> vm.tracks.groupBy { it.genre.ifBlank { "Sem gênero" } }
                        else -> vm.tracks.groupBy { it.folder.ifBlank { "(raiz)" } }
                    }
                    map.toList().sortedBy { it.first.lowercase() }
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(groups, key = { it.first }) { (name, list) ->
                        ListItem(
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            headlineContent = { Text(name, maxLines = 1) },
                            supportingContent = { Text("${list.size} música(s)") },
                            leadingContent = { Artwork(list.first(), 48.dp) },
                            modifier = Modifier.clickable { detail = name to list }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistsScreen(vm: PlayerViewModel) {
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val open = vm.playlists.firstOrNull { it.id == openId }

    if (open != null) {
        val list = open.trackIds.mapNotNull { vm.trackById(it) }
        TrackListScreen(
            vm, open.name, list,
            onBack = { openId = null },
            onRemove = { t -> vm.removeFromPlaylist(open.id, t.id) }
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(16.dp)) {
            Button(onClick = { creating = true }) { Text("Nova playlist") }
        }
        if (vm.playlists.isEmpty()) {
            Text("Nenhuma playlist ainda. Crie uma e adicione músicas pelo menu ⋮ de cada faixa.", Modifier.padding(16.dp))
        }
        LazyColumn {
            items(vm.playlists, key = { it.id }) { pl ->
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text(pl.name) },
                    supportingContent = { Text("${pl.trackIds.size} música(s)") },
                    trailingContent = {
                        IconButton(onClick = { vm.deletePlaylist(pl.id) }) { Icon(Icons.Filled.Delete, "Excluir") }
                    },
                    modifier = Modifier.clickable { openId = pl.id }
                )
            }
        }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text("Nova playlist") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Nome") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { vm.createPlaylist(name); name = ""; creating = false }) { Text("Criar") }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancelar") } }
        )
    }
}
