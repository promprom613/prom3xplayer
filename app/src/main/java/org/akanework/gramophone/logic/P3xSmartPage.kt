package org.akanework.gramophone.logic

import android.content.res.ColorStateList
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.widget.SwitchCompat
import androidx.media3.common.MediaItem
import org.akanework.gramophone.ui.MainActivity
import uk.akane.libphonograph.items.addDate
import java.util.Calendar

/** Third History tab: lists made from what you did (or never did) listen to. Off by default. */
object P3xSmartPage {
    private val styles = listOf(
        "Never played", "Most played", "Heard once", "Not heard 30 days", "Not heard 6 months",
        "This month", "Last month", "This year", "Recently added"
    )

    private fun month(back: Int): String {
        val c = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, -back) }
        return "%04d%02d".format(java.util.Locale.US, c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    fun build(
        a: MainActivity, library: List<MediaItem>, log: List<List<String>>, chipsBottom: (Int) -> Unit
    ): View {
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val prefs = a.getSharedPreferences("p3x_history_opts", 0)
        val songs = P3xStats.read(a).optJSONObject("songs")
        val hidden = P3xHidden.all(a)
        val visible = library.filter { it.mediaId !in hidden }
        // the history log fills in "last heard" for plays counted before batch 69
        val logged = HashMap<String, Long>()
        log.forEach { logged.putIfAbsent(it[1], it[0].toLong()) }

        fun plays(i: MediaItem) = songs?.optJSONObject(i.mediaId)?.optInt("p") ?: 0
        fun last(i: MediaItem) = maxOf(
            songs?.optJSONObject(i.mediaId)?.optLong("l") ?: 0L, logged[i.mediaId] ?: 0L
        )
        fun inMonths(i: MediaItem, prefix: String): Int {
            val m = songs?.optJSONObject(i.mediaId)?.optJSONObject("m") ?: return 0
            return m.keys().asSequence().filter { it.startsWith(prefix) }.sumOf { m.optInt(it) }
        }
        fun counted(prefix: String) = visible.map { it to inMonths(it, prefix) }
            .filter { it.second > 0 }.sortedByDescending { it.second }
            .map { it.first to "${it.second} plays" }
        fun quiet(days: Int): List<Pair<MediaItem, String>> {
            val limit = System.currentTimeMillis() - days * 86_400_000L
            return visible.filter { plays(it) > 0 && last(it) < limit }
                .sortedByDescending { plays(it) }.map { it to "${plays(it)} plays" }
        }
        fun pick(style: Int): List<Pair<MediaItem, String>> = when (style) {
            0 -> visible.filter { plays(it) == 0 }.map { it to "never" }
            1 -> visible.filter { plays(it) > 0 }.sortedByDescending { plays(it) }.take(100)
                .map { it to "${plays(it)} plays" }
            2 -> visible.filter { plays(it) == 1 }.map { it to "once" }
            3 -> quiet(30)
            4 -> quiet(182)
            5 -> counted(month(0))
            6 -> counted(month(1))
            7 -> counted(month(0).take(4))
            else -> visible.sortedByDescending { it.mediaMetadata.addDate ?: 0L }.take(100)
                .map { it to "new" }
        }

        fun text(size: Float, color: Int = Color.WHITE) = TextView(a).apply {
            textSize = size; setTextColor(color)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }

        var rows: List<Pair<MediaItem, String>> = emptyList()
        var style = prefs.getInt("smart_style", 0).coerceIn(0, styles.lastIndex)
        val page = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val toggle = SwitchCompat(a).apply {
            text = "Smart playlists"
            setTextColor(Color.WHITE); textSize = 15f
            val on = intArrayOf(android.R.attr.state_checked)
            thumbTintList = ColorStateList(arrayOf(on, intArrayOf()), intArrayOf(Color.WHITE, Color.GRAY))
            trackTintList = ColorStateList(arrayOf(on, intArrayOf()), intArrayOf(0x80FFFFFF.toInt(), 0x40FFFFFF))
            isChecked = prefs.getBoolean("smart_on", false)
            setPadding(0, dp(12), 0, dp(6))
        }
        val chips = LinearLayout(a)
        val scroller = HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(chips) }
        val info = text(13f, Color.LTGRAY).apply { maxLines = 3; setPadding(0, dp(4), 0, dp(4)) }
        val list = ListView(a).apply { divider = null }

        fun play(from: Int) {
            val player = a.getPlayer() ?: return
            if (rows.isEmpty()) return
            player.setMediaItems(rows.map { it.first }, from, 0L)
            player.prepare()
            player.play()
        }

        val adapter = object : BaseAdapter() {
            override fun getCount() = rows.size
            override fun getItem(i: Int) = rows[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val row = old as? LinearLayout ?: LinearLayout(a).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                    addView(text(16f))
                    addView(text(13f, Color.LTGRAY))
                }
                val (item, note) = rows[i]
                (row.getChildAt(0) as TextView).text = item.mediaMetadata.title
                (row.getChildAt(1) as TextView).text =
                    "${item.mediaMetadata.artist ?: "Unknown artist"}  •  $note"
                return row
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, i, _ -> play(i) }
        val playAll = text(15f).apply {
            setPadding(0, dp(8), 0, dp(8))
            setOnClickListener { play(0) }
        }

        fun fill() {
            val on = toggle.isChecked
            rows = if (on) pick(style) else emptyList()
            adapter.notifyDataSetChanged()
            scroller.visibility = if (on) View.VISIBLE else View.GONE
            playAll.visibility = if (rows.isEmpty()) View.GONE else View.VISIBLE
            playAll.text = "▶  Play all (${rows.size})"
            info.visibility = if (on && rows.isNotEmpty()) View.GONE else View.VISIBLE
            info.text = when {
                !on -> "Switch on for lists like never played, most played or this month."
                style in 5..7 -> "Nothing yet. Monthly counts start from batch 69."
                else -> "Nothing fits this one yet."
            }
            for (i in 0 until chips.childCount)
                chips.getChildAt(i).alpha = if (i == style) 1f else 0.45f
        }
        styles.forEachIndexed { i, name ->
            chips.addView(text(14f).apply {
                this.text = name
                setPadding(0, dp(8), dp(18), dp(8))
                setOnClickListener { style = i; prefs.edit().putInt("smart_style", i).apply(); fill() }
            })
        }
        toggle.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("smart_on", on).apply()
            fill()
        }
        page.addView(toggle, LinearLayout.LayoutParams(-1, -2))
        page.addView(scroller)
        page.addView(playAll)
        page.addView(info)
        page.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        scroller.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, _ -> chipsBottom(bottom) }
        fill()
        return page
    }
}
