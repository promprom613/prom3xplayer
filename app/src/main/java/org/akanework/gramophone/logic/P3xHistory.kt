package org.akanework.gramophone.logic

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.View
import android.widget.*
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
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
        val pad = (20 * d).toInt()
        val dialog = Dialog(a, android.R.style.Theme_Black_NoTitleBar)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(pad, pad * 2, pad, pad * 2)
        }
        fun row(s: String, size: Float, color: Int) = TextView(a).apply {
            text = s; textSize = size; setTextColor(color)
            setPadding(0, pad / 2, 0, pad / 2)
            box.addView(this)
        }
        row("History", 30f, Color.WHITE)
        val log = load(a)
        if (log.isEmpty()) row("Nothing yet. Songs show up after 30 seconds.", 15f, Color.GRAY)
        else row("Clear history", 14f, 0xFFFF6B6B.toInt()).setOnClickListener {
            prefs(a).edit().clear().apply()
            dialog.dismiss()
        }
        for (line in log) {
            val p = line.split('\t')
            if (p.size < 4) continue
            val time = DateUtils.getRelativeTimeSpanString(p[0].toLong())
            row("${p[2]}\n${p[3]}  •  $time", 15f, Color.WHITE).setOnClickListener {
                a.lifecycleScope.launch {
                    val item: MediaItem = a.reader.songListFlow.first().firstOrNull { it.mediaId == p[1] }
                        ?: return@launch
                    val player = a.getPlayer() ?: return@launch
                    player.setMediaItem(item)
                    player.prepare()
                    player.play()
                    dialog.dismiss()
                }
            }
        }
        dialog.setContentView(ScrollView(a).apply {
            setBackgroundColor(Color.BLACK); isFillViewport = true; addView(box)
        })
        dialog.show()
    }
}
