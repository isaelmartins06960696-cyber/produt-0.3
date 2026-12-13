package com.reprodutorlivre.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.reprodutorlivre.app.AppIcon
import com.reprodutorlivre.app.PlayerViewModel
import com.reprodutorlivre.app.Prefs
import com.reprodutorlivre.app.data.FolderUtil

@Composable
private fun Section(title: String) {
    Text(
        title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 24.dp, bottom = 4.dp)
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> ChipsRow(options: List<Pair<String, T>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, value) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

@Composable
private fun FolderRow(label: String, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, "Remover") }
    }
}

@Composable
fun SettingsScreen(vm: PlayerViewModel) {
    val st by Prefs.state.collectAsState()
    val ctx = LocalContext.current
    var confirmClear by remember { mutableStateOf(false) }
    var iconSel by remember { mutableIntStateOf(AppIcon.current(ctx)) }
    var showCredits by remember { mutableStateOf(false) }
    var confirmCovers by remember { mutableStateOf(false) }

    val addScan = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            vm.addScanFolder(uri)
        }
    }
    val addIgnore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) vm.addIgnoredFolder(uri)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Ajustes", style = MaterialTheme.typography.headlineSmall)

        // ---------------- Biblioteca ----------------
        Section("Biblioteca")
        SwitchRow(
            "Ler todas as músicas do aparelho",
            "Desligue para ler somente as pastas escolhidas abaixo",
            st.scanAll
        ) { v ->
            vm.updateSettings { it.copy(scanAll = v) }
            vm.loadLibrary()
        }

        Text("Pastas escolhidas", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
        Text(
            "O app lê os arquivos de áudio dessas pastas (e subpastas), mesmo os que o Android ainda não indexou.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (st.folders.isEmpty()) Text("Nenhuma pasta escolhida.", Modifier.padding(vertical = 8.dp))
        st.folders.forEach { f ->
            val label = try { FolderUtil.label(f) } catch (e: Exception) { f }
            FolderRow(label) { vm.removeScanFolder(f) }
        }
        OutlinedButton(onClick = { addScan.launch(null) }) { Text("Adicionar pasta") }

        Text("Pastas ignoradas", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
        Text(
            "Músicas dessas pastas não aparecem na biblioteca.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (st.ignored.isEmpty()) Text("Nenhuma pasta ignorada.", Modifier.padding(vertical = 8.dp))
        st.ignored.forEach { rel -> FolderRow(rel) { vm.removeIgnoredFolder(rel) } }
        OutlinedButton(onClick = { addIgnore.launch(null) }) { Text("Ignorar uma pasta") }

        Text("Duração mínima das faixas", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
        ChipsRow(
            listOf("Sem limite" to 0, "10 s" to 10, "30 s" to 30, "60 s" to 60),
            st.minDurationSec
        ) { v ->
            vm.updateSettings { it.copy(minDurationSec = v) }
            vm.loadLibrary(force = true)
        }

        Text("Ordenar músicas por", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
        ChipsRow(listOf("Título" to 0, "Artista" to 1), st.sortMode) { v ->
            vm.updateSettings { it.copy(sortMode = v) }
            vm.loadLibrary()
        }

        Text(
            "${vm.tracks.size} música(s) na biblioteca" + if (vm.loading) " — atualizando…" else "",
            Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(onClick = { vm.loadLibrary(force = true) }) { Text("Atualizar biblioteca agora") }

        // ---------------- Reprodução ----------------
        Section("Reprodução")
        SwitchRow("Pausar ao desconectar o fone", "Evita tocar no alto-falante sem querer", st.pauseOnUnplug) { v ->
            vm.updateSettings { it.copy(pauseOnUnplug = v) }
        }
        SwitchRow("Respeitar o foco de áudio", "Pausa durante chamadas e quando outro app toca som", st.audioFocus) { v ->
            vm.updateSettings { it.copy(audioFocus = v) }
        }
        SwitchRow("Pular silêncio", "Corta pausas longas no início e no fim das faixas", st.skipSilence) { v ->
            vm.updateSettings { it.copy(skipSilence = v) }
        }

        // ---------------- Aparência ----------------
        Section("Aparência")
        Text("Tema", style = MaterialTheme.typography.titleMedium)
        ChipsRow(listOf("Sistema" to 0, "Claro" to 1, "Escuro" to 2), st.themeMode) { v ->
            vm.updateSettings { it.copy(themeMode = v) }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            SwitchRow("Cores do sistema", "Usa as cores do papel de parede (Android 12+)", st.dynamicColor) { v ->
                vm.updateSettings { it.copy(dynamicColor = v) }
            }
        }

        Text("Ícone do aplicativo", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
        ChipsRow(listOf("Oficial" to 0, "Preto" to 1, "Branco" to 2), iconSel) { v ->
            AppIcon.set(ctx, v)
            iconSel = v
        }
        Text(
            "A troca leva alguns segundos para aparecer na tela inicial. Em alguns celulares o app fecha ao trocar; é só abrir de novo.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // ---------------- Letras ----------------
        Section("Letras")
        SwitchRow(
            "Buscar letra automaticamente",
            "Ao tocar uma música sem letra salva, procura na internet (uma vez por música)",
            st.autoLyrics
        ) { v -> vm.updateSettings { it.copy(autoLyrics = v) } }
        SwitchRow("Manter a tela ligada na letra", null, st.keepScreenLyrics) { v ->
            vm.updateSettings { it.copy(keepScreenLyrics = v) }
        }
        Text(
            "${vm.lyricIds.size} letra(s) salva(s) no aparelho",
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(onClick = { confirmClear = true }, enabled = vm.lyricIds.isNotEmpty()) {
            Text("Apagar todas as letras salvas")
        }

        // ---------------- Capas ----------------
        Section("Capas dos álbuns")
        SwitchRow(
            "Buscar capas automaticamente",
            "Procura na internet (MusicBrainz / Cover Art Archive) a capa das músicas que não têm imagem. Envia só título, artista e álbum.",
            st.autoCovers
        ) { v ->
            vm.updateSettings { it.copy(autoCovers = v) }
            if (v) vm.startCoverBulk(auto = true)
        }
        SwitchRow("Somente no Wi-Fi", "Evita gastar dados móveis", st.coversWifiOnly) { v ->
            vm.updateSettings { it.copy(coversWifiOnly = v) }
        }
        if (vm.coverRunning) {
            LinearProgressIndicator(
                progress = { if (vm.coverTotal > 0) vm.coverDone.toFloat() / vm.coverTotal else 0f },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Buscando capas: ${vm.coverDone}/${vm.coverTotal} (${vm.coverFound} encontradas)",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.stopCoverBulk() }) { Text("Parar") }
            }
        } else {
            OutlinedButton(onClick = { vm.startCoverBulk(auto = false) }) { Text("Buscar capas que faltam agora") }
            vm.coverMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        Text(
            "Para trocar a capa de uma música ou álbum, use o menu ⋮ da faixa ou o botão \"Editar capa\" na tela Tocando agora.",
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = { confirmCovers = true }) { Text("Remover todas as capas personalizadas") }

        // ---------------- Sobre ----------------
        Section("Sobre")
        Text("Reprodutor Livre 1.0 — aplicativo gratuito e de código aberto, criado por marrtneudezz.")
        Text(
            "Letras fornecidas pelo serviço aberto LRCLIB (lrclib.net).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(onClick = { showCredits = true }, modifier = Modifier.padding(top = 8.dp)) { Text("Créditos") }
    }

    if (showCredits) {
        AlertDialog(
            onDismissRequest = { showCredits = false },
            title = { Text("Créditos") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Reprodutor Livre", style = MaterialTheme.typography.titleMedium)
                    Text("Criado por marrtneudezz", Modifier.padding(top = 4.dp))
                    Text(
                        "Serviços e bibliotecas de código aberto usados:",
                        Modifier.padding(top = 16.dp), style = MaterialTheme.typography.labelLarge
                    )
                    Text("• LRCLIB (lrclib.net) — letras das músicas", Modifier.padding(top = 4.dp))
                    Text("• MusicBrainz e Cover Art Archive — busca de capas")
                    Text("• AndroidX Media3 e Jetpack Compose — reprodução de áudio e interface")
                }
            },
            confirmButton = { TextButton(onClick = { showCredits = false }) { Text("Fechar") } }
        )
    }

    if (confirmCovers) {
        AlertDialog(
            onDismissRequest = { confirmCovers = false },
            title = { Text("Remover capas?") },
            text = { Text("As capas escolhidas por você ou baixadas pelo app serão removidas. As imagens que já estão dentro dos arquivos de música não são afetadas.") },
            confirmButton = { TextButton(onClick = { vm.clearAllCovers(); confirmCovers = false }) { Text("Remover") } },
            dismissButton = { TextButton(onClick = { confirmCovers = false }) { Text("Cancelar") } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Apagar letras?") },
            text = { Text("Todas as letras salvas serão removidas do aparelho. A busca por letra só voltará a funcionar depois de baixá-las de novo.") },
            confirmButton = { TextButton(onClick = { vm.clearAllLyrics(); confirmClear = false }) { Text("Apagar") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } }
        )
    }
}
