package com.reprodutorlivre.app

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Controla os efeitos de áudio do Android (equalizador, graves, virtualizador, ganho). */
object EqManager {
    data class Ui(
        val available: Boolean = false,
        val enabled: Boolean = false,
        val freqsHz: List<Int> = emptyList(),
        val levels: List<Int> = emptyList(),
        val minLevel: Int = -1500,
        val maxLevel: Int = 1500,
        val presets: List<String> = emptyList(),
        val bassOk: Boolean = false,
        val bass: Int = 0,
        val virtOk: Boolean = false,
        val virt: Int = 0,
        val gainOk: Boolean = false,
        val gain: Int = 0
    )

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private var prefs: SharedPreferences? = null
    private var eq: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var session = -1

    fun init(ctx: Context) {
        if (prefs == null) prefs = ctx.applicationContext.getSharedPreferences("eq", Context.MODE_PRIVATE)
    }

    @Synchronized
    fun attach(sessionId: Int) {
        if (sessionId <= 0 || sessionId == session) return
        releaseEffects()
        session = sessionId
        val p = prefs
        val enabled = p?.getBoolean("enabled", false) ?: false
        var u = Ui(enabled = enabled)

        try {
            val e = Equalizer(0, sessionId)
            val bands = e.numberOfBands.toInt()
            val range = e.bandLevelRange
            val minL = range[0].toInt()
            val maxL = range[1].toInt()
            val saved = p?.getString("levels", null)?.split(",")?.mapNotNull { it.toIntOrNull() }
            val levels = (0 until bands).map { i ->
                (saved?.getOrNull(i) ?: e.getBandLevel(i.toShort()).toInt()).coerceIn(minL, maxL)
            }
            levels.forEachIndexed { i, l -> e.setBandLevel(i.toShort(), l.toShort()) }
            e.setEnabled(enabled)
            eq = e
            u = u.copy(
                available = true,
                freqsHz = (0 until bands).map { e.getCenterFreq(it.toShort()) / 1000 },
                levels = levels,
                minLevel = minL,
                maxLevel = maxL,
                presets = (0 until e.numberOfPresets.toInt()).map { e.getPresetName(it.toShort()) }
            )
        } catch (t: Throwable) {
            eq = null
        }

        try {
            val b = BassBoost(0, sessionId)
            if (b.strengthSupported) {
                val s = p?.getInt("bass", 0) ?: 0
                b.setStrength(s.toShort())
                b.setEnabled(enabled)
                bassBoost = b
                u = u.copy(bassOk = true, bass = s)
            } else b.release()
        } catch (t: Throwable) {
            bassBoost = null
        }

        try {
            val v = Virtualizer(0, sessionId)
            if (v.strengthSupported) {
                val s = p?.getInt("virt", 0) ?: 0
                v.setStrength(s.toShort())
                v.setEnabled(enabled)
                virtualizer = v
                u = u.copy(virtOk = true, virt = s)
            } else v.release()
        } catch (t: Throwable) {
            virtualizer = null
        }

        try {
            val l = LoudnessEnhancer(sessionId)
            val g = p?.getInt("gain", 0) ?: 0
            l.setTargetGain(g)
            l.setEnabled(enabled)
            loudness = l
            u = u.copy(gainOk = true, gain = g)
        } catch (t: Throwable) {
            loudness = null
        }

        _ui.value = u
    }

    @Synchronized
    fun setOn(on: Boolean) {
        prefs?.edit()?.putBoolean("enabled", on)?.apply()
        try { eq?.setEnabled(on) } catch (_: Throwable) {}
        try { bassBoost?.setEnabled(on) } catch (_: Throwable) {}
        try { virtualizer?.setEnabled(on) } catch (_: Throwable) {}
        try { loudness?.setEnabled(on) } catch (_: Throwable) {}
        _ui.value = _ui.value.copy(enabled = on)
    }

    @Synchronized
    fun setBand(index: Int, level: Int) {
        val cur = _ui.value
        if (index !in cur.levels.indices) return
        try { eq?.setBandLevel(index.toShort(), level.toShort()) } catch (_: Throwable) {}
        val newLevels = cur.levels.toMutableList().also { it[index] = level }
        prefs?.edit()?.putString("levels", newLevels.joinToString(","))?.apply()
        _ui.value = cur.copy(levels = newLevels)
    }

    @Synchronized
    fun usePreset(index: Int) {
        val e = eq ?: return
        try {
            e.usePreset(index.toShort())
            val levels = (0 until e.numberOfBands.toInt()).map { e.getBandLevel(it.toShort()).toInt() }
            prefs?.edit()?.putString("levels", levels.joinToString(","))?.apply()
            _ui.value = _ui.value.copy(levels = levels)
        } catch (_: Throwable) {}
    }

    @Synchronized
    fun setBass(v: Int) {
        try { bassBoost?.setStrength(v.toShort()) } catch (_: Throwable) {}
        prefs?.edit()?.putInt("bass", v)?.apply()
        _ui.value = _ui.value.copy(bass = v)
    }

    @Synchronized
    fun setVirtualizer(v: Int) {
        try { virtualizer?.setStrength(v.toShort()) } catch (_: Throwable) {}
        prefs?.edit()?.putInt("virt", v)?.apply()
        _ui.value = _ui.value.copy(virt = v)
    }

    @Synchronized
    fun setGain(mB: Int) {
        try { loudness?.setTargetGain(mB) } catch (_: Throwable) {}
        prefs?.edit()?.putInt("gain", mB)?.apply()
        _ui.value = _ui.value.copy(gain = mB)
    }

    @Synchronized
    fun release() {
        releaseEffects()
        session = -1
    }

    private fun releaseEffects() {
        try { eq?.release() } catch (_: Throwable) {}
        try { bassBoost?.release() } catch (_: Throwable) {}
        try { virtualizer?.release() } catch (_: Throwable) {}
        try { loudness?.release() } catch (_: Throwable) {}
        eq = null; bassBoost = null; virtualizer = null; loudness = null
    }
}
