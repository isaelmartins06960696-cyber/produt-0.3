package com.reprodutorlivre.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Busca de capas na internet usando o MusicBrainz (catálogo) e o Cover Art Archive (imagens),
 * dois serviços abertos e gratuitos.
 */
object CoverService {
    class Candidate(val path: String, val preview: ByteArray)

    private const val UA = "ReprodutorLivre/1.0 (app Android de codigo aberto)"
    private val mbMutex = Mutex()
    private var lastMb = 0L

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun clean(s: String) = s.replace("\"", " ").replace("\\", " ").trim()

    private fun http(url: String): ByteArray? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", UA)
            val code = c.responseCode
            if (code == 404 || code == 400) return null
            if (code != 200) throw IOException("HTTP $code")
            if (c.contentLengthLong > 8_000_000) return null
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    /** O MusicBrainz pede no máximo 1 requisição por segundo. */
    private suspend fun mbGet(url: String): String? = mbMutex.withLock {
        val wait = 1100 - (System.currentTimeMillis() - lastMb)
        if (wait > 0) delay(wait)
        lastMb = System.currentTimeMillis()
        withContext(Dispatchers.IO) { http(url)?.toString(Charsets.UTF_8) }
    }

    private suspend fun searchGroups(query: String, minScore: Int): List<String> {
        val body = mbGet("https://musicbrainz.org/ws/2/release-group/?query=${enc(query)}&fmt=json&limit=8") ?: return emptyList()
        val arr = JSONObject(body).optJSONArray("release-groups") ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optInt("score", 100) >= minScore) out.add("release-group/" + o.getString("id"))
        }
        return out
    }

    private suspend fun searchRecordings(query: String, minScore: Int): List<String> {
        val body = mbGet("https://musicbrainz.org/ws/2/recording/?query=${enc(query)}&fmt=json&limit=5") ?: return emptyList()
        val arr = JSONObject(body).optJSONArray("recordings") ?: return emptyList()
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optInt("score", 100) < minScore) continue
            val rels = o.optJSONArray("releases") ?: continue
            for (j in 0 until rels.length()) out.add("release/" + rels.getJSONObject(j).getString("id"))
        }
        return out.toList()
    }

    /** Caminhos do Cover Art Archive candidatos para a música (álbum primeiro, depois a faixa). */
    private suspend fun findPaths(t: Track, minScore: Int): List<String> {
        val album = CoverStore.realAlbum(t)
        val artist = if (t.artist == MediaRepository.UNKNOWN_ARTIST) null else t.artist
        val paths = LinkedHashSet<String>()
        if (album != null) {
            val q = StringBuilder("releasegroup:\"${clean(album)}\"")
            if (artist != null) q.append(" AND artist:\"${clean(artist)}\"")
            paths.addAll(searchGroups(q.toString(), minScore))
        }
        if (paths.size < 3) {
            var title = t.title
            var art = artist
            if (art == null && title.contains(" - ")) {
                art = title.substringBefore(" - ").trim()
                title = title.substringAfter(" - ").trim()
            }
            val q = StringBuilder("recording:\"${clean(title)}\"")
            if (art != null) q.append(" AND artist:\"${clean(art)}\"")
            paths.addAll(searchRecordings(q.toString(), minScore))
        }
        return paths.toList()
    }

    /** Para a tela de edição: várias opções com miniatura. */
    suspend fun candidates(t: Track): List<Candidate> {
        val paths = findPaths(t, 0).take(8)
        return coroutineScope {
            paths.map { p ->
                async(Dispatchers.IO) {
                    try {
                        http("https://coverartarchive.org/$p/front-250")?.let { Candidate(p, it) }
                    } catch (e: Exception) {
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    suspend fun fetchFull(c: Candidate): ByteArray? = withContext(Dispatchers.IO) {
        http("https://coverartarchive.org/${c.path}/front-500")
    }

    /** Para a busca automática: só aceita resultados com boa correspondência e usa o primeiro que tiver imagem. */
    suspend fun firstCover(t: Track): ByteArray? {
        for (p in findPaths(t, 85).take(4)) {
            val bytes = withContext(Dispatchers.IO) {
                try { http("https://coverartarchive.org/$p/front-500") } catch (e: IOException) { null }
            }
            if (bytes != null) return bytes
        }
        return null
    }

    /** A música já tem imagem dentro do arquivo (ou o Android já achou uma)? */
    fun hasEmbeddedArt(ctx: Context, t: Track): Boolean {
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(ctx, t.uri)
            if (mmr.embeddedPicture != null) return true
        } catch (e: Exception) {
        } finally {
            try { mmr.release() } catch (e: Exception) {}
        }
        return try {
            ctx.contentResolver.loadThumbnail(t.uri, Size(64, 64), null).recycle()
            true
        } catch (e: Exception) {
            false
        }
    }

    fun isUnmetered(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val n = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(n) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
