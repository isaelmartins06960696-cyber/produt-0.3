package com.reprodutorlivre.app

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        EqManager.init(this)
        Prefs.init(this)
        com.reprodutorlivre.app.data.CoverStore.init(this)
        val s = Prefs.state.value
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(ATTRS, s.audioFocus)
            .setHandleAudioBecomingNoisy(s.pauseOnUnplug)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.setSkipSilenceEnabled(s.skipSilence)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                EqManager.attach(audioSessionId)
            }
        })
        EqManager.attach(player.audioSessionId)
        playerRef = player
        session = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        playerRef = null
        session?.run {
            player.release()
            release()
        }
        session = null
        EqManager.release()
        super.onDestroy()
    }

    companion object {
        private val ATTRS = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        @Volatile
        private var playerRef: ExoPlayer? = null

        /** Aplica ajustes de reprodução imediatamente (chamar na thread principal). */
        fun applyLive(s: AppSettings) {
            val p = playerRef ?: return
            try {
                p.setHandleAudioBecomingNoisy(s.pauseOnUnplug)
                p.setSkipSilenceEnabled(s.skipSilence)
                p.setAudioAttributes(ATTRS, s.audioFocus)
            } catch (e: Exception) {
            }
        }
    }
}
