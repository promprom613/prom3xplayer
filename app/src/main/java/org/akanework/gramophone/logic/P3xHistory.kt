package org.akanework.gramophone.logic

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import coil3.load
import org.akanework.gramophone.R
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.View
import android.widget.*
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.akanework.gramophone.ui.MainActivity

/** Songs you actually listened to (30 s of playback), newest first, max 300. */
object P3xHistory {
    private fun prefs(c: Context) = c.getSharedPreferences("p3x_history", 0)

    // one line per play: time TAB id TAB title TAB artist
    private fun load(c: Context) = prefs(c).getString("log", "")!!.lines().filter { it.isNotEmpty() }

    private fun clean(s: CharSequence?) = s?.toString().orEmpty().replace('\t', ' ').replace('\n', ' ')

    fun watch(c: Context, player: Player) {
        val h = Handler(Looper.getMainLooper())
        var id: String? = null
        var listened = 0
        var logged = false
        h.post(object : Runnable {
            override fun run() {
                val item = player.currentMediaItem
                if (item?.mediaId != id) {
                    id = item?.mediaId; listened = 0; logged = false
                }
                if (item != null && player.isPlaying && !logged && ++listened >= 15) {
                    logged = true
                    val line = "${System.currentTimeMillis()}\t${item.mediaId}\t" +
                        "${clean(item.mediaMetadata.title)}\t${clean(item.mediaMetadata.artist)}"
                    prefs(c).edit().putString("log", (listOf(line) + load(c)).take(300).joinToString("\n")).apply()
                }
                h.postDelayed(this, 2000L)
            }
        })
    }

    fun show(from: Context) {
        var x: Context = from
        while (x !is MainActivity && x is ContextWrapper) x = x.baseContext
        val a = x as? MainActivity ?: return
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        a.lifecycleScope.launch {
            val library = a.reader.songListFlow.first().associateBy { it.mediaId }
            val plays = load(a).map { it.split('\t') }.filter { it.size >= 4 }
            val dialog = Dialog(a, android.R.style.Theme_Black_NoTitleBar)
            val root = FrameLayout(a)
            root.setBackgroundColor(Color.BLACK)
            // the Songs page wallpaper, or the current cover when no wallpaper is set
            val wall = a.findViewById<ImageView>(R.id.main_bg_image)
                ?.takeIf { it.visibility == View.VISIBLE }?.drawable?.constantState?.newDrawable()
            val bg = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            if (wall != null) bg.setImageDrawable(wall)
            else a.getPlayer()?.currentMediaItem?.mediaMetadata?.artworkUri?.let { bg.load(it) }
            bg.setColorFilter(Color.argb(if (wall != null) 90 else 170, 0, 0, 0))
            root.addView(bg, FrameLayout.LayoutParams(-1, -1))

            fun text(size: Float, color: Int) = TextView(a).apply {
                textSize = size; setTextColor(color)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            val column = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(40), dp(20), 0)
            }
            column.addView(text(30f, Color.WHITE).apply { this.text = "History" })
            column.addView(text(14f, if (plays.isEmpty()) Color.LTGRAY else 0xFFFF6B6B.toInt()).apply {
                this.text = if (plays.isEmpty()) "Nothing yet. Songs show up after 30 seconds."
                    else "${plays.size} plays  •  Clear history"
                setPadding(0, dp(8), 0, dp(12))
                if (plays.isNotEmpty()) setOnClickListener {
                    prefs(a).edit().clear().apply()
                    dialog.dismiss()
                }
            })
            val list = ListView(a).apply { divider = null }
            list.adapter = object : BaseAdapter() {
                override fun getCount() = plays.size
                override fun getItem(i: Int) = plays[i]
                override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                    val row = old as? LinearLayout ?: LinearLayout(a).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(8), 0, dp(8))
                        addView(ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP },
                            LinearLayout.LayoutParams(dp(52), dp(52)))
                        addView(LinearLayout(a).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(14), 0, 0, 0)
                            addView(text(16f, Color.WHITE))
                            addView(text(13f, Color.LTGRAY))
                        })
                    }
                    val p = plays[i]
                    val cover = row.getChildAt(0) as ImageView
                    val lines = row.getChildAt(1) as LinearLayout
                    val at = p[0].toLong()
                    val time = if (System.currentTimeMillis() - at < 60_000L) "Just now"
                        else DateUtils.getRelativeTimeSpanString(at)
                    (lines.getChildAt(0) as TextView).text = p[2]
                    (lines.getChildAt(1) as TextView).text = "${p[3]}  •  $time"
                    val id = p[1].filter { it.isDigit() }.toLongOrNull()
                    cover.load(library[p[1]]?.mediaMetadata?.artworkUri) {
                        listener(onError = { _, _ ->
                            id?.let { P3xArtCache.randomFor(a, it) }?.let { cover.load(it) }
                        })
                    }
                    return row
                }
            }
            list.setOnItemClickListener { _, _, i, _ ->
                val item = library[plays[i][1]]
                val player = a.getPlayer()
                if (item != null && player != null) {
                    player.setMediaItem(item)
                    player.prepare()
                    player.play()
                    dialog.dismiss()
                }
            }
            column.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
            root.addView(column, FrameLayout.LayoutParams(-1, -1))
            dialog.setContentView(root)
            dialog.show()
        }
    }
}
