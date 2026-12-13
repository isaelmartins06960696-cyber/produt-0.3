package com.reprodutorlivre.app

import android.app.Application
import android.content.ComponentName
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.reprodutorlivre.app.data.AppDb
import com.reprodutorlivre.app.data.CoverService
import com.reprodutorlivre.app.data.CoverStore
import com.reprodutorlivre.app.data.FolderUtil
import com.reprodutorlivre.app.data.SafScanner
import com.reprodutorlivre.app.data.MediaRepository
import com.reprodutorlivre.app.data.Playlist
import com.reprodutorlivre.app.data.LyricsService
import com.reprodutorlivre.app.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

sealed interface LyricsUi {
    data object Idle : LyricsUi
    data object Loading : LyricsUi
    data object NotFound : LyricsUi
    data class Error(val msg: String) : LyricsUi
    data class Found(val text: String) : LyricsUi
}

data class SearchHit(val track: Track, val snippet: String?)

class PlayerViewModel(private val app: Application) : AndroidViewModel(app) {
    private val db = AppDb.get(app)

    // ---------- Biblioteca ----------
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var libraryError by mutableStateOf<String?>(null)
        private set
    private var trackMap by mutableStateOf<Map<Long, Track>>(emptyMap())
    private val extras = HashMap<Long, Track>()
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var lyricIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    // ---------- Reprodução ----------
    private var controller: MediaController? = null
    var isPlaying by mutableStateOf(false)
        private set
    var currentId by mutableStateOf<Long?>(null)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var queueIds by mutableStateOf<List<Long>>(emptyList())
        private set
    var sleepRemainingSec by mutableIntStateOf(0)
        private set
    var requestOpenNow by mutableStateOf(false)

    val currentTrack: Track? get() = currentId?.let { trackMap[it] }
    fun trackById(id: Long): Track? = trackMap[id]

    private var pendingUri: Uri? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@PlayerViewModel.isPlaying = isPlaying
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            currentId = mediaItem?.mediaId?.toLongOrNull()
            controller?.let { durationMs = it.duration.coerceAtLeast(0L); positionMs = 0L }
            onTrackChanged()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            controller?.let { c ->
                queueIds = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            controller?.let { durationMs = it.duration.coerceAtLeast(0L) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            shuffle = shuffleModeEnabled
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            this@PlayerViewModel.repeatMode = repeatMode
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            speed = playbackParameters.speed
        }
    }

