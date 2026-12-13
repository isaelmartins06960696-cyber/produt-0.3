package com.reprodutorlivre.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Busca letras no LRCLIB (https://lrclib.net), serviço aberto e gratuito, sem chave de API. */
object LyricsService {
    private const val BASE = "https://lrclib.net/api"

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Retorna o texto da letra, ou null se não encontrada. Lança IOException se não houver conexão. */
    suspend fun fetch(track: Track): String? = withContext(Dispatchers.IO) {
        var artist = if (track.artist == MediaRepository.UNKNOWN_ARTIST) "" else track.artist
        var title = track.title
        // Arquivos baixados costumam ter o título "Artista - Música"
        if (artist.isEmpty() && title.contains(" - ")) {
            artist = title.substringBefore(" - ").trim()
            title = title.substringAfter(" - ").trim()
        }
        title = cleanTitle(title)

        // 1) Busca exata
        val secs = track.durationMs / 1000
        val exactUrl = "$BASE/get?track_name=${enc(title)}&artist_name=${enc(artist)}" +
            "&album_name=${enc(track.album)}&duration=$secs"
        httpGet(exactUrl)?.let { body -> extract(JSONObject(body))?.let { return@withContext it } }

        // 2) Busca por título (+ artista)
        val searchUrl = "$BASE/search?track_name=${enc(title)}" + if (artist.isNotEmpty()) "&artist_name=${enc(artist)}" else ""
        pickFromArray(httpGet(searchUrl), secs)?.let { return@withContext it }

        // 3) Busca livre
        val q = if (artist.isNotEmpty()) "$artist $title" else title
        pickFromArray(httpGet("$BASE/search?q=${enc(q)}"), secs)
    }

    private fun pickFromArray(body: String?, secs: Long): String? {
        if (body == null) return null
        val arr = JSONArray(body)
        var best: String? = null
        var bestDiff = Long.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val text = extract(o) ?: continue
            val diff = if (o.isNull("duration")) 999 else Math.abs(o.getDouble("duration").toLong() - secs)
            if (diff < bestDiff) { best = text; bestDiff = diff }
        }
        return best
    }

    private fun str(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.getString(key)

    private fun extract(o: JSONObject): String? {
        val plain = str(o, "plainLyrics").trim()
        if (plain.isNotEmpty()) return plain
        val synced = str(o, "syncedLyrics")
        if (synced.isNotBlank()) {
            return synced.replace(Regex("\\[\\d+:\\d+(?:[.:]\\d+)?]\\s?"), "").trim().ifEmpty { null }
        }
        return null
    }

    private fun cleanTitle(t: String): String =
        t.replace(Regex("\\s*[\\(\\[](official|lyric|audio|video|clipe|áudio|letra)[^\\)\\]]*[\\)\\]]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ").trim()

    private fun httpGet(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", "ReprodutorLivre/1.0 (app Android de código aberto)")
            val code = conn.responseCode
            if (code == 404) return null
            if (code != 200) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
