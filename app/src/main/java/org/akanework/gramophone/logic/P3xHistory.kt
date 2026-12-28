package org.akanework.gramophone.logic

import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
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
            val all = load(a).map { it.split('\t') }.filter { it.size >= 4 }
            val op = a.getSharedPreferences("p3x_history_opts", 0)
            val dialog = Dialog(a, android.R.style.Theme_Translucent_NoTitleBar)
            dialog.window?.setDimAmount(0.65f)
            // rows: at, id, title, artist, count
            var rows: List<List<String>> = emptyList()
            fun build() {
                rows = if (op.getBoolean("top", false))
                    all.groupBy { it[1] }.values
                        .map { g -> g[0].take(4) + g.size.toString() }
                        .sortedByDescending { it[4].toInt() }
                else all.map { it.take(4) + "1" }
            }
            build()
            // the same live background as the queue: the player's mirrored picture, same fade
            val bg = View(a)
            bg.background = P3xLiveBackground {
                a.findViewById<ImageView>(R.id.bg_blur)?.drawable
            }.also { P3xBgBus.register(it) }
            val panel = FrameLayout(a).apply {
                isClickable = true
                background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(24).toFloat() }
                clipToOutline = true
                addView(bg, FrameLayout.LayoutParams(-1, -1))
            }
            fun text(size: Float, color: Int) = TextView(a).apply {
                textSize = size; setTextColor(color)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            val column = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), dp(18), dp(18), 0)
            }
            val historyPage = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            var current = 0
            var smartChips = 0
            var chipsBottom = 0
            var turn: (Int) -> Unit = {}
            val pages = object : FrameLayout(a) {
                private var x0 = 0f
                private var y0 = 0f
                private var armed = false
                private val slop = android.view.ViewConfiguration.get(a).scaledTouchSlop
                private fun sideways(e: android.view.MotionEvent) = armed &&
                    kotlin.math.abs(e.x - x0) > 2 * slop &&
                    kotlin.math.abs(e.x - x0) > 1.5f * kotlin.math.abs(e.y - y0)

                override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
                    if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                        x0 = e.x
                        y0 = e.y
                        // the option chips scroll sideways themselves
                        armed = current == 1 || e.y > (if (current == 0) chipsBottom else smartChips)
                        return false
                    }
                    return e.actionMasked == android.view.MotionEvent.ACTION_MOVE && sideways(e)
                }

                override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
                    if (e.actionMasked == android.view.MotionEvent.ACTION_UP && sideways(e))
                        turn(current + if (e.x < x0) 1 else -1)
                    return true
                }
            }
            val tabs = LinearLayout(a).apply { gravity = Gravity.BOTTOM }
            val historyTab = text(26f, Color.WHITE).apply { this.text = "History" }
            val statsTab = text(20f, Color.GRAY).apply {
                this.text = "Stats"; setPadding(dp(20), 0, dp(12), 0)
            }
            val smartTab = text(20f, Color.GRAY).apply {
                this.text = "Smart"; setPadding(dp(8), 0, dp(12), 0)
            }
            val heads = listOf(historyTab, statsTab, smartTab)
            val built = arrayOfNulls<View>(3)
            built[0] = historyPage
            fun page(n: Int) {
                if (n == current || n !in 0..2) return
                val incoming = built[n] ?: (if (n == 1) P3xStatsPage.build(a) else P3xSmartPage.build(
                    a, library.values.toList(), all, { smartChips = it }
                )).also { built[n] = it; it.visibility = View.GONE; pages.addView(it) }
                val outgoing = built[current]!!
                val shift = pages.width * if (n > current) 0.25f else -0.25f
                current = n
                built.forEach { v ->
                    v?.p3xCancel()
                    if (v != null && v !== incoming && v !== outgoing) v.visibility = View.GONE
                }
                if (incoming.visibility != View.VISIBLE || incoming.alpha == 1f) {
                    incoming.alpha = 0f
                    incoming.translationX = shift
                }
                incoming.visibility = View.VISIBLE
                incoming.p3xAnimate().alpha(1f).translationX(0f).setDuration(350L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
                outgoing.p3xAnimate().alpha(0f).translationX(-shift).setDuration(350L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .withEndAction { outgoing.visibility = View.GONE }.start()
                heads.forEachIndexed { i, t -> t.setTextColor(if (i == n) Color.WHITE else Color.GRAY) }
            }
            turn = { page(it) }
            heads.forEachIndexed { i, t ->
                t.setOnClickListener { page(i) }
                tabs.addView(t)
            }
            column.addView(tabs)
            pages.addView(historyPage)
            val list = ListView(a).apply { divider = null }
            val adapter = object : BaseAdapter() {
                override fun getCount() = rows.size
                override fun getItem(i: Int) = rows[i]
                override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                    val covers = op.getBoolean("covers", true)
                    val small = op.getBoolean("compact", false)
                    val row = old as? LinearLayout ?: LinearLayout(a).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        addView(ImageView(a).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            outlineProvider = object : android.view.ViewOutlineProvider() {
                                override fun getOutline(v: View, o: android.graphics.Outline) {
                                    o.setRoundRect(0, 0, v.width, v.height, 10 * d)
                                }
                            }
                            clipToOutline = true
                        },
                            LinearLayout.LayoutParams(dp(52), dp(52)))
                        addView(LinearLayout(a).apply {
                            orientation = LinearLayout.VERTICAL
                            addView(text(16f, Color.WHITE))
                            addView(text(13f, Color.LTGRAY))
                        })
                    }
                    val p = rows[i]
                    val now = a.getPlayer()
                    val playing = now?.currentMediaItem?.mediaId == p[1] &&
                        rows.indexOfFirst { it[1] == p[1] } == i
                    val decor = row.background as? P3xRowDecor
                        ?: P3xRowDecor(d).also { row.background = it }
                    decor.playing = playing
                    decor.animate = playing && now?.isPlaying == true
                    val cover = row.getChildAt(0) as ImageView
                    val lines = row.getChildAt(1) as LinearLayout
                    val sz = dp(if (small) 36 else 52)
                    row.setPadding(dp(16), dp(if (small) 6 else 10), dp(16), dp(if (small) 6 else 10))
                    cover.layoutParams = LinearLayout.LayoutParams(sz, sz)
                    cover.visibility = if (covers) View.VISIBLE else View.GONE
                    lines.setPadding(dp(if (covers) 14 else 0), 0, 0, 0)
                    val at = p[0].toLong()
                    val time = if (System.currentTimeMillis() - at < 60_000L) "Just now"
                        else DateUtils.getRelativeTimeSpanString(at)
                    (lines.getChildAt(0) as TextView).text = p[2]
                    (lines.getChildAt(1) as TextView).text =
                        if (op.getBoolean("top", false)) "${p[3]}  •  ${p[4]} plays" else "${p[3]}  •  $time"
                    if (covers) {
                        val id = p[1].filter { it.isDigit() }.toLongOrNull()
                        cover.load(library[p[1]]?.mediaMetadata?.artworkUri) {
                            listener(onError = { _, _ ->
                                id?.let { P3xArtCache.randomFor(a, it) }?.let { cover.load(it) }
                            })
                        }
                    }
                    return row
                }
            }
            val opts = LinearLayout(a).apply { setPadding(0, dp(10), 0, dp(10)) }
            fun chip(label: () -> String, flip: () -> Unit) {
                val t = text(13f, Color.WHITE)
                fun upd() { t.text = label() }
                upd()
                t.setPadding(0, 0, dp(18), 0)
                t.setOnClickListener { flip(); upd(); build(); adapter.notifyDataSetChanged() }
                opts.addView(t)
            }
            chip({ if (op.getBoolean("covers", true)) "Covers: on" else "Covers: off" },
                { op.edit().putBoolean("covers", !op.getBoolean("covers", true)).apply() })
            chip({ if (op.getBoolean("compact", false)) "Size: small" else "Size: normal" },
                { op.edit().putBoolean("compact", !op.getBoolean("compact", false)).apply() })
            chip({ if (op.getBoolean("top", false)) "Sort: most played" else "Sort: recent" },
                { op.edit().putBoolean("top", !op.getBoolean("top", false)).apply() })
            val clear = text(13f, Color.WHITE).apply {
                text = "Clear"
                setOnClickListener {
                    P3xUndo.confirm(a, "Clear the whole play history?", action = "Clear") {
                        dialog.dismiss()
                        P3xUndo.offer(a.window.decorView as android.view.ViewGroup,
                            "History cleared", {}) { prefs(a).edit().clear().apply() }
                    }
                }
            }
            opts.addView(clear)
            historyPage.addView(if (all.isEmpty()) text(14f, Color.LTGRAY).apply {
                text = "Nothing yet. Songs show up after 30 seconds."
                setPadding(0, dp(10), 0, dp(10))
            } else HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(opts) })
            list.adapter = adapter
            list.setOnItemClickListener { _, _, i, _ ->
                val item = library[rows[i][1]]
                val player = a.getPlayer()
                if (item != null && player != null) {
                    player.setMediaItem(item)
                    player.prepare()
                    player.play()
                }
            }
            historyPage.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
            list.addOnLayoutChangeListener { _, _, top, _, _, _, _, _, _ -> chipsBottom = top }
            val watcher = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,
                            Player.EVENT_IS_PLAYING_CHANGED)) adapter.notifyDataSetChanged()
                }
            }
            val watched = a.getPlayer()
            watched?.addListener(watcher)
            dialog.setOnDismissListener { watched?.removeListener(watcher) }
            column.addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
            panel.addView(column, FrameLayout.LayoutParams(-1, -1))
            val root = FrameLayout(a).apply { setOnClickListener { dialog.dismiss() } }
            root.addView(panel, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER).apply {
                setMargins(dp(14), dp(48), dp(14), dp(48))
            })
            dialog.setContentView(root)
            dialog.show()
            dialog.window?.let { P3xTint.attach(it.decorView) }
        }
    }
}
