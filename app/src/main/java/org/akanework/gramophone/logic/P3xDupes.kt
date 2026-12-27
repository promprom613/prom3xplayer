package org.akanework.gramophone.logic

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.ui.MainActivity
import kotlin.math.abs

/** Same title and artist, lengths within 3 seconds. */
object P3xDupes {
    private val noise = Regex("[(\\[][^)\\]]*(official|lyric|audio|video)[^)\\]]*[)\\]]|\\(\\d+\\)\\s*$")

    private fun plain(s: CharSequence?) = s?.toString().orEmpty().lowercase()
        .replace(noise, "").filter { it.isLetterOrDigit() }

    private fun find(songs: List<MediaItem>): List<List<MediaItem>> {
        val out = ArrayList<List<MediaItem>>()
        songs.filter { plain(it.mediaMetadata.title).isNotEmpty() }
            .groupBy { plain(it.mediaMetadata.title) + "|" + plain(it.mediaMetadata.artist) }
            .values.filter { it.size > 1 }.forEach { same ->
                var run = ArrayList<MediaItem>()
                same.sortedBy { it.mediaMetadata.durationMs ?: 0L }.forEach {
                    val prev = run.lastOrNull()?.mediaMetadata?.durationMs ?: 0L
                    if (run.isNotEmpty() && abs((it.mediaMetadata.durationMs ?: 0L) - prev) > 3000L) {
                        if (run.size > 1) out.add(run)
                        run = ArrayList()
                    }
                    run.add(it)
                }
                if (run.size > 1) out.add(run)
            }
        return out
    }

    fun show(a: MainActivity) {
        a.lifecycleScope.launch {
            val hidden = P3xHidden.all(a)
            val library = a.reader.songListFlow.first().filter { it.mediaId !in hidden }
            val groups = withContext(Dispatchers.Default) { find(library) }
            if (groups.isEmpty()) {
                Toast.makeText(a, "No duplicates found", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val d = a.resources.displayMetrics.density
            fun dp(v: Int) = (v * d).toInt()
            val dialog = Dialog(a, android.R.style.Theme_Translucent_NoTitleBar)
            dialog.window?.setDimAmount(0.65f)
            fun text(s: CharSequence?, size: Float, color: Int = Color.WHITE) = TextView(a).apply {
                text = s; textSize = size; setTextColor(color)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            val box = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(20), dp(20), dp(20))
            }
            box.addView(text("Duplicates (${groups.size})", 22f))
            groups.forEach { group ->
                box.addView(text(group[0].mediaMetadata.title, 16f).apply { setPadding(0, dp(18), 0, 0) })
                group.forEach { item ->
                    val row = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
                    val file = item.getFile()
                    val sec = (item.mediaMetadata.durationMs ?: 0L) / 1000
                    val label = "%d:%02d · %s/%s".format(
                        sec / 60, sec % 60, file?.parentFile?.name.orEmpty(), file?.name.orEmpty()
                    )
                    row.addView(text(label, 13f, Color.LTGRAY).apply {
                        ellipsize = TextUtils.TruncateAt.MIDDLE
                        setPadding(0, dp(10), dp(10), dp(10))
                        setOnClickListener {
                            val player = a.getPlayer() ?: return@setOnClickListener
                            player.setMediaItem(item)
                            player.prepare()
                            player.play()
                        }
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(text("Delete", 14f).apply {
                        setPadding(dp(10), dp(10), 0, dp(10))
                        setOnClickListener {
                            dialog.dismiss()
                            P3xSelectionBar.delete(a, listOf(item))
                        }
                    })
                    box.addView(row)
                }
            }
            val panel = ScrollView(a).apply {
                isClickable = true
                background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(24).toFloat() }
                clipToOutline = true
                addView(box)
            }
            val root = FrameLayout(a).apply { setOnClickListener { dialog.dismiss() } }
            root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
                setMargins(dp(14), dp(48), dp(14), dp(48))
            })
            dialog.setContentView(root)
            dialog.show()
        }
    }
}
