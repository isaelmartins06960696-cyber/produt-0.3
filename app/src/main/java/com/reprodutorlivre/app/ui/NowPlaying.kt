package com.reprodutorlivre.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.reprodutorlivre.app.LyricsUi
import com.reprodutorlivre.app.Prefs
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalView
import com.reprodutorlivre.app.PlayerViewModel

@Composable
fun NowPlayingScreen(vm: PlayerViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var page by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragPos by remember { mutableFloatStateOf(0f) }
    val t = vm.currentTrack
    val st by Prefs.state.collectAsState()
    val view = LocalView.current
    DisposableEffect(page, st.keepScreenLyrics) {
        view.keepScreenOn = page == 1 && st.keepScreenLyrics
        onDispose { view.keepScreenOn = false }
    }
    var editCover by remember { mutableStateOf(false) }
    if (editCover && t != null) CoverEditorDialog(vm, t) { editCover = false }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Fechar") }
                Text("Tocando agora", style = MaterialTheme.typography.titleMedium)
            }
            TabRow(selectedTabIndex = page) {
                Tab(selected = page == 0, onClick = { page = 0 }, text = { Text("Música") })
                Tab(selected = page == 1, onClick = { page = 1 }, text = { Text("Letra") })
                Tab(selected = page == 2, onClick = { page = 2 }, text = { Text("Fila") })
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (page) {
                    0 -> Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Artwork(t, 280.dp)
                        Text(
                            t?.title ?: "", style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 20.dp)
                        )
                        Text(t?.artist ?: "", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(t?.album ?: "", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        TextButton(onClick = { editCover = true }, enabled = t != null) { Text("Editar capa") }
                    }

                    1 -> LyricsPage(vm)

                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(vm.queueIds) { i, id ->
                            val q = vm.trackById(id)
                            if (q != null) {
                                ListItem(
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                    headlineContent = {
                                        Text(
                                            q.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            color = if (vm.currentId == id) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    supportingContent = { Text(q.artist, maxLines = 1) },
                                    leadingContent = { Artwork(q, 44.dp) },
                                    modifier = Modifier.clickableNoRipple { vm.playQueueIndex(i) }
                                )
                            }
                        }
                    }
                }
            }

            Column(Modifier.padding(horizontal = 16.dp)) {
                Slider(
                    value = if (dragging) dragPos else vm.positionMs.toFloat(),
                    onValueChange = { dragging = true; dragPos = it },
                    onValueChangeFinished = { vm.seekTo(dragPos.toLong()); dragging = false },
                    valueRange = 0f..maxOf(1f, vm.durationMs.toFloat())
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(if (dragging) dragPos.toLong() else vm.positionMs), style = MaterialTheme.typography.bodySmall)
                    Text(formatTime(vm.durationMs), style = MaterialTheme.typography.bodySmall)
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { vm.toggleShuffle() }) {
                        Icon(
                            Icons.Filled.Shuffle, "Aleatório",
                            tint = if (vm.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { vm.previous() }) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(36.dp)) }
                    FilledIconButton(onClick = { vm.togglePlay() }, modifier = Modifier.size(64.dp)) {
                        Icon(if (vm.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Tocar/Pausar", Modifier.size(36.dp))
                    }
                    IconButton(onClick = { vm.next() }) { Icon(Icons.Filled.SkipNext, "Próxima", Modifier.size(36.dp)) }
                    IconButton(onClick = { vm.cycleRepeat() }) {
                        Icon(
                            if (vm.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                            "Repetir",
                            tint = if (vm.repeatMode == Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsPage(vm: PlayerViewModel) {
    when (val l = vm.lyrics) {
        is LyricsUi.Found -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text(l.text, style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { vm.fetchLyrics() }) { Text("Buscar novamente na internet") }
        }
        is LyricsUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val msg = when (l) {
                is LyricsUi.NotFound -> "Não encontrei a letra desta música."
                is LyricsUi.Error -> l.msg
                else -> "Esta música ainda não tem letra salva."
            }
            Text(msg, textAlign = TextAlign.Center)
            Button(onClick = { vm.fetchLyrics() }, modifier = Modifier.padding(top = 16.dp)) {
                Text("Buscar letra na internet")
            }
        }
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.then(Modifier.clickable(onClick = onClick))
