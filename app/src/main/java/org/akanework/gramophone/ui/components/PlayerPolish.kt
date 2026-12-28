package org.akanework.gramophone.ui.components

import org.akanework.gramophone.logic.P3xAnim
import org.akanework.gramophone.logic.P3xBgBus
import org.akanework.gramophone.logic.P3xFx
import org.akanework.gramophone.logic.P3xMixDrawable
import org.akanework.gramophone.logic.P3xSync
import org.akanework.gramophone.logic.P3xOpt
import org.akanework.gramophone.logic.p3xStart
import org.akanework.gramophone.logic.p3xCancel
import org.akanework.gramophone.logic.p3xAnimate
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.TransitionDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowConversionToBitmap
import coil3.request.allowHardware
import coil3.request.error
import coil3.size.Scale
import com.google.android.material.card.MaterialCardView
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.logic.Haptics
import org.akanework.gramophone.ui.MainActivity
import kotlin.math.abs

/** Tiny blurred copy of cover art, shared by the full player and the mini player. */
object ArtBlur {
    // finished blurred pictures by cover, so skipping back to a song costs nothing
    private val cache = android.util.LruCache<String, Bitmap>(400)

    private fun drawableOf(ctx: Context, b: Bitmap): Drawable =
        BitmapDrawable(ctx.resources, b).also { it.setFilterBitmap(true) }

    fun load(ctx: Context, uri: Any?, onDone: (Drawable?) -> Unit): Disposable? {
        if (uri == null || P3xOpt.on("opt_blur_off")) {
            onDone(null)
            return null
        }
        val light = P3xOpt.on("opt_blur_light")
        val key = uri.toString() + if (light) "|l" else ""
        cache.get(key)?.let {
            onDone(drawableOf(ctx, it))
            return null
        }
        return ctx.imageLoader.enqueue(
            ImageRequest.Builder(ctx).apply {
                data(uri)
                size(if (light) 16 else 32, if (light) 16 else 32)
                allowConversionToBitmap(true)
                scale(Scale.FILL)
                allowHardware(false)
                target(onSuccess = {
                    val src = (it.asDrawable(ctx.resources) as? BitmapDrawable)?.bitmap
                    if (src != null) {
                        val blurred = blur(src, light)
                        cache.put(key, blurred)
                        onDone(drawableOf(ctx, blurred))
                    } else {
                        onDone(null)
                    }
                }, onError = { onDone(null) })
            }.build()
        )
    }

    /** Crossfades [d] into [iv] (fade-in if empty). */
    fun crossfadeInto(iv: ImageView, d: Drawable?, ms: Int = 320) {
        if (d == null) {
            iv.setImageDrawable(null)
            return
        }
        val old = iv.drawable
        iv.p3xCancel()
        if (P3xOpt.on("opt_no_crossfade")) {
            iv.alpha = 1f
            iv.setImageDrawable(d)
            return
        }
        if (old == null) {
            iv.setImageDrawable(d)
            iv.alpha = 0f
            iv.p3xAnimate().alpha(1f).setDuration(250).start()
            return
        }
        val from = if (old is TransitionDrawable) old.getDrawable(1) else old
        val td = TransitionDrawable(arrayOf(from, d))
        td.isCrossFadeEnabled = true
        iv.alpha = 1f
        iv.setImageDrawable(td)
        td.startTransition(P3xAnim.real(ms.toLong()).toInt())
    }

    private fun blur(src: Bitmap, light: Boolean = false): Bitmap {
        val w = if (light) 16 else 32
        val h = w
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        var px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(if (light) 1 else 3) { px = boxPass(px, w, h) }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun boxPass(p: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var r = 0
                var g = 0
                var b = 0
                var n = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val xx = (x + dx).coerceIn(0, w - 1)
                        val yy = (y + dy).coerceIn(0, h - 1)
                        val c = p[yy * w + xx]
                        r += (c shr 16) and 255
                        g += (c shr 8) and 255
                        b += c and 255
                        n++
                    }
                }
                out[y * w + x] = (255 shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return out
    }
}

/**
 * Polish for the full player: blurred background with crossfade, album/year line,
 * swipe left/right to change song (page follows the finger, fast slide then slow brake,
 * crossfade between the songs, never locks), gesture exclusion.
 * Every lookup is null-safe: layouts without the new views (e.g. landscape tablet layout)
 * simply get no polish instead of a crash.
 */
class PlayerPolish(private val sheet: FullBottomSheet, private val activity: MainActivity) {

    private class Ghost(
        val cover: ImageView,
        val text: View,
        val title: TextView,
        val artist: TextView,
        val details: TextView
    ) {
        var key: Any? = null
    }

    private class Views(
        val cover: ImageView,
        val bg: ImageView,
        val dim: View,
        val fade: View?,
        val scrim: View?,
        val lyricBox: View?,
        val slider: View?,
        val details: TextView,
        val title: TextView,
        val artist: TextView,
        val coverFrame: MaterialCardView,
        val textLayout: View,
        val gPrev: Ghost,
        val gNext: Ghost
    )

    private val views: Views? = build()
    private val lyricView: TextView? = sheet.findViewById<TextView>(R.id.p3x_lyric_line)
        ?.also { v -> v.setOnClickListener { sheet.p3xOpenLyrics() } }
    private val lyricHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lyrics: SemanticLyrics? = null
    private var lyricsFor: String? = null
    private var lyricState = 0 // 0 loading, 1 none, 2 synced, 3 unsynced
    private var lyricIdx = -2
    private var shownLine: String? = null
    private val noLyricsRunnable = Runnable {
        if (lyricState == 0) {
            lyricState = 1
            showLine("")
        }
    }
    private val slop = ViewConfiguration.get(sheet.context).scaledTouchSlop
    private val density = sheet.context.resources.displayMetrics.density

