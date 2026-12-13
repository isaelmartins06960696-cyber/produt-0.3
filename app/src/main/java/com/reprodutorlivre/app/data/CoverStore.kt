package com.reprodutorlivre.app.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.Normalizer

/** Capas personalizadas, salvas na memória privada do app (não altera os arquivos de música). */
object CoverStore {
    private var dir: File? = null
    private var sp: SharedPreferences? = null

    /** Muda sempre que alguma capa é alterada, para a tela recarregar as imagens. */
    val version = MutableStateFlow(0)

    private val generic = setOf(
        "download", "downloads", "music", "musica", "música", "audio", "áudio", "whatsapp audio",
        "sdcard", "telegram", "telegram audio", "bluetooth", "documents", "media", "songs", "0", "emulated"
    )

    fun init(ctx: Context) {
        if (dir != null) return
        val a = ctx.applicationContext
        dir = File(a.filesDir, "covers").also { it.mkdirs() }
        sp = a.getSharedPreferences("covers", Context.MODE_PRIVATE)
    }

    fun bump() { version.value = version.value + 1 }

    private fun norm(s: String): String =
        Normalizer.normalize(s.lowercase().trim(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Nome do álbum se for um álbum "de verdade" (o Android usa o nome da pasta quando falta a etiqueta). */
    fun realAlbum(t: Track): String? {
        val a = t.album.trim()
        if (a.isEmpty() || a.equals("<unknown>", true)) return null
        val folderName = t.folder.substringAfterLast('/').trim().lowercase()
        if (a.lowercase() == folderName && folderName in generic) return null
        return a
    }

    fun albumKey(t: Track): String? = realAlbum(t)?.let { norm(it) + "|" + norm(t.artist) }

    fun groupKey(t: Track): String = albumKey(t) ?: "t:${t.id}"

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    private fun trackFile(t: Track) = File(dir, "t_${sha(t.id.toString())}.jpg")
    private fun albumFile(t: Track): File? = albumKey(t)?.let { File(dir, "a_${sha(it)}.jpg") }

    /** Capa personalizada da música (tem prioridade) ou do álbum. */
    fun fileFor(t: Track): File? {
        val tf = trackFile(t)
        if (tf.exists()) return tf
        val af = albumFile(t)
        if (af != null && af.exists()) return af
        return null
    }

    private fun decodeBytes(b: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (o.outWidth / sample > 1200 || o.outHeight / sample > 1200) sample *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(b, 0, b.size, o2) ?: return null
        val max = maxOf(bmp.width, bmp.height)
        if (max <= 640) return bmp
        val sc = 640f / max
        return Bitmap.createScaledBitmap(
            bmp, (bmp.width * sc).toInt().coerceAtLeast(1), (bmp.height * sc).toInt().coerceAtLeast(1), true
        )
    }

    private fun write(target: File, bmp: Bitmap): Boolean = try {
        FileOutputStream(target).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    } catch (e: Exception) {
        false
    }

    /** Salva a imagem como capa da música (album = false) ou do álbum inteiro (album = true). */
    fun saveBytes(t: Track, album: Boolean, bytes: ByteArray): Boolean {
        val bmp = decodeBytes(bytes) ?: return false
        val af = albumFile(t)
        val target = if (album && af != null) af else trackFile(t)
        val ok = write(target, bmp)
        if (ok && album && af != null) trackFile(t).delete()
        return ok
    }

    fun saveFromUri(ctx: Context, t: Track, album: Boolean, uri: Uri): Boolean = try {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes == null || bytes.size > 25_000_000) false else saveBytes(t, album, bytes)
    } catch (e: Exception) {
        false
    }

    fun remove(t: Track, album: Boolean) {
        trackFile(t).delete()
        if (album) albumFile(t)?.delete()
    }

    fun clearAll() {
        dir?.listFiles()?.forEach { it.delete() }
        sp?.edit()?.clear()?.apply()
    }

    fun wasTried(key: String): Boolean = sp?.getStringSet("tried", emptySet())?.contains(key) == true

    fun markTried(key: String) {
        val p = sp ?: return
        val s = HashSet(p.getStringSet("tried", emptySet()) ?: emptySet())
        s.add(key)
        p.edit().putStringSet("tried", s).apply()
    }
}
