package org.akanework.gramophone.logic

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.ui.MainActivity
import org.json.JSONObject
import java.io.File

/** Tag and cover edits that live inside this app only; the song files are never written. */
object P3xEdits {
    private fun prefs(c: Context) = c.getSharedPreferences("p3x_edits", 0)

    @Volatile
    private var cache: Map<String, JSONObject>? = null

    private fun all(c: Context): Map<String, JSONObject> = cache ?: prefs(c.applicationContext).all
        .mapNotNull { (k, v) ->
            try { k to JSONObject(v as String) } catch (_: Exception) { null }
        }.toMap().also { cache = it }

    fun get(c: Context, id: String): JSONObject? = all(c)[id]

    fun text(o: JSONObject?, key: String): String? = o?.optString(key, "")?.takeIf { it.isNotEmpty() }

    fun cover(o: JSONObject?): Uri? =
        text(o, "c")?.let { File(it) }?.takeIf { it.exists() }?.let { Uri.fromFile(it) }

    /** Stable made-up id for a renamed artist or album, always negative. */
    fun fakeId(name: String): Long = -2L - (name.hashCode().toLong() and 0x7fffffffL)

    private fun save(c: Context, id: String, o: JSONObject?) {
        val e = prefs(c).edit()
        if (o == null) e.remove(id) else e.putString(id, o.toString())
        e.apply()
        cache = null
    }

    /** Updates the copies already sitting in the queue, then reloads the library. */
    private fun publish(a: MainActivity, item: MediaItem) {
        a.getPlayer()?.let { p ->
            for (i in 0 until p.mediaItemCount) {
                val old = p.getMediaItemAt(i)
                if (old.mediaId != item.mediaId) continue
                val meta = old.mediaMetadata.buildUpon()
                    .setTitle(item.mediaMetadata.title)
                    .setArtist(item.mediaMetadata.artist)
                    .setAlbumTitle(item.mediaMetadata.albumTitle)
                    .setArtworkUri(item.mediaMetadata.artworkUri)
                    .setExtras(Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY))
                    .build()
                p.replaceMediaItem(i, old.buildUpon().setMediaMetadata(meta).build())
            }
        }
        a.lifecycleScope.launch(Dispatchers.Default) { a.gramophoneApplication.reader.refresh() }
    }

    private fun withMeta(item: MediaItem, title: CharSequence?, artist: CharSequence?,
                         album: CharSequence?, art: Uri?): MediaItem {
        val extras = Bundle(item.mediaMetadata.extras ?: Bundle.EMPTY)
        // the large cover lives in the extras, keep it in step
        extras.keySet().filter { extras.get(it) is Uri }.forEach {
            extras.putParcelable(it, if (art?.scheme == "file") art
                else art?.buildUpon()?.appendQueryParameter("hd", "1")?.build())
        }
        return item.buildUpon().setMediaMetadata(
            item.mediaMetadata.buildUpon().setTitle(title).setArtist(artist)
                .setAlbumTitle(album).setArtworkUri(art).setExtras(extras).build()
        ).build()
    }

    /** What the song looked like before the first edit, so "Reset" can bring it back. */
    private fun record(c: Context, item: MediaItem): JSONObject {
        get(c, item.mediaId)?.let { return JSONObject(it.toString()) }
        val m = item.mediaMetadata
        return JSONObject()
            .put("ot", m.title?.toString().orEmpty())
            .put("oa", m.artist?.toString().orEmpty())
            .put("ol", m.albumTitle?.toString().orEmpty())
            .put("oc", m.artworkUri?.toString().orEmpty())
    }

    private fun copyCover(c: Context, id: String, uri: Uri): String? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (bmp == null) null else {
            val dir = File(c.filesDir, "p3x_song_covers").apply { mkdirs() }
            // a new name every time, so image caches never show the old picture
            val f = File(dir, "${id.filter { it.isDigit() }}_${System.currentTimeMillis()}.jpg")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            f.absolutePath
        }
    } catch (_: Exception) {
        null
    }

    fun show(a: MainActivity, item: MediaItem) {
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val dialog = Dialog(a, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.window?.setDimAmount(0.65f)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(20), dp(22), dp(12))
        }
        fun label(s: String, color: Int, size: Float) = TextView(a).apply {
            text = s; textSize = size; setTextColor(color)
            setPadding(0, dp(10), 0, dp(4))
        }
        fun field(name: String, value: CharSequence?): EditText {
            box.addView(label(name, Color.LTGRAY, 12f))
            return EditText(a).apply {
                setText(value ?: "")
                setSingleLine()
                setTextColor(Color.WHITE)
                textSize = 16f
                box.addView(this)
            }
        }
        box.addView(label("Edit song (this app only)", Color.WHITE, 18f))
        val title = field("Title", item.mediaMetadata.title)
        val artist = field("Artist", item.mediaMetadata.artist)
        val album = field("Album", item.mediaMetadata.albumTitle)
        fun typed(): JSONObject = record(a, item).apply {
            fun keep(key: String, original: String, value: String) {
                val v = value.trim()
                if (v.isEmpty() || v == optString(original)) remove(key) else put(key, v)
            }
            keep("t", "ot", title.text.toString())
            keep("a", "oa", artist.text.toString())
            keep("l", "ol", album.text.toString())
        }
        fun commit(o: JSONObject) {
            save(a, item.mediaId, o)
            val art = cover(o) ?: text(o, "oc")?.let { Uri.parse(it) }
            publish(a, withMeta(item, text(o, "t") ?: text(o, "ot"), text(o, "a") ?: text(o, "oa"),
                text(o, "l") ?: text(o, "ol"), art))
        }
        fun button(s: String, color: Int, click: () -> Unit) = box.addView(
            label(s, color, 16f).apply {
                setPadding(0, dp(13), 0, dp(13))
                setOnClickListener { click() }
            })
        button("Change cover", Color.WHITE) {
            val o = typed()
            dialog.dismiss()
            a.p3xPickSongCover { uri ->
                a.lifecycleScope.launch {
                    val path = withContext(Dispatchers.IO) { copyCover(a, item.mediaId, uri) }
                    if (path == null) {
                        P3xToast.makeText(a, "Could not read that picture", Toast.LENGTH_SHORT).show()
                    } else {
                        text(o, "c")?.let { File(it).delete() }
                        commit(o.put("c", path))
                    }
                }
            }
        }
        button("Save", 0xFF81C995.toInt()) { commit(typed()); dialog.dismiss() }
        get(a, item.mediaId)?.let { o ->
            button("Reset to file tags", 0xFFFF6B6B.toInt()) {
                P3xUndo.confirm(a, "Throw away your tag and cover edits?", action = "Reset") {
                    text(o, "c")?.let { File(it).delete() }
                    save(a, item.mediaId, null)
                    publish(a, withMeta(item, text(o, "ot"), text(o, "oa"), text(o, "ol"),
                        text(o, "oc")?.let { Uri.parse(it) }))
                    dialog.dismiss()
                }
            }
        }
        val panel = ScrollView(a).apply {
            isClickable = true
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(24).toFloat() }
            clipToOutline = true
            addView(box, ViewGroup.LayoutParams(-1, -2))
        }
        val root = FrameLayout(a).apply { setOnClickListener { dialog.dismiss() } }
        root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
            setMargins(dp(24), dp(40), dp(24), dp(40))
        })
        dialog.setContentView(root)
        dialog.show()
    }
}