    private var disposable: Disposable? = null
    private var lastArt: Any? = null

    // swipe state
    var isTracking = false
        private set
    private var dragging = false
    private var grabbed = false
    private var dragBase = 0f
    private var startX = 0f
    private var startY = 0f
    private var upZone = false
    private var upActive = false
    private var upSheet: PlaylistQueueSheet? = null
    private var velocity: VelocityTracker? = null
    private var settle: ValueAnimator? = null
    private var currentC = 0f
    private var prevItem: MediaItem? = null
    private var nextItem: MediaItem? = null
    private var restart = false
    private var lastExclusion: Rect? = null
    private var lastDownTime = -1L
    private var lastDownEvent = -1L

    // commit (song change) state
    private var committing = false
    private var commitDir = 0
    private var commitTarget: MediaItem? = null
    private var commitOld: MediaItem? = null
    private var commitOldDrawable: Drawable? = null
    private var syncWait: String? = null

    // song change on the background: direct 600 ms crossfade from the old blur into the next one
    private var bgAnim: ValueAnimator? = null

    private val hapticListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) Haptics.tick(sheet.context)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                Haptics.tick(sheet.context)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            loadBackground(mediaItem)
            refreshGhosts()
            val id = mediaItem?.mediaId
            if (id != lyricsFor) {
                lyrics = null
                lyricsFor = null
                lyricState = 0
                lyricIdx = -2
                showLine("")
                lyricHandler.removeCallbacks(noLyricsRunnable)
                if (id != null) lyricHandler.postDelayed(noLyricsRunnable, 1500)
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            updateDetails(mediaMetadata)
            loadBackground(activity.getPlayer()?.currentMediaItem)
            refreshGhosts()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            refreshGhosts()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            refreshGhosts()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            refreshGhosts()
        }
    }

    private fun build(): Views? {
        fun <T : View> f(id: Int): T? = sheet.findViewById<T>(id)
        val cover = f<ImageView>(R.id.full_sheet_cover) ?: return null
        val bg = f<ImageView>(R.id.bg_blur) ?: return null
        val dim = f<View>(R.id.bg_dim) ?: return null
        val details = f<TextView>(R.id.full_song_details) ?: return null
        val title = f<TextView>(R.id.full_song_name) ?: return null
        val artist = f<TextView>(R.id.full_song_artist) ?: return null
        val coverFrame = f<MaterialCardView>(R.id.album_cover_frame) ?: return null
        val textLayout = f<View>(R.id.textLayout) ?: return null
        val gPrev = Ghost(
            f<ImageView>(R.id.ghost_cover_prev) ?: return null,
            f<View>(R.id.ghost_text_prev) ?: return null,
            f<TextView>(R.id.ghost_title_prev) ?: return null,
            f<TextView>(R.id.ghost_artist_prev) ?: return null,
            f<TextView>(R.id.ghost_details_prev) ?: return null
        )
        val gNext = Ghost(
            f<ImageView>(R.id.ghost_cover_next) ?: return null,
            f<View>(R.id.ghost_text_next) ?: return null,
            f<TextView>(R.id.ghost_title_next) ?: return null,
            f<TextView>(R.id.ghost_artist_next) ?: return null,
            f<TextView>(R.id.ghost_details_next) ?: return null
        )
        for (tv in listOf(title, artist, gPrev.title, gPrev.artist, gNext.title, gNext.artist)) {
            (tv as? MarqueeTextView)?.syncMarquee = true
        }
        return Views(
            cover, bg, dim, f<View>(R.id.bg_bottom_fade), f<View>(R.id.swipe_scrim), f<View>(R.id.p3x_lyric_box), f<View>(R.id.slider),
            details, title, artist, coverFrame, textLayout, gPrev, gNext
        )
    }

    fun attach() {
        activity.lifecycle.addObserver(object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                if (event == Lifecycle.Event.ON_START) Haptics.uiActive = true
                else if (event == Lifecycle.Event.ON_STOP) Haptics.uiActive = false
            }
        })
        activity.controllerViewModel.addRecreationalPlayerListener(
            activity.lifecycle, hapticListener
        ) { }
        val v = views ?: return
        v.coverFrame.radius = 0f
        v.title.gravity = Gravity.CENTER
        v.artist.gravity = Gravity.CENTER
        sheet.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            fixMargins()
            clipBg()
            updateExclusion()
            resetIfIdle()
        }
        activity.lifecycle.addObserver(object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                if (event == Lifecycle.Event.ON_RESUME) resetIfIdle()
            }
        })
        activity.controllerViewModel.addRecreationalPlayerListener(activity.lifecycle, listener) {
            val inst = activity.getPlayer()
            loadBackground(inst?.currentMediaItem)
            updateDetails(inst?.mediaMetadata ?: MediaMetadata.EMPTY)
            refreshGhosts()
        }
    }

    // ---------------------------------------------------------------- layout helpers

    /** A swipe interrupted by e.g. a settings screen must never leave the text shifted. */
    private fun resetIfIdle() {
        val v = views ?: return
        if (dragging || committing || grabbed || isTracking || settle != null) return
        if (currentC != 0f || v.textLayout.translationX != 0f || v.coverFrame.translationX != 0f) {
            translate(0f)
            setLayers(false)
        }
    }

    /** The blur is always drawn whole: a clipped strip showed up as soon as the cover moved. */
    private fun clipBg() {
        val v = views ?: return
        if (v.bg.clipBounds != null) v.bg.clipBounds = null
    }

    private fun fixMargins() {
        val v = views ?: return
        val l = -sheet.paddingLeft
        val t = -sheet.paddingTop
        val r = -sheet.paddingRight
        val b = -sheet.paddingBottom
        for (x in listOf<View>(v.bg, v.dim)) {
            val lp = x.layoutParams as ConstraintLayout.LayoutParams
            if (lp.leftMargin != l || lp.topMargin != t || lp.rightMargin != r || lp.bottomMargin != b) {
                lp.setMargins(l, t, r, b)
                x.layoutParams = lp
            }
        }
        // black fade hugs the very bottom (under the navigation bar) and both side edges
        v.fade?.let { x ->
            val lp = x.layoutParams as ConstraintLayout.LayoutParams
            if (lp.leftMargin != l || lp.topMargin != 0 || lp.rightMargin != r || lp.bottomMargin != b) {
                lp.setMargins(l, 0, r, b)
                x.layoutParams = lp
            }
        }
        // cover sits BELOW the status bar now (the padding of the sheet already leaves that room)
        val clp = v.coverFrame.layoutParams as ConstraintLayout.LayoutParams
        val portrait = sheet.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT
        var changed = portrait && clp.topMargin != 0
        if (!portrait) (v.coverFrame as? com.google.android.material.card.MaterialCardView)
            ?.let { if (it.radius != 20 * density) it.radius = 20 * density }
        if (portrait) clp.topMargin = 0 else listOf(v.gPrev.cover, v.gNext.cover).forEach {
            // the sliding covers get the same round corners as the resting one
            if (!it.clipToOutline) {
                it.outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, 20 * density)
                    }
                }
                it.clipToOutline = true
            }
        }
        // small or dense screens: the controls need their height first, the cover gets the rest
        if (sheet.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT && sheet.height > 0
        ) {
            val free = sheet.height - sheet.paddingTop - sheet.paddingBottom
            val width = sheet.width - sheet.paddingLeft - sheet.paddingRight
            val room = free - (380 * density).toInt()
            val max = if (room < width) room.coerceAtLeast(width / 2) else 0 // 0 = no limit
            if (clp.matchConstraintMaxWidth != max) {
                clp.matchConstraintMaxWidth = max
                clp.matchConstraintMaxHeight = max
                changed = true
            }
        }
        if (changed) v.coverFrame.post { v.coverFrame.layoutParams = clp }
    }

    private fun updateExclusion() {
        val v = views ?: return
        if (sheet.width <= 0 || v.textLayout.height <= 0 || v.coverFrame.height <= 0) return
        val cr = Rect(0, 0, v.coverFrame.width, v.coverFrame.height)
        sheet.offsetDescendantRectToMyCoords(v.coverFrame, cr)
        val tr = Rect(0, 0, v.textLayout.width, v.textLayout.height)
        sheet.offsetDescendantRectToMyCoords(v.textLayout, tr)
        val maxH = (200 * density).toInt()
        val bottom = tr.bottom
        val top = maxOf(cr.top, bottom - maxH, 0)
        val rect = Rect(0, top, sheet.width, bottom)
        if (rect == lastExclusion) return
        lastExclusion = rect
        ViewCompat.setSystemGestureExclusionRects(sheet, listOf(rect))
    }

    // ---------------------------------------------------------------- background + details

    private fun updateDetails(mm: MediaMetadata) {
        val v = views ?: return
        val text = detailsText(mm)
        v.details.text = text
        v.details.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun detailsText(mm: MediaMetadata): String {
        val album = mm.albumTitle?.toString()?.takeIf { it.isNotBlank() }
        val year = mm.releaseYear ?: mm.recordingYear
        return listOfNotNull(album, year?.toString()).joinToString("  ·  ")
    }

    private fun loadBackground(item: MediaItem?) {
        val v = views ?: return
        val uri = item?.mediaMetadata?.artworkUri
        if (uri == lastArt && v.bg.drawable != null) return
        lastArt = uri
        disposable?.dispose()
        if (uri == null) {
            P3xSync.bgKey = ""
            v.bg.setImageDrawable(null)
            P3xBgBus.kick()
            return
        }
        val key = uri.toString()
        disposable = ArtBlur.load(sheet.context, uri) { d -> show(d, key) }
    }

    private var bgWait: Runnable? = null

    /** blurred cover with the player's 65% black dim already painted in */
    private fun dimmed(d: Drawable?): Drawable? {
        val b = (d as? BitmapDrawable)?.bitmap ?: return d
        val out = b.copy(Bitmap.Config.ARGB_8888, true) ?: return d
        android.graphics.Canvas(out).drawColor(0xA6000000.toInt())
        return BitmapDrawable(sheet.context.resources, out).also { it.setFilterBitmap(true) }
    }

    private fun show(d0: Drawable?, key: String) {
        val v = views ?: return
        val d = dimmed(d0)
        v.dim.visibility = View.GONE
        clipBg()
        bgWait?.let { v.bg.removeCallbacks(it) }
        bgWait = null
        val cur = v.bg.drawable
        P3xAnim.cancel(bgAnim)
        bgAnim = null
        v.bg.p3xCancel()
        v.bg.alpha = 1f
        if (d == null) {
            P3xSync.bgKey = key
            v.bg.setImageDrawable(null)
            P3xBgBus.kick()
            return
        }
        if (P3xOpt.on("opt_no_crossfade") || !P3xAnim.animatorsOn() ) {
            P3xSync.bgKey = key
            v.bg.setImageDrawable(d)
            P3xBgBus.kick()
            return
        }
        // the accent colors of this song start on the very same frame: wait for them (max 450 ms)
        val t0 = android.os.SystemClock.uptimeMillis()
        val go = object : Runnable {
            override fun run() {
                if (P3xSync.colKey != key &&
                    android.os.SystemClock.uptimeMillis() - t0 < P3xSync.MAX_WAIT
                ) {
                    v.bg.postDelayed(this, 16L)
                    return
                }
                bgWait = null
                startFade(v, cur, d, key)
            }
        }
        bgWait = go
        go.run()
    }

    private fun startFade(v: Views, cur: Drawable?, d: Drawable, key: String) {
        // an interrupted fade continues from whatever mix is on screen right now
        val from = v.bg.drawable ?: cur
        val m = P3xMixDrawable(from, d)
        v.bg.setImageDrawable(m)
        P3xSync.bgKey = key
        org.akanework.gramophone.logic.P3xPerf.mark("bg_fade_start")
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = P3xAnim.exact(600L)
        a.interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        a.addUpdateListener { m.mix = it.animatedValue as Float }
        a.addListener(object : AnimatorListenerAdapter() {
            private var canceled = false
            override fun onAnimationCancel(animation: Animator) {
                canceled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (canceled) return
                v.bg.setImageDrawable(d)
                if (bgAnim === animation) bgAnim = null
                org.akanework.gramophone.logic.P3xPerf.mark("bg_fade_end")
                P3xBgBus.kick()
            }
        })
        bgAnim = a
        P3xBgBus.kick()
        a.start()
    }

    // ---------------------------------------------------------------- ghosts (neighbour pages)

    private fun refreshGhosts(force: Boolean = false) {
        val v = views ?: return
        val p = activity.getPlayer() ?: return
        val waiting = syncWait
        if (!force && waiting == null && (committing || dragging)) return
        if (committing) return
        if (waiting != null) {
            // the player has not reported the song we just swiped to yet; keep what we know
            if (p.currentMediaItem?.mediaId != waiting) return
            syncWait = null
        }
        if (p.mediaItemCount == 0) return
        val cur = p.currentMediaItem
        val ni = p.nextMediaItemIndex
        nextItem = if (ni != C.INDEX_UNSET) p.getMediaItemAt(ni) else null
        val pi = p.previousMediaItemIndex
        restart = p.currentPosition > p.maxSeekToPreviousPosition || pi == C.INDEX_UNSET
        prevItem = if (restart) cur else p.getMediaItemAt(pi)
        nextItem?.let { bindGhost(v.gNext, it) }
        prevItem?.let { bindGhost(v.gPrev, it) }
    }

    private fun bindGhost(g: Ghost, item: MediaItem) {
        val v = views ?: return
        val md = item.mediaMetadata
        val gt: CharSequence = md.title ?: ""
        if (g.title.text.toString() != gt.toString()) g.title.text = gt
        val ga: CharSequence = md.artist ?: sheet.context.getString(R.string.unknown_artist)
        if (g.artist.text.toString() != ga.toString()) g.artist.text = ga
        (g.title as? MarqueeTextView)?.primeMarquee()
        (g.artist as? MarqueeTextView)?.primeMarquee()
        val dt = detailsText(md)
        g.details.text = dt
        g.details.visibility = if (dt.isEmpty()) View.GONE else View.VISIBLE
        g.title.setTextColor(sheet.p3xTitleColorFor(item))
        g.title.setTextSize(TypedValue.COMPLEX_UNIT_PX, v.title.textSize)
        g.title.typeface = v.title.typeface
        g.artist.setTextColor(v.artist.currentTextColor)
        g.artist.setTextSize(TypedValue.COMPLEX_UNIT_PX, v.artist.textSize)
        g.artist.typeface = v.artist.typeface
        g.details.setTextColor(v.details.currentTextColor)
        val uri = md.artworkUri
        if (g.key != uri || g.cover.drawable == null) {
            // never show the previous song's picture while the new one loads
            if (g.key != uri) g.cover.setImageDrawable(null)
            g.key = uri
            g.cover.loadNoPlaceholder(uri) {
                scale(Scale.FILL)
                error(R.drawable.ic_default_cover)
            }
        }
    }

    // ---------------------------------------------------------------- lyric line

    fun setLyrics(l: SemanticLyrics?) {
        lyricHandler.removeCallbacks(noLyricsRunnable)
        lyrics = l
        lyricsFor = activity.getPlayer()?.currentMediaItem?.mediaId
        lyricIdx = -2
        val synced = l as? SemanticLyrics.SyncedLyrics
        when {
            l == null || l.unsyncedText.isEmpty() -> {
                lyricState = 1
                showLine("")
            }
            synced != null && synced.text.isNotEmpty() -> {
                lyricState = 2
                lyricHandler.removeCallbacks(wordTick)
                lyricHandler.postDelayed(wordTick, 200L)
                updateLyricLine()
            }
            else -> {
                lyricState = 3
                showLine(sheet.context.getString(R.string.p3x_lyrics_unsynced))
            }
        }
    }

    /** The swipe ghosts follow the accent as it changes, so a swipe never shows the old color. */
    fun recolorGhostTitles(color: Int) {
        val v = views ?: return
        for (g in listOf(v.gPrev, v.gNext)) {
            if (g.title.currentTextColor != org.akanework.gramophone.logic.LikedSongs.PINK) g.title.setTextColor(color)
        }
    }

    fun recolorGhostArtists(color: Int) {
        val v = views ?: return
        v.gPrev.artist.setTextColor(color)
        v.gNext.artist.setTextColor(color)
    }

    // ---- word by word: sung words turn bold + accent (real word times when the lyrics have
    // them, otherwise the line time is spread over the words by their length)
    private class W(val s: Int, val e: Int, val begin: Long)

    // words and lines light up this many ms before their time stamp
    private val LYRIC_LEAD = 200L
    private fun p3xOffset() = org.akanework.gramophone.logic.P3xLyricOffset.get(
        activity, activity.getPlayer()?.currentMediaItem?.mediaId
    )
    private var wordRanges: List<W> = emptyList()
    private var wordApplied = 0
    private var lineReadyAt = 0L
    private val wordTick = object : Runnable {
        override fun run() {
            tickWords()
            lyricHandler.postDelayed(this, 60L)
        }
    }

    private fun buildWords(line: SemanticLyrics.LyricLine, shown: String): List<W> {
        val out = ArrayList<W>()
        val lead = line.text.length - line.text.trimStart().length
        val ws = line.words
        if (!ws.isNullOrEmpty()) {
            for (x in ws) {
                val s = (x.charRange.first - lead).coerceIn(0, shown.length)
                val e = (x.charRange.last + 1 - lead).coerceIn(s, shown.length)
                if (e > s) out += W(s, e, x.begin.toLong())
            }
            if (out.isNotEmpty()) return out
        }
        val start = line.start.toLong()
        var end = line.end.toLong()
        if (end <= start + 300L) end = start + 3000L
        val total = shown.count { !it.isWhitespace() }.coerceAtLeast(1)
        var i = 0
        var acc = 0
        while (i < shown.length) {
            while (i < shown.length && shown[i].isWhitespace()) i++
            val s = i
            while (i < shown.length && !shown[i].isWhitespace()) i++
            if (i > s) {
                out += W(s, i, start + (end - start) * acc / total)
                acc += i - s
            }
        }
        return out
    }

    private fun tickWords() {
        val tv = lyricView ?: return
        if (lyricState != 2 || wordRanges.isEmpty()) return
        if (P3xFx.queueActive) return
        if (android.os.SystemClock.uptimeMillis() < lineReadyAt) return
        val pos = (activity.getPlayer()?.currentPosition ?: return) + LYRIC_LEAD + p3xOffset()
        var lit = 0
        for (w in wordRanges) if (w.begin <= pos) lit++ else break
        if (lit == wordApplied) return
        val text = shownLine ?: return
        if (tv.text?.toString() != text) return // the line is still sliding in or out
        wordApplied = lit
        if (lit == 0) {
            tv.text = text
            return
        }
        val sp = android.text.SpannableString(text)
        val c = org.akanework.gramophone.logic.P3xAccent.latest
        for (k in 0 until lit) {
            val w = wordRanges[k]
            if (w.e > w.s && w.e <= text.length) {
                sp.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), w.s, w.e, 0)
                sp.setSpan(android.text.style.ForegroundColorSpan(c), w.s, w.e, 0)
            }
        }
        tv.text = sp
    }

    fun updateLyricLine() {
        if (lyricState != 2) return
        val syn = lyrics as? SemanticLyrics.SyncedLyrics ?: return
        val pos = ((activity.getPlayer()?.currentPosition ?: return) + LYRIC_LEAD + p3xOffset())
            .coerceAtLeast(0L).toULong()
        var idx = -1
        for (i in syn.text.indices) {
            val ln = syn.text[i]
            if (ln.isTranslated || ln.start > pos) continue
            if (idx < 0 || ln.start >= syn.text[idx].start) idx = i
        }
        // the line is over (solo, break, outro): clear it instead of leaving it stuck
        if (idx >= 0 && pos.toLong() > lineGoneAt(syn, idx)) idx = -1
        if (idx == lyricIdx) return
        lyricIdx = idx
        val shownText = if (idx < 0) "" else syn.text[idx].text.trim()
        wordRanges = if (idx < 0) emptyList() else buildWords(syn.text[idx], shownText)
        showLine(shownText)
    }

    /**
     * When line [i] should disappear. Real end times are used when the file has them; plain
     * line-synced lyrics only say when the NEXT line starts, so there it is estimated.
     */
    private fun lineGoneAt(syn: SemanticLyrics.SyncedLyrics, i: Int): Long {
        val line = syn.text[i]
        val start = line.start.toLong()
        var next = Long.MAX_VALUE
        for (l in syn.text) {
            val s = l.start.toLong()
            if (s > start && s < next) next = s
        }
        val last = line.words?.lastOrNull()
        if (last != null) {
            val end = last.endInclusive?.toLong()
            return if (end != null && end < next - 50L) end + 1500L else last.begin.toLong() + 3000L
        }
        val end = line.end.toLong()
        if (!line.endIsImplicit && end > start && end < next - 50L) return end + 800L
        return start + (2500L + 150L * line.text.trim().length).coerceIn(4000L, 9000L)
    }

    /** New line slides up and fades in while the old one slides up and fades out. */
    private fun showLine(text: String) {
        val tv = lyricView ?: return
        if (text == shownLine) return
        shownLine = text
        wordApplied = 0
        lineReadyAt = android.os.SystemClock.uptimeMillis() + 150L
        org.akanework.gramophone.logic.P3xLyricBus.publish(if (lyricState == 2) text else "")
        tv.setTextColor(0xFFFFFFFF.toInt())
        val dy = 10 * density
        tv.p3xCancel()
        if (tv.text.isNullOrEmpty() || tv.alpha < 0.05f) {
            tv.text = text
            tv.translationY = dy
            tv.alpha = 0f
            tv.p3xAnimate().alpha(1f).translationY(0f).setDuration(260).start()
            return
        }
        tv.p3xAnimate().alpha(0f).translationY(-dy).setDuration(140).withEndAction {
            tv.text = text
            tv.translationY = dy
            tv.p3xAnimate().alpha(1f).translationY(0f).setDuration(240).start()
        }.start()
    }

    // ---------------------------------------------------------------- touch handling

    /** Everything from the top of the cover down to the bottom, except the seek bar. */
    private fun inRegion(x: Float, y: Float): Boolean {
        val v = views ?: return false
        val cr = Rect(0, 0, v.coverFrame.width, v.coverFrame.height)
        sheet.offsetDescendantRectToMyCoords(v.coverFrame, cr)
        if (y < cr.top) return false
        v.slider?.let { s ->
            if (s.width > 0 && s.visibility == View.VISIBLE) {
                val sr = Rect(0, 0, s.width, s.height)
                sheet.offsetDescendantRectToMyCoords(s, sr)
                val pad = (8 * density).toInt()
                if (y >= sr.top - pad && y <= sr.bottom + pad) return false
            }
        }
        return true
    }

    /**
     * Safe zone of the swipe-up queue gesture: under the cover, everything except the seek bar
     * band (title, lyric line, time labels, buttons). With the lyrics open only below the seek
     * bar, so lyric scrolling never turns into a queue pull.
     */
    private fun inQueueZone(x: Float, y: Float): Boolean {
        val v = views ?: return false
        val cr = Rect(0, 0, v.coverFrame.width, v.coverFrame.height)
        sheet.offsetDescendantRectToMyCoords(v.coverFrame, cr)
        val lyrics = sheet.p3xLyricsOpen()
        // landscape has the cover beside the controls: "under the cover" means "right of it"
        val side = cr.right < sheet.width * 0.6f
        if (!lyrics && (if (side) x <= cr.right else y <= cr.bottom)) return false
        v.slider?.let { s ->
            if (s.width > 0 && s.visibility == View.VISIBLE) {
                val sr = Rect(0, 0, s.width, s.height)
                sheet.offsetDescendantRectToMyCoords(s, sr)
                val pad = (8 * density).toInt()
                if (y >= sr.top - pad && y <= sr.bottom + pad) return false
                if (lyrics && y < sr.top) return false
            }
        }
        return true
    }

    private var upStartRaw = 0f
    private var lastTapT = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    private fun startUp(rawY: Float) {
        upStartRaw = rawY
        val q = sheet.p3xNewQueueSheet()
        if (q == null) {
            isTracking = false
            return
        }
        upSheet = q
        upActive = true
        sheet.parent?.requestDisallowInterceptTouchEvent(true)
        q.p3xBeginDrag()
    }

    /** Returns true when the swipe gesture owns this touch stream. */
    fun handleTouch(ev: MotionEvent): Boolean {
        if (views == null) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // this same DOWN reaches us twice (intercept + touch): handle it once
                if (ev.downTime == lastDownTime && ev.eventTime == lastDownEvent) return false
                lastDownTime = ev.downTime
                lastDownEvent = ev.eventTime
                velocity?.recycle()
                velocity = null
                dragging = false
                grabbed = false
                dragBase = 0f
                isTracking = activity.getPlayer() != null && inRegion(ev.x, ev.y)
                if (isTracking) org.akanework.gramophone.logic.P3xBoost.poke(sheet.context, 3000L)
                startX = ev.x
                startY = ev.y
                sheet.requestUnbufferedDispatch(ev)
                upActive = false
                upSheet = null
                upZone = isTracking && inQueueZone(ev.x, ev.y)
                if (isTracking) {
                    // never locked: catch the page right where it is, even mid-animation
                    if (committing) {
                        grabCommit()
                    } else if (settle != null) {
                        P3xAnim.cancel(settle)
                        settle = null
                        dragBase = currentC
                        grabbed = true
                    }
                    velocity = VelocityTracker.obtain().also { it.addMovement(ev) }
                } else if (!committing) {
                    P3xAnim.end(settle)
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isTracking) return dragging
                velocity?.addMovement(ev)
                val dx = ev.x - startX
                val dy = ev.y - startY
                if (upActive) {
                    upSheet?.p3xDragUp(upStartRaw - ev.rawY)
                    return true
                }
                // a finger that first went down is closing the player: never a queue pull
                if (dy > 2f * density) upZone = false
                if (!dragging) {
                    if (abs(dx) > slop && abs(dx) > abs(dy) * 1.2f) {
                        refreshGhosts()
                        setLayers(true)
                        dragging = true
                        sheet.parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (upZone && dy < -3f * density && -dy > abs(dx) && !committing && !grabbed) {
                        startUp(ev.rawY)
                    } else if (abs(dy) > slop) {
                        isTracking = false
                    }
                }
                if (upActive) {
                    upSheet?.p3xDragUp(upStartRaw - ev.rawY)
                    return true
                }
                if (dragging) applyDrag(dragBase + dx)
                return dragging
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (upActive) {
                    val canceled = ev.actionMasked == MotionEvent.ACTION_CANCEL
                    velocity?.addMovement(ev)
                    velocity?.computeCurrentVelocity(1000)
                    val vy = velocity?.yVelocity ?: 0f
                    if (!canceled) upSheet?.p3xDragUp(upStartRaw - ev.rawY)
                    upSheet?.p3xRelease(vy, canceled)
                    upActive = false
                    upSheet = null
                    isTracking = false
                    velocity?.recycle()
                    velocity = null
                    return true
                }
                val was = dragging
                val wasGrabbed = grabbed
                val canceled = ev.actionMasked == MotionEvent.ACTION_CANCEL
                if (!was && !wasGrabbed && !canceled && abs(ev.x - startX) < slop &&
                    abs(ev.y - startY) < slop && ev.eventTime - ev.downTime < 260L
                ) {
                    val cv = views?.coverFrame
                    if (cv != null) {
                        val cr = Rect(0, 0, cv.width, cv.height)
                        sheet.offsetDescendantRectToMyCoords(cv, cr)
                        if (startX >= cr.left && startX <= cr.right && startY >= cr.top && startY <= cr.bottom) {
                            val now = ev.eventTime
                            if (now - lastTapT < 320L &&
                                Math.hypot((ev.x - lastTapX).toDouble(), (ev.y - lastTapY).toDouble()) < 90 * density
                            ) {
                                lastTapT = 0L
                                sheet.p3xDoubleTapLike()
                            } else {
                                lastTapT = now
                                lastTapX = ev.x
                                lastTapY = ev.y
                            }
                        }
                    }
                }
                if (was) {
                    velocity?.addMovement(ev)
                    velocity?.computeCurrentVelocity(1000)
                    val vx = velocity?.xVelocity ?: 0f
                    endDrag(dragBase + (ev.x - startX), vx, canceled)
                } else if (wasGrabbed) {
                    // just caught it and let go: glide into place, keep the new song
                    endDrag(dragBase, 0f, true)
                }
                dragging = false
                grabbed = false
                isTracking = false
                velocity?.recycle()
                velocity = null
                return was || wasGrabbed
            }
        }
        return dragging
    }

    private fun applyDrag(total: Float) {
        val w = sheet.width.toFloat().coerceAtLeast(1f)
        val canGo = if (total > 0) prevItem != null else nextItem != null
        val c = (if (canGo) total else total * 0.25f).coerceIn(-w, w)
        translate(c)
    }

    private fun translate(c: Float) {
        val v = views ?: return
        currentC = c
        val w = sheet.width.toFloat().coerceAtLeast(1f)
        val p = (abs(c) / w).coerceIn(0f, 1f)
        val showPrev = c > 0f && prevItem != null
        val showNext = c < 0f && nextItem != null
        // outgoing fades out while the incoming fades in (only when there is an incoming page)
        val pa = if (showPrev || showNext) p else 0f
        val ov = 3f * (1f - p) // tiny overlap so no seam/bar shows between the two covers
        // covers dip through black: outgoing dies fast, incoming rises slowly, black underlay shows
        val outA = Math.pow((1f - pa).toDouble(), 1.7).toFloat()
        val inA = Math.pow(pa.toDouble(), 1.7).toFloat()
        v.scrim?.alpha = 0f // a black underlay made the soft edge pop in afterwards
        v.lyricBox?.alpha = 1f - pa
        if (committing) {
            // the real views are already being updated to the new song: hide them and slide a
            // frozen copy of the old song out instead, so it can never turn into the next picture
            val inG = if (commitDir > 0) v.gPrev else v.gNext
            val clone = if (commitDir > 0) v.gNext else v.gPrev
            v.coverFrame.translationX = c
            v.textLayout.translationX = c
            v.coverFrame.alpha = 0f
            v.textLayout.alpha = 0f
            setGhost(inG, true, if (commitDir > 0) c - w + ov else c + w - ov, inA, pa)
            setGhost(clone, true, c, outA, 1f - pa)
            return
        }
        v.coverFrame.translationX = c
        v.coverFrame.alpha = outA
        v.textLayout.translationX = c
        v.textLayout.alpha = 1f - pa
        setGhost(v.gPrev, showPrev, c - w + ov, inA, pa)
        setGhost(v.gNext, showNext, c + w - ov, inA, pa)
    }

    private fun setGhost(g: Ghost, show: Boolean, tx: Float, coverAlpha: Float, alpha: Float) {
        val vis = if (show) View.VISIBLE else View.INVISIBLE
        if (g.cover.visibility != vis) {
            g.cover.visibility = vis
        }
        // the text stays attached (alpha only) so the next title's marquee is already running
        if (g.text.visibility != View.VISIBLE) g.text.visibility = View.VISIBLE
        g.cover.translationX = tx
        g.text.translationX = tx
        g.cover.alpha = coverAlpha
        g.text.alpha = if (show) alpha else 0f
    }

    private fun setLayers(on: Boolean) {
        val v = views ?: return
        val type = if (on) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
        for (x in listOf(v.coverFrame, v.textLayout, v.gPrev.cover, v.gNext.cover,
            v.gPrev.text, v.gNext.text)) {
            x.setLayerType(type, null)
        }
    }

    private fun endDrag(total: Float, vx: Float, canceled: Boolean) {
        val w = sheet.width.toFloat().coerceAtLeast(1f)
        val dir = if (total > 0) 1 else -1
        val target = if (dir > 0) prevItem else nextItem
        val flingMin = 800f * density
        val flingOk = abs(vx) > flingMin && (vx > 0) == (dir > 0) &&
                abs(total - dragBase) > slop * 2
        val p = activity.getPlayer()
        val commit = !canceled && p != null && target != null &&
                (abs(total) > w * 0.3f || flingOk)
        if (commit && p != null) {
            committing = true
            commitDir = dir
            commitTarget = target
            commitOld = p.currentMediaItem
            commitOldDrawable = views?.cover?.drawable
            prepareClone(dir)
            target?.let { sheet.p3xEarlyChange(it) }
            if (dir > 0) {
                val wasRestart = restart
                p.seekToPrevious()
                if (wasRestart) tick()
            } else {
                p.seekToNext()
            }
        }
        animateTo(if (commit) dir * w else 0f, commit, vx)
    }

    /**
     * Glide: starts at the speed the finger had on release (no snap), then brakes for a long time.
     */
    private fun animateTo(target: Float, commit: Boolean, vx: Float = 0f) {
        val w = sheet.width.toFloat().coerceAtLeast(1f)
        val dist = abs(target - currentC)
        val frac = (dist / w).coerceIn(0f, 1f)
        P3xAnim.cancel(settle)
        val a = ValueAnimator.ofFloat(currentC, target)
        val durMs = if (commit) 1150f + 450f * frac else 380f + 260f * frac
        a.duration = P3xAnim.ms(durMs.toLong())
        val toward = if (target >= currentC) vx else -vx
        val m0 = if (dist < 1f) 1f else
            (maxOf(toward, 0f) * (durMs / 1000f) / dist).coerceIn(0.8f, 2.5f)
        val n = 3.6f
        val k = n - m0
        a.interpolator = TimeInterpolator { t ->
            val u = 1f - t
            1f - Math.pow(u.toDouble(), n.toDouble()).toFloat() * (1f + k * t)
        }
        a.addUpdateListener { translate(it.animatedValue as Float) }
        a.addListener(object : AnimatorListenerAdapter() {
            private var canceled = false

            override fun onAnimationCancel(animation: Animator) {
                canceled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (settle === animation) settle = null
                if (canceled) return
                if (commit) {
                    finishCommit()
                } else {
                    translate(0f)
                    setLayers(false)
                    refreshGhosts()
                }
            }
        })
        settle = a
        a.p3xStart(durMs.toLong())
    }

    // ---------------------------------------------------------------- finishing a song change

    /** Real views take over the incoming song's look, so swapping back is invisible. */
    private fun adoptTarget(incoming: Ghost) {
        val v = views ?: return
        val md = commitTarget?.mediaMetadata ?: return
        forceText(v.title, md.title ?: "")
        forceText(v.artist, md.artist ?: sheet.context.getString(R.string.unknown_artist))
        updateDetails(md)
        val d = incoming.cover.drawable
        if (d != null) {
            v.cover.setImageDrawable(d.constantState?.newDrawable(sheet.resources) ?: d)
        } else {
            // ghost art not ready: never leave the previous song's picture on screen
            v.cover.setImageDrawable(null)
            v.cover.loadNoPlaceholder(md.artworkUri) {
                scale(Scale.FILL)
                error(R.drawable.ic_default_cover)
            }
        }
    }

    private fun forceText(tv: TextView, text: CharSequence) {
        (tv.getTag(R.id.fade_out_animation) as? android.view.ViewPropertyAnimator)?.cancel()
        (tv.getTag(R.id.fade_in_animation) as? android.view.ViewPropertyAnimator)?.cancel()
        tv.p3xCancel()
        tv.setTag(androidx.core.R.id.text, null)
        tv.text = text
        tv.alpha = 1f
        tv.visibility = View.VISIBLE
    }

    private fun prepareClone(dir: Int) {
        val v = views ?: return
        val old = commitOld ?: return
        val clone = if (dir > 0) v.gNext else v.gPrev
        bindGhost(clone, old)
        commitOldDrawable?.let { d ->
            clone.cover.setImageDrawable(d.constantState?.newDrawable(sheet.resources) ?: d)
            clone.key = old.mediaMetadata.artworkUri
        }
    }

    private fun finishCommit() {
        val v = views ?: return
        val incoming = if (commitDir > 0) v.gPrev else v.gNext
        adoptTarget(incoming)
        committing = false
        commitTarget = null
        commitOld = null
        commitOldDrawable = null
        translate(0f)
        setLayers(false)
        refreshGhosts()
    }

    /** The user touched the page while it was still gliding in: carry on from exactly there. */
    private fun grabCommit() {
        val v = views ?: return
        val w = sheet.width.toFloat().coerceAtLeast(1f)
        val dir = commitDir
        val target = commitTarget
        val old = commitOld
        val oldDrawable = commitOldDrawable
        P3xAnim.cancel(settle)
        settle = null
        val incoming = if (dir > 0) v.gPrev else v.gNext
        // where the incoming page is right now becomes the new "current" offset
        val r = if (dir > 0) currentC - w else currentC + w
        adoptTarget(incoming)
        committing = false
        commitTarget = null
        commitOld = null
        commitOldDrawable = null
        // the song we just left becomes the neighbour on the opposite side
        val oldGhost = if (dir > 0) v.gNext else v.gPrev
        if (old != null) {
            bindGhost(oldGhost, old)
            if (oldDrawable != null) {
                oldGhost.cover.setImageDrawable(
                    oldDrawable.constantState?.newDrawable(sheet.resources) ?: oldDrawable
                )
                oldGhost.key = old.mediaMetadata.artworkUri
            }
            if (dir > 0) {
                nextItem = old
                prevItem = null
            } else {
                prevItem = old
                nextItem = null
            }
        }
        val p = activity.getPlayer()
        if (target != null && p != null && p.currentMediaItem?.mediaId == target.mediaId) {
            syncWait = null
            refreshGhosts(force = true)
        } else {
            syncWait = target?.mediaId
        }
        translate(r)
        dragBase = r
        grabbed = true
    }

    private fun tick() {
        Haptics.tick(sheet.context)
    }
}
