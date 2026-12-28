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
                else ArrayList<List<String>>().also { out ->
                    for (play in all) {
                        val last = out.lastOrNull()
                        if (last != null && last[1] == play[1])
                            out[out.lastIndex] = last.take(4) + (last[4].toInt() + 1).toString()
                        else out.add(play.take(4) + "1")
                    }
                }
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
            var drag: (Float) -> Unit = {}
            var release: (Float, Float) -> Unit = { _, _ -> }
            var finish: () -> Unit = {}
            // non-null when a page was caught mid-slide: its offset from the current page
            var grab: () -> Float? = { null }
            val pages = object : FrameLayout(a) {
                private var x0 = 0f
                private var y0 = 0f
                private var armed = false
                private var dragging = false
                private var speed: android.view.VelocityTracker? = null
                private val slop = android.view.ViewConfiguration.get(a).scaledTouchSlop

                private fun track(e: android.view.MotionEvent) {
                    // screen coordinates, so the moving page does not disturb the speed
                    val m = android.view.MotionEvent.obtain(e)
                    m.setLocation(e.rawX, e.rawY)
                    speed?.addMovement(m)
                    m.recycle()
                }

                private fun starts(e: android.view.MotionEvent) = armed &&
                    kotlin.math.abs(e.x - x0) > slop &&
                    kotlin.math.abs(e.x - x0) > 1.5f * kotlin.math.abs(e.y - y0)

                override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
                    if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                        val caught = grab()
                        x0 = e.x - (caught ?: 0f)
                        y0 = e.y
                        dragging = caught != null
                        speed?.recycle()
                        speed = android.view.VelocityTracker.obtain()
                        // the option chips scroll sideways themselves
                        armed = dragging ||
                            current == 1 || e.y > (if (current == 0) chipsBottom else smartChips)
                        if (dragging) {
                            track(e)
                            parent?.requestDisallowInterceptTouchEvent(true)
                            return true
                        }
                    }
                    track(e)
                    if (e.actionMasked == android.view.MotionEvent.ACTION_MOVE && starts(e)) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        return true
                    }
                    return false
                }

                override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
                    if (e.actionMasked != android.view.MotionEvent.ACTION_DOWN) track(e)
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_MOVE -> {
                            if (!dragging && starts(e)) dragging = true
                            if (dragging) drag(e.x - x0)
                        }
                        android.view.MotionEvent.ACTION_UP,
                        android.view.MotionEvent.ACTION_CANCEL -> if (dragging) {
                            dragging = false
                            speed?.computeCurrentVelocity(1000)
                            val cancelled = e.actionMasked == android.view.MotionEvent.ACTION_CANCEL
                            release(
                                if (cancelled) 0f else e.x - x0,
                                if (cancelled) 0f else speed?.xVelocity ?: 0f
                            )
                        }
                    }
                    return true
                }
            }
            pages.outlineProvider = android.view.ViewOutlineProvider.BOUNDS
            pages.clipToOutline = true
            val tabs = LinearLayout(a).apply { gravity = Gravity.BOTTOM }
            val historyTab = text(26f, Color.WHITE).apply { this.text = "History" }
            val statsTab = text(20f, Color.WHITE).apply {
                this.text = "Stats"; setPadding(dp(20), 0, dp(12), 0)
            }
            val smartTab = text(20f, Color.WHITE).apply {
                this.text = "Smart"; setPadding(dp(8), 0, dp(12), 0)
            }
            val heads = listOf(historyTab, statsTab, smartTab)
            val built = arrayOfNulls<View>(3)
            built[0] = historyPage
            fun ready(n: Int): View = built[n] ?: (if (n == 1) P3xStatsPage.build(a) else P3xSmartPage.build(
                a, library.values.toList(), all, { smartChips = it }
            )).also { built[n] = it; it.visibility = View.INVISIBLE; pages.addView(it) }
            var peer = -1
            var offset = 0f
            var settling: android.animation.ValueAnimator? = null
            var done: (() -> Unit)? = null
            // the selected tab is bright, and the light moves over with the finger
            fun light(share: Float) = heads.forEachIndexed { i, t ->
                t.alpha = 0.45f + 0.55f * when (i) {
                    current -> 1f - share
                    peer -> share
                    else -> 0f
                }
            }
            fun place(x: Float) {
                offset = x
                val w = pages.width.toFloat()
                built[current]?.translationX = x
                if (peer >= 0) built[peer]?.translationX = x + if (peer > current) w else -w
                light(if (w > 0f) (kotlin.math.abs(x) / w).coerceAtMost(1f) else 0f)
            }
            fun choose(n: Int) {
                if (n == peer) return
                if (peer >= 0) built[peer]?.visibility = View.INVISIBLE
                peer = if (n in 0..2 && n != current) n else -1
                if (peer >= 0) ready(peer).visibility = View.VISIBLE
            }
            fun settle(go: Boolean) {
                val w = pages.width.toFloat()
                val to = if (!go || peer < 0) 0f else if (peer > current) -w else w
                done = {
                    done = null
                    val old = current
                    if (go && peer >= 0) current = peer
                    val hide = if (current == old) peer else old
                    if (hide >= 0) built[hide]?.visibility = View.INVISIBLE
                    built.forEach { it?.translationX = 0f }
                    peer = -1
                    offset = 0f
                    light(0f)
                }
                val anim = android.animation.ValueAnimator.ofFloat(offset, to)
                settling = anim
                anim.duration = P3xAnim.ms(550L)
                anim.interpolator = android.view.animation.DecelerateInterpolator()
                anim.addUpdateListener {
                    if (done == null) return@addUpdateListener
                    place(it.animatedValue as Float)
                    if (it.animatedFraction >= 1f) done?.invoke()
                }
                P3xAnim.start(anim, 550L)
            }
            grab = {
                if (done == null) null else {
                    done = null
                    P3xAnim.cancel(settling)
                    val w = pages.width.toFloat()
                    // past halfway the incoming page counts as the current one
                    if (peer >= 0 && kotlin.math.abs(offset) > w / 2) {
                        val shift = if (peer > current) w else -w
                        val old = current
                        current = peer
                        peer = old
                        place(offset + shift)
                    }
                    offset
                }
            }
            finish = {
                if (done != null) {
                    P3xAnim.cancel(settling)
                    done?.invoke()
                }
            }
            drag = { dx ->
                choose(current + if (dx < 0) 1 else -1)
                // nothing further on: it only gives a little
                place(if (peer >= 0) dx.coerceIn(-pages.width.toFloat(), pages.width.toFloat()) else dx * 0.25f)
            }
            release = { dx, v ->
                val far = kotlin.math.abs(dx) > pages.width * 0.35f
                val flick = kotlin.math.abs(v) > 600 * d && v * dx > 0
                val back = kotlin.math.abs(v) > 600 * d && v * dx < 0
                settle(peer >= 0 && !back && (far || flick))
            }
            heads.forEachIndexed { i, t ->
                t.setOnClickListener {
                    finish()
                    if (i != current) {
                        choose(i)
                        place(0f)
                        settle(true)
                    }
                }
                tabs.addView(t)
            }
            light(0f)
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
                        if (op.getBoolean("top", false)) "${p[3]}  •  ${p[4]} plays"
                        else if (p[4] != "1") "${p[3]}  •  $time  •  ${p[4]}×" else "${p[3]}  •  $time"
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
            // build the neighbour ahead of time, so the first swipe does not hitch
            pages.postDelayed({ if (dialog.isShowing) ready(1) }, 400L)
        }
    }
}
