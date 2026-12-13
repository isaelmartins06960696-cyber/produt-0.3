package com.reprodutorlivre.app.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract

object FolderUtil {
    /** Caminho relativo da pasta (ex.: "Music/Rock"), como aparece em RELATIVE_PATH do MediaStore. */
    fun relOf(treeUri: Uri): String =
        DocumentsContract.getTreeDocumentId(treeUri).substringAfter(':', "").trim('/')

    fun label(treeUriString: String): String {
        val id = DocumentsContract.getTreeDocumentId(Uri.parse(treeUriString))
        val vol = id.substringBefore(':')
        val rel = id.substringAfter(':', "").trim('/')
        val v = if (vol == "primary") "Armazenamento interno" else "Cartão ($vol)"
        return if (rel.isEmpty()) v else "$v/$rel"
    }
}

/** Lê arquivos de áudio diretamente de uma pasta escolhida pelo usuário (Storage Access Framework). */
object SafScanner {
    private val exts = setOf(
        "mp3", "m4a", "m4b", "aac", "flac", "ogg", "oga", "opus", "wav", "wave",
        "amr", "awb", "mka", "3gp", "3ga", "mp2", "ac3", "mp4"
    )
    private val skipExts = setOf("m3u", "m3u8", "pls")

    private class Entry(val id: String, val name: String, val mime: String, val size: Long)

    fun scan(ctx: Context, tree: Uri, known: Set<String>, minDurationMs: Long): List<Track> {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val rel = rootId.substringAfter(':', "").trim('/')
        val out = ArrayList<Track>()
        walk(ctx, tree, rootId, rel, known, minDurationMs, out, 0)
        return out
    }

    private fun children(ctx: Context, tree: Uri, docId: String): List<Entry> {
        val res = ArrayList<Entry>()
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val proj = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        try {
            ctx.contentResolver.query(uri, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    res.add(Entry(id, c.getString(1) ?: "", c.getString(2) ?: "", if (c.isNull(3)) 0L else c.getLong(3)))
                }
            }
        } catch (e: Exception) {
            // pasta inacessível
        }
        return res
    }

    private fun walk(
        ctx: Context, tree: Uri, docId: String, rel: String, known: Set<String>,
        minDurationMs: Long, out: MutableList<Track>, depth: Int
    ) {
        if (depth > 15) return
        for (e in children(ctx, tree, docId)) {
            if (e.mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                walk(ctx, tree, e.id, "$rel/${e.name}".trim('/'), known, minDurationMs, out, depth + 1)
                continue
            }
            val ext = e.name.substringAfterLast('.', "").lowercase()
            if (ext in skipExts) continue
            if (!e.mime.startsWith("audio/") && ext !in exts) continue
            if ("${e.name}|${e.size}" in known) continue
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, e.id)
            val t = readTrack(ctx, uri, e.name, rel, minDurationMs) ?: continue
            out.add(t)
        }
    }

    private fun readTrack(ctx: Context, uri: Uri, fileName: String, rel: String, minDurationMs: Long): Track? {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var genre: String? = null
        var dur = 0L
        val mmr = MediaMetadataRetriever()
        try {
            mmr.setDataSource(ctx, uri)
            title = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            genre = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            // sem etiquetas legíveis: usa o nome do arquivo
        } finally {
            try { mmr.release() } catch (e: Exception) {}
        }
        if (dur > 0L && dur < minDurationMs) return null
        val id = -(Math.abs(uri.toString().hashCode().toLong()) + 1)
        return Track(
            id = id,
            title = title?.takeIf { it.isNotBlank() } ?: fileName.substringBeforeLast('.'),
            artist = artist?.takeIf { it.isNotBlank() } ?: MediaRepository.UNKNOWN_ARTIST,
            album = album ?: "",
            albumId = 0L,
            durationMs = dur,
            genre = genre ?: "",
            folder = rel,
            uri = uri
        )
    }
}
