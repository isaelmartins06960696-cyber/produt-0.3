package com.reprodutorlivre.app.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reprodutorlivre.app.PlayerViewModel
import com.reprodutorlivre.app.data.CoverService
import com.reprodutorlivre.app.data.CoverStore
import com.reprodutorlivre.app.data.Track

@Composable
fun CoverEditorDialog(vm: PlayerViewModel, track: Track, onDismiss: () -> Unit) {
    val hasAlbum = CoverStore.albumKey(track) != null
    var albumScope by remember { mutableStateOf(hasAlbum) }
    var cands by remember { mutableStateOf<List<CoverService.Candidate>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            vm.setCoverFromUri(track, uri, albumScope) { ok ->
                msg = if (ok) "Capa atualizada." else "Não consegui ler essa imagem."
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar capa") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Artwork(track, 80.dp)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(track.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (hasAlbum) track.album else track.artist,
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (hasAlbum) {
                    Text("Aplicar a", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !albumScope, onClick = { albumScope = false }, label = { Text("Só esta música") })
                        FilterChip(selected = albumScope, onClick = { albumScope = true }, label = { Text("Álbum inteiro") })
                    }
                }
                OutlinedButton(
                    onClick = { pick.launch("image/*") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                ) { Text("Escolher imagem da galeria") }
                OutlinedButton(
                    onClick = {
                        searching = true
                        cands = null
                        msg = null
                        vm.searchCovers(track) { cands = it; searching = false }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Buscar capa na internet") }
                if (searching) CircularProgressIndicator(Modifier.padding(top = 12.dp))
                val list = cands
                if (list != null) {
                    if (list.isEmpty()) {
                        Text("Nenhuma capa encontrada.", Modifier.padding(top = 8.dp))
                    } else {
                        Text("Toque numa capa para usar:", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelLarge)
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            list.forEach { c ->
                                CandidateImage(c) {
                                    vm.applyCandidate(track, c, albumScope) { ok ->
                                        msg = if (ok) "Capa atualizada." else "Não consegui baixar essa capa."
                                    }
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = { vm.removeCover(track, albumScope); msg = "Capa personalizada removida." },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) { Text("Remover capa personalizada") }
                msg?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fechar") } }
    )
}

@Composable
private fun CandidateImage(c: CoverService.Candidate, onClick: () -> Unit) {
    val bmp = remember(c) { BitmapFactory.decodeByteArray(c.preview, 0, c.preview.size)?.asImageBitmap() }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = "Capa encontrada",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(110.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
        )
    }
}
