package com.reprodutorlivre.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.reprodutorlivre.app.EqManager
import com.reprodutorlivre.app.PlayerViewModel

@Composable
fun SearchScreen(vm: PlayerViewModel) {
    var inLyrics by rememberSaveable { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = vm.searchQuery,
            onValueChange = { vm.search(it, inLyrics) },
            label = { Text("Título, artista ou trecho da letra") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            Switch(checked = inLyrics, onCheckedChange = { inLyrics = it; vm.search(vm.searchQuery, it) })
            Spacer(Modifier.width(8.dp))
            Text("Buscar também dentro das letras")
        }
        Text(
            "${vm.lyricIds.size} de ${vm.tracks.size} músicas com letra salva",
            style = MaterialTheme.typography.bodySmall
        )
        if (vm.bulkRunning) {
            LinearProgressIndicator(
                progress = { if (vm.bulkTotal > 0) vm.bulkDone.toFloat() / vm.bulkTotal else 0f },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Buscando letras: ${vm.bulkDone}/${vm.bulkTotal} (${vm.bulkFound} encontradas)",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.stopBulk() }) { Text("Parar") }
            }
        } else {
            OutlinedButton(onClick = { vm.startBulk() }, modifier = Modifier.padding(top = 4.dp)) {
                Text("Baixar letras de toda a biblioteca")
            }
            vm.bulkMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        if (vm.searchQuery.isNotBlank() && vm.searchResults.isEmpty()) {
            Text("Nada encontrado.", Modifier.padding(top = 16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(vm.searchResults, key = { _, h -> h.track.id }) { i, hit ->
                TrackRow(vm, hit.track, hit.snippet?.let { "Letra: …$it…" }) {
                    vm.playList(vm.searchResults.map { it.track }, i)
                }
            }
        }
    }
}

private fun freqLabel(hz: Int) = if (hz >= 1000) "%.1f kHz".format(hz / 1000f) else "$hz Hz"

@Composable
fun SoundScreen(vm: PlayerViewModel) {
    val eq by EqManager.ui.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Equalizador", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Switch(checked = eq.enabled, onCheckedChange = { EqManager.setOn(it) })
        }
        if (!eq.available) {
            Text("Toque uma música para ativar o equalizador.", Modifier.padding(vertical = 8.dp))
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                eq.presets.forEachIndexed { i, p ->
                    FilterChip(selected = false, onClick = { EqManager.usePreset(i) }, label = { Text(p) })
                }
            }
            eq.freqsHz.forEachIndexed { i, f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(freqLabel(f), Modifier.width(72.dp), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = eq.levels[i].toFloat(),
                        onValueChange = { EqManager.setBand(i, it.toInt()) },
                        valueRange = eq.minLevel.toFloat()..eq.maxLevel.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                    Text("%.1f dB".format(eq.levels[i] / 100f), Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (eq.bassOk) {
                Text("Reforço de graves", Modifier.padding(top = 8.dp))
                Slider(value = eq.bass.toFloat(), onValueChange = { EqManager.setBass(it.toInt()) }, valueRange = 0f..1000f)
            }
            if (eq.virtOk) {
                Text("Virtualizador (som envolvente)")
                Slider(value = eq.virt.toFloat(), onValueChange = { EqManager.setVirtualizer(it.toInt()) }, valueRange = 0f..1000f)
            }
            if (eq.gainOk) {
                Text("Ganho de volume: %.1f dB".format(eq.gain / 100f))
                Slider(value = eq.gain.toFloat(), onValueChange = { EqManager.setGain(it.toInt()) }, valueRange = 0f..1500f)
            }
        }

        Text("Velocidade: %.2fx".format(vm.speed), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Slider(value = vm.speed, onValueChange = { vm.changeSpeed((Math.round(it * 20) / 20f)) }, valueRange = 0.5f..2f)
        TextButton(onClick = { vm.changeSpeed(1f) }) { Text("Velocidade normal") }

        Text("Timer para dormir", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15, 30, 45, 60).forEach { m ->
                FilterChip(selected = false, onClick = { vm.setSleepTimer(m) }, label = { Text("$m min") })
            }
            FilterChip(selected = false, onClick = { vm.setSleepTimer(0) }, label = { Text("Desligar") })
        }
        if (vm.sleepRemainingSec > 0) {
            Text("Pausa em ${formatTime(vm.sleepRemainingSec * 1000L)}", Modifier.padding(top = 8.dp))
        }
    }
}
