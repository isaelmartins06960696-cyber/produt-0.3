package com.reprodutorlivre.app.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore

object MediaRepository {
    const val UNKNOWN_ARTIST = "Artista desconhecido"

    /** tracks = músicas do MediaStore; keys = "nome|tamanho" de todos os arquivos (para evitar duplicatas ao ler pastas). */
    class Loaded(val tracks: List<Track>, val keys: Set<String>)

    fun load(ctx: Context, minDurationMs: Long): Loaded {
        val out = ArrayList<Track>()
        val keys = HashSet<String>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val proj = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.SIZE
        )
        val hasGenre = Build.VERSION.SDK_INT >= 30
        if (hasGenre) proj.add(MediaStore.Audio.Media.GENRE)

        // Não exige IS_MUSIC (músicas baixadas costumam não ter essa marcação); só exclui toques, notificações e alarmes
        val selection = "${MediaStore.Audio.Media.DURATION} >= ${minDurationMs} AND " +
            "COALESCE(${MediaStore.Audio.Media.IS_RINGTONE},0) = 0 AND " +
            "COALESCE(${MediaStore.Audio.Media.IS_NOTIFICATION},0) = 0 AND " +
            "COALESCE(${MediaStore.Audio.Media.IS_ALARM},0) = 0"
        val sort = "${MediaStore.Audio.Media.TITLE} COLLATE LOCALIZED ASC"

        ctx.contentResolver.query(collection, proj.toTypedArray(), selection, null, sort)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iPath = c.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val iGenre = if (hasGenre) c.getColumnIndexOrThrow(MediaStore.Audio.Media.GENRE) else -1
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                keys.add("${c.getString(iName) ?: ""}|${c.getLong(iSize)}")
                val artist = c.getString(iArtist)?.takeIf { it.isNotBlank() && it != "<unknown>" } ?: UNKNOWN_ARTIST
                out.add(
                    Track(
                        id = id,
                        title = c.getString(iTitle) ?: "Sem título",
                        artist = artist,
                        album = c.getString(iAlbum) ?: "",
                        albumId = c.getLong(iAlbumId),
                        durationMs = c.getLong(iDur),
                        genre = if (iGenre >= 0) (c.getString(iGenre) ?: "") else "",
                        folder = (c.getString(iPath) ?: "").trim('/'),
                        uri = ContentUris.withAppendedId(collection, id)
                    )
                )
            }
        }
        return Loaded(out, keys)
    }
}