    init {
        Prefs.init(app)
        CoverStore.init(app)
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            try {
                val c = future.get()
                controller = c
                c.addListener(listener)
                currentId = c.currentMediaItem?.mediaId?.toLongOrNull()
                isPlaying = c.isPlaying
                shuffle = c.shuffleModeEnabled
                repeatMode = c.repeatMode
                speed = c.playbackParameters.speed
                queueIds = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull() }
                onTrackChanged()
                pendingUri?.let { pendingUri = null; openExternal(it) }
            } catch (e: Exception) {
                // sem controlador
            }
        }, ContextCompat.getMainExecutor(app))

        viewModelScope.launch {
            while (true) {
                controller?.let {
                    if (it.isPlaying) {
                        positionMs = it.currentPosition
                        durationMs = it.duration.coerceAtLeast(0L)
                    }
                }
                delay(400)
            }
        }
    }

    // ---------- Carregar biblioteca ----------
    private var libJob: Job? = null
    private val safCache = ConcurrentHashMap<String, List<Track>>()

    fun loadLibrary(force: Boolean = false) {
        if (force) safCache.clear()
        libJob?.cancel()
        loading = true
        libJob = viewModelScope.launch {
            val st = Prefs.state.value
            val minMs = st.minDurationSec * 1000L
            var error: String? = null
            val media = withContext(Dispatchers.IO) {
                try {
                    MediaRepository.load(app, minMs)
                } catch (e: Exception) {
                    error = e.message ?: e.toString()
                    MediaRepository.Loaded(emptyList(), emptySet())
                }
            }
            libraryError = error
            val extra = withContext(Dispatchers.IO) {
                val all = ArrayList<Track>()
                for (f in st.folders) {
                    val cached = safCache[f]
                    if (cached != null) { all.addAll(cached); continue }
                    val found = try { SafScanner.scan(app, Uri.parse(f), media.keys, minMs) } catch (e: Exception) { emptyList() }
                    safCache[f] = found
                    all.addAll(found)
                }
                all
            }
            var list = (media.tracks + extra).distinctBy { it.id }
            if (!st.scanAll) {
                val allowed = st.folders.map { try { FolderUtil.relOf(Uri.parse(it)) } catch (e: Exception) { "" } }
                list = list.filter { t -> allowed.any { a -> a.isEmpty() || t.folder.equals(a, true) || t.folder.startsWith("$a/", true) } }
            }
            if (st.ignored.isNotEmpty()) {
                list = list.filter { t -> st.ignored.none { ig -> t.folder.equals(ig, true) || t.folder.startsWith("$ig/", true) } }
            }
            list = if (st.sortMode == 1) {
                list.sortedWith(
                    compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.artist }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                )
            } else {
                list.sortedWith(compareBy<Track, String>(String.CASE_INSENSITIVE_ORDER) { it.title })
            }
            val ids = withContext(Dispatchers.IO) { db.trackIdsWithLyrics() }
            val pls = withContext(Dispatchers.IO) { db.playlists() }
            tracks = list
            trackMap = list.associateBy { it.id } + extras
            lyricIds = ids
            playlists = pls
            loading = false
            if (lyrics is LyricsUi.Idle) onTrackChanged()
            if (st.autoCovers && !autoCoverStarted && list.isNotEmpty()) {
                autoCoverStarted = true
                startCoverBulk(auto = true)
            }
        }
    }

    // ---------- Ajustes ----------
    fun updateSettings(block: (AppSettings) -> AppSettings) {
        Prefs.update(block)
        PlaybackService.applyLive(Prefs.state.value)
    }

    fun addScanFolder(uri: Uri) {
        val s = uri.toString()
        if (s in Prefs.state.value.folders) return
        updateSettings { it.copy(folders = it.folders + s) }
        loadLibrary(force = true)
    }

    fun removeScanFolder(s: String) {
        updateSettings { it.copy(folders = it.folders - s) }
        safCache.remove(s)
        loadLibrary()
    }

    fun addIgnoredFolder(uri: Uri) {
        val rel = try { FolderUtil.relOf(uri) } catch (e: Exception) { "" }
        if (rel.isEmpty() || rel in Prefs.state.value.ignored) return
        updateSettings { it.copy(ignored = it.ignored + rel) }
        loadLibrary()
    }

    fun removeIgnoredFolder(rel: String) {
        updateSettings { it.copy(ignored = it.ignored - rel) }
        loadLibrary()
    }

    fun clearAllLyrics() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.clearLyrics() }
            lyricIds = emptySet()
            lyrics = LyricsUi.Idle
        }
    }

    // ---------- Controles ----------
    fun playList(list: List<Track>, index: Int) {
        val c = controller ?: return
        if (list.isEmpty()) return
        val max = 500
        val start = if (list.size > max) (index - max / 2).coerceIn(0, list.size - max) else 0
        val window = list.subList(start, minOf(list.size, start + max))
        c.setMediaItems(window.map { it.toMediaItem() }, (index - start).coerceAtLeast(0), 0L)
        c.prepare()
        c.play()
    }

    fun playShuffled(list: List<Track>) = playList(list.shuffled(), 0)

    fun playNext(t: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) playList(listOf(t), 0)
        else c.addMediaItem(c.currentMediaItemIndex + 1, t.toMediaItem())
    }

    fun addToQueue(t: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) playList(listOf(t), 0) else c.addMediaItem(t.toMediaItem())
    }

    fun playQueueIndex(i: Int) {
        val c = controller ?: return
        c.seekToDefaultPosition(i)
        c.play()
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        positionMs = ms
    }

    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun changeSpeed(v: Float) { controller?.setPlaybackSpeed(v); speed = v }

    private var sleepJob: Job? = null
    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) { sleepRemainingSec = 0; return }
        sleepRemainingSec = minutes * 60
        sleepJob = viewModelScope.launch {
            while (sleepRemainingSec > 0) { delay(1000); sleepRemainingSec-- }
            controller?.pause()
        }
    }

    // ---------- Abrir arquivo de fora (ex.: música recém-baixada) ----------
    fun openExternal(uri: Uri) {
        if (controller == null) { pendingUri = uri; return }
        viewModelScope.launch {
            val t = withContext(Dispatchers.IO) { resolveExternal(uri) }
            if (trackMap[t.id] == null) {
                extras[t.id] = t
                trackMap = trackMap + (t.id to t)
            }
            val idx = tracks.indexOfFirst { it.id == t.id }
            if (idx >= 0) playList(tracks, idx) else playList(listOf(t), 0)
            requestOpenNow = true
        }
    }

    fun openExternalMany(uris: List<Uri>) {
        if (controller == null || uris.isEmpty()) return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { uris.map { resolveExternal(it) } }
            for (t in list) {
                if (trackMap[t.id] == null) {
                    extras[t.id] = t
                    trackMap = trackMap + (t.id to t)
                }
            }
            playList(list, 0)
            requestOpenNow = true
        }
    }

    private fun resolveExternal(uri: Uri): Track {
        tracks.firstOrNull { it.uri == uri }?.let { return it }
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var dur = 0L
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(app, uri)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
        } finally {
            try { mmr.release() } catch (e: Exception) {}
        }
        if (title.isNullOrBlank()) {
            try {
                app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) title = it.getString(0)?.substringBeforeLast('.')
                }
            } catch (e: Exception) {
            }
        }
        if (title.isNullOrBlank()) title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Música"
        val finalTitle: String = title ?: "Música"
        val n = normalize(finalTitle)
        val match = tracks.firstOrNull {
            normalize(it.title) == n && (artist.isNullOrBlank() || normalize(it.artist) == normalize(artist!!))
        }
        if (match != null) return match
        val fakeId = -(Math.abs(uri.toString().hashCode().toLong()) + 1)
        return Track(
            id = fakeId,
            title = finalTitle,
            artist = artist?.takeIf { it.isNotBlank() } ?: MediaRepository.UNKNOWN_ARTIST,
            album = album ?: "",
            albumId = 0L,
            durationMs = dur,
            genre = "",
            folder = "",
            uri = uri
        )
    }

    // ---------- Letras ----------
    var lyrics by mutableStateOf<LyricsUi>(LyricsUi.Idle)
        private set

    private val autoTried = HashSet<Long>()

    private fun onTrackChanged() {
        val t = currentTrack
        lyrics = LyricsUi.Idle
        if (t == null) return
        viewModelScope.launch {
            val txt = withContext(Dispatchers.IO) { db.getLyrics(t.id) }
            if (currentId != t.id) return@launch
            if (txt != null) lyrics = LyricsUi.Found(txt)
            else if (Prefs.state.value.autoLyrics && autoTried.add(t.id)) fetchLyrics()
        }
    }

    fun fetchLyrics() {
        val t = currentTrack ?: return
        lyrics = LyricsUi.Loading
        viewModelScope.launch {
            try {
                val txt = LyricsService.fetch(t)
                if (txt == null) {
                    if (currentId == t.id) lyrics = LyricsUi.NotFound
                } else {
                    withContext(Dispatchers.IO) { db.saveLyrics(t.id, t.title, t.artist, txt) }
                    lyricIds = lyricIds + t.id
                    if (currentId == t.id) lyrics = LyricsUi.Found(txt)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (currentId == t.id) lyrics = LyricsUi.Error("Não foi possível buscar agora. Verifique a conexão com a internet.")
            }
        }
    }

    // Busca de letras em lote (biblioteca inteira)
    var bulkRunning by mutableStateOf(false)
        private set
    var bulkDone by mutableIntStateOf(0)
        private set
    var bulkTotal by mutableIntStateOf(0)
        private set
    var bulkFound by mutableIntStateOf(0)
        private set
    var bulkMessage by mutableStateOf<String?>(null)
        private set
    private var bulkJob: Job? = null

    fun startBulk() {
        if (bulkJob?.isActive == true) return
        val pending = tracks.filter { it.id !in lyricIds }
        bulkTotal = pending.size; bulkDone = 0; bulkFound = 0; bulkMessage = null
        if (pending.isEmpty()) { bulkMessage = "Todas as músicas já têm letra."; return }
        bulkRunning = true
        bulkJob = viewModelScope.launch {
            var errors = 0
            for (t in pending) {
                if (!isActive) break
                try {
                    val txt = LyricsService.fetch(t)
                    errors = 0
                    if (txt != null) {
                        withContext(Dispatchers.IO) { db.saveLyrics(t.id, t.title, t.artist, txt) }
                        lyricIds = lyricIds + t.id
                        bulkFound++
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors++
                    if (errors >= 5) { bulkMessage = "Interrompido: sem conexão com o serviço de letras."; break }
                }
                bulkDone++
                delay(250)
            }
            bulkRunning = false
        }
    }

    fun stopBulk() { bulkJob?.cancel(); bulkRunning = false }

    // ---------- Pesquisa ----------
    var searchQuery by mutableStateOf("")
        private set
    var searchResults by mutableStateOf<List<SearchHit>>(emptyList())
        private set
    private var searchJob: Job? = null

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    fun search(q: String, inLyrics: Boolean) {
        searchQuery = q
        searchJob?.cancel()
        if (q.isBlank()) { searchResults = emptyList(); return }
        searchJob = viewModelScope.launch {
            delay(250)
            val res = withContext(Dispatchers.IO) {
                val n = normalize(q.trim())
                val snippets = if (inLyrics) db.searchLyrics(q) else emptyMap()
                val hits = ArrayList<SearchHit>()
                val seen = HashSet<Long>()
                for (t in tracks) {
                    if (normalize(t.title).contains(n) || normalize(t.artist).contains(n) || normalize(t.album).contains(n)) {
                        hits.add(SearchHit(t, snippets[t.id])); seen.add(t.id)
                    }
                }
                for ((id, snip) in snippets) {
                    if (id in seen) continue
                    val t = trackMap[id] ?: continue
                    hits.add(SearchHit(t, snip))
                }
                hits
            }
            searchResults = res
        }
    }

    // ---------- Capas ----------
    private var autoCoverStarted = false
    var coverRunning by mutableStateOf(false)
        private set
    var coverDone by mutableIntStateOf(0)
        private set
    var coverTotal by mutableIntStateOf(0)
        private set
    var coverFound by mutableIntStateOf(0)
        private set
    var coverMessage by mutableStateOf<String?>(null)
        private set
    private var coverJob: Job? = null

    fun searchCovers(t: Track, onResult: (List<CoverService.Candidate>) -> Unit) {
        viewModelScope.launch {
            val r = try { CoverService.candidates(t) } catch (e: CancellationException) { throw e } catch (e: Exception) { emptyList() }
            onResult(r)
        }
    }

    fun applyCandidate(t: Track, c: CoverService.Candidate, album: Boolean, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val bytes = CoverService.fetchFull(c)
                    bytes != null && CoverStore.saveBytes(t, album, bytes)
                } catch (e: Exception) {
                    false
                }
            }
            if (ok) CoverStore.bump()
            done(ok)
        }
    }

    fun setCoverFromUri(t: Track, uri: Uri, album: Boolean, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { CoverStore.saveFromUri(app, t, album, uri) }
            if (ok) CoverStore.bump()
            done(ok)
        }
    }

    fun removeCover(t: Track, album: Boolean) {
        CoverStore.remove(t, album)
        CoverStore.bump()
    }

    fun clearAllCovers() {
        CoverStore.clearAll()
        CoverStore.bump()
    }

    fun stopCoverBulk() { coverJob?.cancel(); coverRunning = false }

    /** Procura sozinho as capas que faltam (uma por álbum). auto = true respeita tentativas anteriores. */
    fun startCoverBulk(auto: Boolean) {
        if (coverJob?.isActive == true) return
        val st = Prefs.state.value
        if (st.coversWifiOnly && !CoverService.isUnmetered(app)) {
            if (!auto) coverMessage = "Conecte-se a uma rede Wi-Fi ou desligue \"Somente no Wi-Fi\"."
            return
        }
        coverJob = viewModelScope.launch {
            coverRunning = true
            coverMessage = null
            coverDone = 0
            coverFound = 0
            val snapshot = tracks
            val pending = withContext(Dispatchers.IO) {
                snapshot.groupBy { CoverStore.groupKey(it) }
                    .filter { (key, list) ->
                        val t = list.first()
                        CoverStore.fileFor(t) == null &&
                            !(auto && CoverStore.wasTried(key)) &&
                            !CoverService.hasEmbeddedArt(app, t)
                    }
                    .map { (key, list) -> key to list.first() }
            }
            coverTotal = pending.size
            var errors = 0
            for ((key, t) in pending) {
                if (!isActive) break
                try {
                    val bytes = CoverService.firstCover(t)
                    val saved = bytes != null && withContext(Dispatchers.IO) {
                        CoverStore.saveBytes(t, CoverStore.albumKey(t) != null, bytes)
                    }
                    if (saved) {
                        coverFound++
                        if (coverFound % 5 == 0) CoverStore.bump()
                    } else {
                        CoverStore.markTried(key)
                    }
                    errors = 0
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    errors++
                    if (errors >= 5) { coverMessage = "Interrompido: sem conexão com o serviço de capas."; break }
                }
                coverDone++
            }
            if (coverFound > 0) CoverStore.bump()
            if (coverMessage == null && pending.isEmpty() && !auto) coverMessage = "Nenhuma capa faltando."
            coverRunning = false
        }
    }

    // ---------- Playlists ----------
    private fun refreshPlaylists() {
        viewModelScope.launch { playlists = withContext(Dispatchers.IO) { db.playlists() } }
    }

    fun createPlaylist(name: String, addTrackId: Long? = null) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val id = db.createPlaylist(name.trim())
                if (addTrackId != null) db.addToPlaylist(id, addTrackId)
            }
            playlists = withContext(Dispatchers.IO) { db.playlists() }
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch { withContext(Dispatchers.IO) { db.deletePlaylist(id) }; refreshPlaylists() }
    }

    fun addToPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch { withContext(Dispatchers.IO) { db.addToPlaylist(playlistId, trackId) }; refreshPlaylists() }
    }

    fun removeFromPlaylist(playlistId: Long, trackId: Long) {
        viewModelScope.launch { withContext(Dispatchers.IO) { db.removeFromPlaylist(playlistId, trackId) }; refreshPlaylists() }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        super.onCleared()
    }
}
