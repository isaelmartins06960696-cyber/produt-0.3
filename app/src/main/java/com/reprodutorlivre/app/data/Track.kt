package com.reprodutorlivre.app.data

import android.content.ContentUris
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

data class Track(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val genre: String,
    val folder: String,
    val uri: Uri
) {
    fun toMediaItem(): MediaItem {
        val art = CoverStore.fileFor(this)?.let { Uri.fromFile(it) }
            ?: ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(art)
                    .build()
            )
            .build()
    }
}

data class Playlist(val id: Long, val name: String, val trackIds: List<Long>)
