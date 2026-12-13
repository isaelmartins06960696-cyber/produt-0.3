package com.reprodutorlivre.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val themeMode: Int = 0,              // 0 = sistema, 1 = claro, 2 = escuro
    val dynamicColor: Boolean = true,
    val scanAll: Boolean = true,         // ler todas as músicas do aparelho
    val minDurationSec: Int = 10,
    val sortMode: Int = 0,               // 0 = título, 1 = artista
    val folders: List<String> = emptyList(),   // pastas escolhidas (URIs de árvore)
    val ignored: List<String> = emptyList(),   // pastas ignoradas (caminho relativo)
    val pauseOnUnplug: Boolean = true,
    val audioFocus: Boolean = true,
    val skipSilence: Boolean = false,
    val autoLyrics: Boolean = false,
    val keepScreenLyrics: Boolean = true,
    val autoCovers: Boolean = true,
    val coversWifiOnly: Boolean = true
)

object Prefs {
    private var sp: SharedPreferences? = null
    private val _state = MutableStateFlow(AppSettings())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    @Synchronized
    fun init(ctx: Context) {
        if (sp != null) return
        val p = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
        sp = p
        val d = AppSettings()
        fun list(key: String) = (p.getString(key, "") ?: "").split("\n").filter { it.isNotEmpty() }
        _state.value = AppSettings(
            themeMode = p.getInt("themeMode", d.themeMode),
            dynamicColor = p.getBoolean("dynamicColor", d.dynamicColor),
            scanAll = p.getBoolean("scanAll", d.scanAll),
            minDurationSec = p.getInt("minDurationSec", d.minDurationSec),
            sortMode = p.getInt("sortMode", d.sortMode),
            folders = list("folders"),
            ignored = list("ignored"),
            pauseOnUnplug = p.getBoolean("pauseOnUnplug", d.pauseOnUnplug),
            audioFocus = p.getBoolean("audioFocus", d.audioFocus),
            skipSilence = p.getBoolean("skipSilence", d.skipSilence),
            autoLyrics = p.getBoolean("autoLyrics", d.autoLyrics),
            keepScreenLyrics = p.getBoolean("keepScreenLyrics", d.keepScreenLyrics),
            autoCovers = p.getBoolean("autoCovers", d.autoCovers),
            coversWifiOnly = p.getBoolean("coversWifiOnly", d.coversWifiOnly)
        )
    }

    @Synchronized
    fun update(block: (AppSettings) -> AppSettings) {
        val n = block(_state.value)
        _state.value = n
        sp?.edit()
            ?.putInt("themeMode", n.themeMode)
            ?.putBoolean("dynamicColor", n.dynamicColor)
            ?.putBoolean("scanAll", n.scanAll)
            ?.putInt("minDurationSec", n.minDurationSec)
            ?.putInt("sortMode", n.sortMode)
            ?.putString("folders", n.folders.joinToString("\n"))
            ?.putString("ignored", n.ignored.joinToString("\n"))
            ?.putBoolean("pauseOnUnplug", n.pauseOnUnplug)
            ?.putBoolean("audioFocus", n.audioFocus)
            ?.putBoolean("skipSilence", n.skipSilence)
            ?.putBoolean("autoLyrics", n.autoLyrics)
            ?.putBoolean("keepScreenLyrics", n.keepScreenLyrics)
            ?.putBoolean("autoCovers", n.autoCovers)
            ?.putBoolean("coversWifiOnly", n.coversWifiOnly)
            ?.apply()
    }
}
