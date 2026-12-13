package com.reprodutorlivre.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Banco local: letras salvas, índice de busca por letra (FTS4) e playlists. */
class AppDb private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "player.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE lyrics(track_id INTEGER PRIMARY KEY, title TEXT, artist TEXT, body TEXT NOT NULL)")
        db.execSQL("CREATE VIRTUAL TABLE lyrics_fts USING fts4(title, artist, body, tokenize=unicode61)")
        db.execSQL("CREATE TABLE playlists(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE playlist_tracks(playlist_id INTEGER NOT NULL, track_id INTEGER NOT NULL, pos INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    // ---------- Letras ----------

    fun saveLyrics(trackId: Long, title: String, artist: String, body: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "INSERT OR REPLACE INTO lyrics(track_id,title,artist,body) VALUES(?,?,?,?)",
                arrayOf<Any?>(trackId, title, artist, body)
            )
            db.execSQL("DELETE FROM lyrics_fts WHERE docid=?", arrayOf<Any?>(trackId))
            db.execSQL(
                "INSERT INTO lyrics_fts(docid,title,artist,body) VALUES(?,?,?,?)",
                arrayOf<Any?>(trackId, title, artist, body)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getLyrics(trackId: Long): String? =
        readableDatabase.rawQuery("SELECT body FROM lyrics WHERE track_id=?", arrayOf(trackId.toString())).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun trackIdsWithLyrics(): Set<Long> {
        val out = HashSet<Long>()
        readableDatabase.rawQuery("SELECT track_id FROM lyrics", null).use { while (it.moveToNext()) out.add(it.getLong(0)) }
        return out
    }

    fun clearLyrics() {
        val db = writableDatabase
        db.execSQL("DELETE FROM lyrics")
        db.execSQL("DELETE FROM lyrics_fts")
    }

    /** Busca por palavras/frase dentro das letras. Retorna trackId -> trecho encontrado. */
    fun searchLyrics(query: String): Map<Long, String> {
        val terms = query.split(Regex("\\s+"))
            .map { it.replace(Regex("[^\\p{L}\\p{N}]"), "").lowercase() }
            .filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyMap()
        val match = terms.joinToString(" ") { "body:$it*" }
        val out = LinkedHashMap<Long, String>()
        try {
            readableDatabase.rawQuery(
                "SELECT docid, snippet(lyrics_fts, '[', ']', '…', 2, 14) FROM lyrics_fts WHERE lyrics_fts MATCH ? LIMIT 200",
                arrayOf(match)
            ).use { while (it.moveToNext()) out[it.getLong(0)] = (it.getString(1) ?: "").replace('\n', ' ') }
        } catch (e: Exception) {
            // consulta inválida: ignora
        }
        return out
    }

    // ---------- Playlists ----------

    fun playlists(): List<Playlist> {
        val db = readableDatabase
        val out = ArrayList<Playlist>()
        db.rawQuery("SELECT id, name FROM playlists ORDER BY name COLLATE NOCASE", null).use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = c.getString(1)
                val ids = ArrayList<Long>()
                db.rawQuery(
                    "SELECT track_id FROM playlist_tracks WHERE playlist_id=? ORDER BY pos",
                    arrayOf(id.toString())
                ).use { c2 -> while (c2.moveToNext()) ids.add(c2.getLong(0)) }
                out.add(Playlist(id, name, ids))
            }
        }
        return out
    }

    fun createPlaylist(name: String): Long {
        val db = writableDatabase
        db.execSQL("INSERT INTO playlists(name) VALUES(?)", arrayOf<Any?>(name))
        return db.rawQuery("SELECT last_insert_rowid()", null).use { it.moveToFirst(); it.getLong(0) }
    }

    fun deletePlaylist(id: Long) {
        val db = writableDatabase
        db.execSQL("DELETE FROM playlist_tracks WHERE playlist_id=?", arrayOf<Any?>(id))
        db.execSQL("DELETE FROM playlists WHERE id=?", arrayOf<Any?>(id))
    }

    fun addToPlaylist(playlistId: Long, trackId: Long) {
        val db = writableDatabase
        val exists = db.rawQuery(
            "SELECT 1 FROM playlist_tracks WHERE playlist_id=? AND track_id=?",
            arrayOf(playlistId.toString(), trackId.toString())
        ).use { it.moveToFirst() }
        if (exists) return
        val pos = db.rawQuery(
            "SELECT COALESCE(MAX(pos),-1)+1 FROM playlist_tracks WHERE playlist_id=?",
            arrayOf(playlistId.toString())
        ).use { it.moveToFirst(); it.getInt(0) }
        db.execSQL("INSERT INTO playlist_tracks(playlist_id,track_id,pos) VALUES(?,?,?)", arrayOf<Any?>(playlistId, trackId, pos))
    }

    fun removeFromPlaylist(playlistId: Long, trackId: Long) {
        writableDatabase.execSQL(
            "DELETE FROM playlist_tracks WHERE playlist_id=? AND track_id=?",
            arrayOf<Any?>(playlistId, trackId)
        )
    }

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(ctx: Context): AppDb =
            inst ?: synchronized(this) { inst ?: AppDb(ctx.applicationContext).also { inst = it } }
    }
}
