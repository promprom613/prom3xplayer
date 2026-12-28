/*
 *     Copyright (C) 2025 nift4
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.ui.components

import android.content.Context
import android.content.SharedPreferences
import android.view.View
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import org.akanework.gramophone.logic.P3xFx
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaBrowser
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted.Companion.WhileSubscribed
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.stateIn
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.dpToPx
import org.akanework.gramophone.logic.getBooleanStrict
import org.akanework.gramophone.logic.replaceAllSupport
import org.akanework.gramophone.logic.ui.MyRecyclerView
import org.akanework.gramophone.logic.utils.Flags
import org.akanework.gramophone.ui.GramophoneTheme
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.compose.MqState
import org.akanework.gramophone.ui.fragments.compose.QueueRoot
import org.akanework.gramophone.ui.fragments.compose.rememberMqState

// TODO:
//  queue menu flickers when queue sheet isnt full height
class PlaylistQueueSheet(
    context: Context, private val activity: MainActivity
) : P3xOverlay(context, activity), Player.Listener {
    private val instance: MediaBrowser?
        get() = activity.getPlayer()
    val playlistAdapter: PlaylistCardAdapter
    private val touchHelper: ItemTouchHelper
    private val recyclerView: RecyclerView
    val durationView: Chronometer
    private val queueHead: ComposeView
    private val mqEnabled: Boolean
    private var mqState: MqState? = null
    private var lockEdit = MutableStateFlow(false)

    private var p3xSheet: View? = null
    private var p3xScrim: View? = null
    private var p3xSettle: android.animation.ValueAnimator? = null
    private var p3xHidden = 0f
    private var p3xGesture = false

    /** warm = already showing, hidden below the screen and untouchable, waiting for the finger */
    var p3xWarm = false
        private set
    var p3xOpened = false
        private set
    var p3xSignature = 0L
        private set


    init {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        mqEnabled = Flags.MQ_UI && prefs.getBooleanStrict("mq_preview", true)

        setContentView(R.layout.playlist_bottom_sheet)

        recyclerView = findViewById<MyRecyclerView>(R.id.recyclerview)!!

        ViewCompat.setOnApplyWindowInsetsListener(recyclerView) { v, ic ->
            val i = ic.getInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.navigationBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            val i2 = ic.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.navigationBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(i.left, 0, i.right, i.bottom)
            findViewById<View>(R.id.queue_ring)?.let { ring ->
                val lp = ring.layoutParams as? android.view.ViewGroup.MarginLayoutParams
                if (lp != null) {
                    val m = (context.resources.displayMetrics.heightPixels * 0.22f).toInt()
                    if (lp.bottomMargin != m) {
                        lp.bottomMargin = m
                        ring.layoutParams = lp
                    }
                }
            }
            return@setOnApplyWindowInsetsListener WindowInsetsCompat.Builder(ic)
                .setInsets(
                    WindowInsetsCompat.Type.systemBars()
                            or WindowInsetsCompat.Type.displayCutout(),
                    Insets.of(0, i.top, 0, 0)
                )
                .setInsetsIgnoringVisibility(
                    WindowInsetsCompat.Type.systemBars()
                            or WindowInsetsCompat.Type.displayCutout(),
                    Insets.of(0, i2.top, 0, 0)
                )
                .build()
        }
        playlistAdapter = PlaylistCardAdapter()
        val callback = playlistAdapter.PlaylistCardMoveCallback()
        touchHelper = ItemTouchHelper(callback)
        touchHelper.attachToRecyclerView(recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(context)
        recyclerView.adapter = playlistAdapter
        recyclerView.fastScroll(null, null)

        durationView = Chronometer(context)
        durationView.isCountDown = true

        queueHead = findViewById(R.id.queue_head)!!
        p3xSheet = sheetView
        p3xScrim = scrimView
        p3xSetupRing()
        findViewById<View>(R.id.queue_switch)?.setOnClickListener { v ->
            val s = org.akanework.gramophone.logic.GramophonePlaybackService
                .instanceForWidgetAndLyricsOnly ?: return@setOnClickListener
            if (s.p3xQueueNames().isNotEmpty() && s.p3xStepQueue(false)) {
                v.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            } else {
                org.akanework.gramophone.logic.P3xQueues.hint(activity)
            }
        }
        queueHead.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val coroutineScope = rememberCoroutineScope()

                // TODO: very inelegant.
                val pureDarkFlow by lazy {
                    callbackFlow {
                        val cb = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                            if (key == "pureDark") {
                                trySendBlocking(prefs.getBooleanStrict("pureDark", true))
                            }
                        }
                        prefs.registerOnSharedPreferenceChangeListener(cb)
                        awaitClose {
                            prefs.unregisterOnSharedPreferenceChangeListener(cb)
                        }
                    }.stateIn(
                        lifecycleScope, WhileSubscribed(),
                        prefs.getBooleanStrict("pureDark", true)
                    )
                }
                val pureDark by pureDarkFlow.collectAsState()

                GramophoneTheme(
                    pureDark = pureDark
                ) {
                    val mqState =
                        rememberMqState(
                            coroutineScope, activity, this@PlaylistQueueSheet,
                        )
                    this@PlaylistQueueSheet.mqState = mqState
                    val pagerState = rememberPagerState(
                        initialPage = if (Flags.MQ_UI) 0 else 1,
                        pageCount = { 2 }
                    )

                    QueueRoot(
                        mqState = mqState,
                        pagerState = pagerState,
                        coroutineScope = coroutineScope,
                        durationView = durationView,
                        mqEnabled = mqEnabled,
                        onDismiss = { dismiss() },
                        onRecyclerScrollTo = {
                            mqState.playlist.first.indexOfFirst { i ->
                                i == (instance?.currentMediaItemIndex ?: 0)
                            }.takeIf { it != -1 }?.let { recyclerView.smoothScrollToPosition(it) }
                        }
                    )
                }
            }
        }

        activity.controllerViewModel.addRecreationalPlayerListener(lifecycle, this) {
            onMediaItemTransition(
                instance?.currentMediaItem,
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            )
            onIsPlayingChanged(instance?.isPlaying ?: false)
        }
    }

    // ---------------------------------------------------------------- swipe gesture driver
    fun p3xComputeSignature(): Long {
        val c = instance ?: return -1L
        var h = c.mediaItemCount.toLong()
        for (i in 0 until c.mediaItemCount) h = h * 31L + c.getMediaItemAt(i).mediaId.hashCode()
        return h
    }

    private fun p3xHiddenPx(): Float {
        val v = p3xSheet
        val parentH = ((v?.parent as? View)?.height ?: 0).toFloat()
        val top = (v?.top ?: 0).toFloat()
        return if (parentH > 0f && v != null && v.height > 0) (parentH - top).coerceAtLeast(1f)
        else context.resources.displayMetrics.heightPixels.toFloat()
    }

    /** Shows the sheet ahead of time, invisible and untouchable, so the swipe has no startup lag. */
    fun p3xWarmUp() {
        if (isShowing) return
        p3xSignature = p3xComputeSignature()
        p3xSheet?.translationY = context.resources.displayMetrics.heightPixels.toFloat()
        p3xWarm = true
        val tw = android.os.SystemClock.uptimeMillis()
        show()
        org.akanework.gramophone.logic.P3xPerf.mark("queue_warm_ready", "${android.os.SystemClock.uptimeMillis() - tw} ms")
        // paint the whole sheet once (2% alpha, offscreen later) so the first swipe has no
        // first-draw cost; then it waits hidden
        p3xPrerender = true
        p3xSheet?.let { v ->
            v.alpha = 0.02f
            v.translationY = 0f
            v.postDelayed({
                if (p3xPrerender) {
                    p3xPrerender = false
                    v.alpha = 1f
                    v.translationY = context.resources.displayMetrics.heightPixels.toFloat()
                    // asleep: an invisible view is never drawn, so the equalizer bars, the
                    // mirrored background and the accent fades cost nothing while it waits
                    v.visibility = View.INVISIBLE
                }
            }, 450L)
        }
    }

    private var p3xPrerender = false
    private var p3xDirty = false

    private fun p3xAsleep() = p3xWarm && !p3xOpened && !p3xGesture

    /** Player events that arrived while the warm sheet slept are applied right before it shows. */
    private val p3xFlushRun = Runnable { if (p3xAsleep() && p3xDirty) p3xFlush() }

    private fun p3xScheduleFlush(ms: Long) {
        val v = sheetView ?: return
        v.removeCallbacks(p3xFlushRun)
        v.postDelayed(p3xFlushRun, ms)
    }

    private fun p3xFlush() {
        org.akanework.gramophone.logic.P3xPerf.mark("queue_flush")
        p3xDirty = false
        if (mqState == null || mqState?.isDetached() == true) return
        val i = instance?.currentMediaItemIndex
        playlistAdapter.currentMediaItemIndex = i?.let { mqState!!.playlist.first.indexOf(i) }
        playlistAdapter.currentIsPlaying = instance?.isPlaying ?: false
        mqState!!.updateTimer()
        if (p3xScrollToPlaying) {
            p3xScrollToPlaying = false
            val pos = i?.let { mqState!!.playlist.first.indexOf(it) }
            if (pos != null && pos >= 0) {
                (recyclerView.layoutManager as? LinearLayoutManager)
                    ?.scrollToPositionWithOffset(pos, recyclerView.height / 4)
            }
        }
    }

    /** Removes a warm sheet without anything showing for a frame. */
    fun p3xSilentDismiss() {
        p3xPrerender = false
        p3xSheet?.visibility = View.INVISIBLE
        p3xScrim?.visibility = View.INVISIBLE
        dismiss()
    }

    /** Starts a finger-driven open. Cold (not warmed) sheets open hidden below the screen. */
    fun p3xBeginDrag() {
        p3xGesture = true
        org.akanework.gramophone.logic.P3xPerf.mark("queue_begin", if (p3xWarm) "warm" else "COLD")
        org.akanework.gramophone.logic.P3xPerf.phase("queue_gesture")
        P3xFx.queueActive = true
        P3xFx.queueDragging = true
        p3xPrerender = false
        p3xSheet?.alpha = 1f
        p3xSheet?.visibility = View.VISIBLE
        p3xLayer(true)
        if (p3xDirty) p3xFlush()
        if (p3xWarm) return
        p3xSheet?.translationY = context.resources.displayMetrics.heightPixels.toFloat()
        p3xDim(0f)
        show()
    }

    private fun p3xApply(ty: Float, hidden: Float) {
        p3xSheet?.translationY = ty
        p3xDim(0.5f * (1f - (ty / hidden).coerceIn(0f, 1f)))
    }

    /** Dim = alpha of a black view inside the sheet window: no window relayout per frame. */
    private fun p3xDim(a: Float) {
        p3xScrim?.alpha = a
    }

    /** rawY = finger position on screen: the top edge of the queue follows it 1:1. */
    fun p3xDragTo(rawY: Float) {
        val v = p3xSheet ?: return
        if (v.height <= 0) return
        val hidden = p3xHiddenPx()
        p3xHidden = hidden
        p3xApply((rawY - v.top).coerceIn(0f, hidden), hidden)
    }

    /** Hide drag: the sheet follows the finger downwards by [dy] pixels. */
    fun p3xDragBy(dy: Float) {
        val v = p3xSheet ?: return
        if (v.height <= 0) return
        val hidden = p3xHiddenPx()
        p3xHidden = hidden
        p3xApply(dy.coerceIn(0f, hidden), hidden)
    }

    /**
     * Lets go: settles open or closed from where the finger left it, with the finger's speed.
     * Opens when it is above [openBelow] of the way down (or flung up), closes otherwise.
     */
    fun p3xRelease(vyPxPerS: Float, canceled: Boolean, openBelow: Float = 0.62f) {
        val v = p3xSheet
        if (v == null || v.height <= 0) {
            p3xGesture = false
            if (p3xOpened || !p3xWarm) dismiss()
            return
        }
        val hidden = p3xHiddenPx()
        p3xHidden = hidden
        val from = v.translationY
        val open = when {
            vyPxPerS < -600f -> true
            vyPxPerS > 600f -> false
            else -> from < hidden * openBelow
        }
        val to = if (open) 0f else hidden
        p3xSettle?.cancel()
        val dist = kotlin.math.abs(to - from)
        val a = android.animation.ValueAnimator.ofFloat(from, to)
        a.duration = org.akanework.gramophone.logic.P3xAnim.exact(
            (140f + 170f * (dist / hidden)).toLong()
        )
        a.interpolator = android.view.animation.DecelerateInterpolator(1.8f)
        a.addUpdateListener { p3xApply(it.animatedValue as Float, hidden) }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            private var canceledAnim = false
            override fun onAnimationCancel(animation: android.animation.Animator) {
                canceledAnim = true
            }

            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (p3xSettle === animation) p3xSettle = null
                if (canceledAnim) return
                p3xGesture = false
                P3xFx.queueDragging = false
                if (open) {
                    p3xApply(0f, hidden)
                    p3xDim(0.5f)
                    p3xOpened = true
                    org.akanework.gramophone.logic.P3xPerf.mark("queue_opened")
                    org.akanework.gramophone.logic.P3xPerf.phase("queue_open")
                    p3xLayer(false)
                    setBackEnabled(true)
                } else if (!p3xWarm) {
                    p3xLayer(false)
                    dismiss()
                } else {
                    p3xSleepAgain(hidden) // stays prepared, hidden, for the next swipe
                }
            }
        })
        p3xSettle = a
        a.start()
    }

    private var p3xScrollToPlaying = false

    private fun p3xSleepAgain(hidden: Float) {
        p3xLayer(false)
        P3xFx.queueActive = false
        P3xFx.queueDragging = false
        p3xApply(hidden, hidden)
        p3xSheet?.visibility = View.INVISIBLE
        p3xOpened = false
        p3xGesture = false
        setBackEnabled(false)
        p3xScrollToPlaying = true
        p3xDirty = true
        p3xScheduleFlush(600L)
        org.akanework.gramophone.logic.P3xPerf.mark("queue_closed")
        org.akanework.gramophone.logic.P3xPerf.phase("player_open")
    }

    /** A finger on the opening queue catches it where it is instead of fighting the glide. */
    private var qX = 0f
    private var qY = 0f
    private var qHead = false

    /** Sideways swipe over the queue header switches to the next saved queue. */
    private fun p3xSwipeQueues(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            qX = ev.rawX
            qY = ev.rawY
            val loc = IntArray(2)
            queueHead.getLocationOnScreen(loc)
            qHead = !mqEnabled && p3xOpened && ev.rawY >= loc[1] && ev.rawY <= loc[1] + queueHead.height
        } else if (qHead && ev.actionMasked == android.view.MotionEvent.ACTION_UP) {
            val dx = ev.rawX - qX
            if (kotlin.math.abs(dx) > 90 * context.resources.displayMetrics.density &&
                kotlin.math.abs(dx) > 2 * kotlin.math.abs(ev.rawY - qY) &&
                org.akanework.gramophone.logic.GramophonePlaybackService
                    .instanceForWidgetAndLyricsOnly?.p3xStepQueue(dx < 0) == true
            ) {
                queueHead.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                val c = android.view.MotionEvent.obtain(ev)
                c.action = android.view.MotionEvent.ACTION_CANCEL
                p3xHideTouch(c)
                super.dispatchTouchEvent(c)
                c.recycle()
                return true
            }
        }
        return false
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (p3xAsleep()) return false
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            val a = p3xSettle
            val v = p3xSheet
            if (a != null && v != null && p3xOpened.not() && v.translationY < p3xHidden * 0.5f) {
                a.cancel()
                p3xSettle = null
                p3xApply(0f, p3xHidden.coerceAtLeast(1f))
                p3xDim(0.5f)
                p3xOpened = true
                p3xGesture = false
            }
        }
        if (p3xSwipeQueues(ev)) return true
        if (p3xHideTouch(ev)) return true
        return super.dispatchTouchEvent(ev) || p3xOpened
    }

    // ---- hide drag over the header and over the list while it is scrolled to the top
    private var hDown = false
    private var hDrag = false
    private var hZone = 0 // 1 header, 2 list
    private var hY0 = 0f
    private var hX0 = 0f
    private var hBase = 0f
    private var hVt: android.view.VelocityTracker? = null

    private fun p3xHideTouch(ev: android.view.MotionEvent): Boolean {
        if (!p3xOpened || p3xGesture && p3xSettle != null) return false
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                hDown = true
                hDrag = false
                hY0 = ev.rawY
                hX0 = ev.rawX
                val loc = IntArray(2)
                queueHead.getLocationOnScreen(loc)
                val headBottom = loc[1] + queueHead.height
                recyclerView.getLocationOnScreen(loc)
                hZone = when {
                    ev.rawY <= headBottom -> 1
                    ev.rawY >= loc[1] && ev.rawY <= loc[1] + recyclerView.height -> 2
                    else -> 0
                }
                hVt?.recycle()
                hVt = android.view.VelocityTracker.obtain().also { it.addMovement(ev) }
            }

            android.view.MotionEvent.ACTION_MOVE -> {
                if (!hDown) return false
                hVt?.addMovement(ev)
                if (!hDrag) {
                    val dy = ev.rawY - hY0
                    val dx = ev.rawX - hX0
                    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop * 0.5f
                    if (hZone != 0 && dy > slop && dy > kotlin.math.abs(dx) &&
                        (hZone == 1 || !recyclerView.canScrollVertically(-1))
                    ) {
                        hDrag = true
                        P3xFx.queueDragging = true
                        p3xLayer(true)
                        hBase = ev.rawY
                        p3xSettle?.cancel()
                        p3xSettle = null
                        // children get a cancel so the list / buttons stop reacting
                        val c = android.view.MotionEvent.obtain(ev)
                        c.action = android.view.MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(c)
                        c.recycle()
                    }
                }
                if (hDrag) {
                    p3xDragBy((ev.rawY - hBase) * P3X_HIDE_GAIN)
                    return true
                }
            }

            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                val was = hDrag
                hDown = false
                hDrag = false
                if (was) {
                    hVt?.addMovement(ev)
                    hVt?.computeCurrentVelocity(1000)
                    val vy = (hVt?.yVelocity ?: 0f) * P3X_HIDE_GAIN
                    hVt?.recycle()
                    hVt = null
                    p3xRelease(vy, ev.actionMasked == android.view.MotionEvent.ACTION_CANCEL, 0.4f)
                    return true
                }
                hVt?.recycle()
                hVt = null
            }
        }
        return false
    }

    /** Swipe-up open: the sheet rises faster than the finger. */
    fun p3xDragUp(travel: Float) {
        val v = p3xSheet ?: return
        if (v.height <= 0) return
        val hidden = p3xHiddenPx()
        p3xHidden = hidden
        p3xApply((hidden - travel * P3X_OPEN_GAIN).coerceIn(0f, hidden), hidden)
    }

    private fun addRaw(vt: android.view.VelocityTracker, ev: android.view.MotionEvent) {
        val c = android.view.MotionEvent.obtain(ev)
        c.setLocation(ev.rawX, ev.rawY)
        vt.addMovement(c)
        c.recycle()
    }

    private fun p3xSetupRing() {
        val ring = findViewById<android.widget.ImageView>(R.id.queue_ring) ?: return
        ring.setImageDrawable(
            org.akanework.gramophone.logic.P3xRingDrawable(context.resources.displayMetrics.density)
        )
        val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
        var downY = 0f
        var drag = false
        var vt: android.view.VelocityTracker? = null
        ring.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    p3xSettle?.cancel()
                    p3xSettle = null
                    downY = ev.rawY
                    drag = false
                    vt?.recycle()
                    vt = android.view.VelocityTracker.obtain().also { addRaw(it, ev) }
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                }

                android.view.MotionEvent.ACTION_MOVE -> {
                    vt?.let { addRaw(it, ev) }
                    val dy = ev.rawY - downY
                    if (!drag && dy > slop) {
                        drag = true
                        P3xFx.queueDragging = true
                        p3xLayer(true)
                    }
                    if (drag) p3xDragBy(dy * P3X_HIDE_GAIN)
                }

                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    val canceled = ev.actionMasked == android.view.MotionEvent.ACTION_CANCEL
                    vt?.let { addRaw(it, ev) }
                    vt?.computeCurrentVelocity(1000)
                    val vy = vt?.yVelocity ?: 0f
                    vt?.recycle()
                    vt = null
                    if (drag) p3xRelease(vy * P3X_HIDE_GAIN, canceled, 0.3f)
                    else if (!canceled) p3xRelease(2000f, false) // a tap closes it too
                    drag = false
                }
            }
            true
        }
    }

    override fun show() {
        super.show()
        val view = sheetView!!
        // queue sheet is always AMOLED black, like the player; it eats touches so nothing
        // falls through to the scrim
        view.setBackgroundColor(android.graphics.Color.BLACK)
        view.isClickable = true
        p3xApplyBackground()
    }

    override fun dismiss() {
        org.akanework.gramophone.logic.P3xPerf.mark("queue_dismiss")
        org.akanework.gramophone.logic.P3xPerf.phase("player_open")
        P3xFx.queueActive = false
        P3xFx.queueDragging = false
        super.dismiss()
    }

    override fun onScrimTap() {
        if (p3xOpened) p3xRelease(2000f, false)
    }

    override fun onBackRequested() {
        if (p3xOpened) p3xRelease(2000f, false)
    }

    private fun p3xLayer(on: Boolean) {
        p3xSheet?.setLayerType(if (on) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE, null)
    }

    /** The list uses the same blurred background as the player; the top bar stays black. */
    private fun p3xApplyBackground() {
        if (recyclerView.background is org.akanework.gramophone.logic.P3xLiveBackground) return
        recyclerView.background = org.akanework.gramophone.logic.P3xLiveBackground {
            activity.findViewById<android.widget.ImageView>(R.id.bg_blur)?.drawable
        }
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: @Player.MediaItemTransitionReason Int
    ) {
        if (p3xAsleep()) {
            p3xDirty = true
            p3xScheduleFlush(1500L)
            return
        }
        if (mqState == null || mqState?.isDetached() == true) return
        val i = instance?.currentMediaItemIndex
        playlistAdapter.currentMediaItemIndex = i?.let { mqState!!.playlist.first.indexOf(i) }
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: @Player.DiscontinuityReason Int
    ) {
        if (p3xAsleep()) {
            p3xDirty = true
            p3xScheduleFlush(1500L)
            return
        }
        if (mqState == null || mqState?.isDetached() == true) return
        mqState!!.updateTimer()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (p3xAsleep()) {
            p3xDirty = true
            p3xScheduleFlush(1500L)
            return
        }
        playlistAdapter.currentIsPlaying = isPlaying
    }

    override fun onTimelineChanged(
        timeline: Timeline,
        reason: @Player.TimelineChangeReason Int
    ) {
        // TODO: support listening to externally caused changes to playlist (ie MCT).
        // playlistAdapter.updateList()
    }

    fun lockQueue(lock: Boolean) {
        lockEdit.value = lock
    }

    fun scrollToPositionWithOffsetCompat(position: Int, offset: Int) {
        (recyclerView as MyRecyclerView).scrollToPositionWithOffsetCompat(position, offset)
    }

    fun smoothScrollToCurrentPosition(position: Int) = recyclerView.post {
        position.takeIf { it != -1 }?.let { recyclerView.smoothScrollToPosition(it) }
    }

    fun setCurrentMediaItemIndex(currentMediaItemIndex: Int) {
        recyclerView.post {
            playlistAdapter.currentMediaItemIndex = currentMediaItemIndex
        }
    }

    inner class PlaylistCardAdapter : EditSongAdapter(activity, true, lockEdit) {
        var currentMediaItemIndex: Int? = null
            set(value) {
                if (field != value) {
                    val oldValue = field
                    field = value

                    if (oldValue != null) {
                        notifyItemChanged(oldValue, true)
                    }
                    if (value != null) {
                        notifyItemChanged(value, true)
                    }
                }
            }
        var currentIsPlaying: Boolean? = null
            set(value) {
                if (field != value) {
                    field = value
                    mqState?.updateTimer()
                    if (value != null && currentMediaItemIndex != null) {
                        currentMediaItemIndex?.let {
                            notifyItemChanged(it, false)
                        }
                    }
                }
            }

        override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: List<Any?>) {
            if (payloads.isNotEmpty() && payloads.all { it == "p3x_sel" }) {
                p3xSelectable(holder, position)
                return
            }
            p3xBind(holder, position, payloads)
            p3xSelectable(holder, position)
            val playing = currentMediaItemIndex != null && position == currentMediaItemIndex
            val bg = holder.itemView.background
            if (!playing) {
                if (bg is org.akanework.gramophone.logic.P3xRowDecor) {
                    bg.animate = false
                    holder.itemView.background = null
                }
            } else {
                val dd = (bg as? org.akanework.gramophone.logic.P3xRowDecor)
                    ?: org.akanework.gramophone.logic.P3xRowDecor(
                        holder.itemView.resources.displayMetrics.density
                    ).also { holder.itemView.background = it }
                dd.playing = true
                holder.nowPlaying.visibility = View.GONE
                dd.animate = !mqState!!.isDetached() && currentIsPlaying == true
            }
        }

        override val longPressDrag = false

        private val p3xRedraw = object : org.akanework.gramophone.logic.P3xRefreshable {
            override fun p3xRefresh() {
                queueHead.visibility =
                    if (org.akanework.gramophone.logic.P3xSelection.items.isEmpty()) View.VISIBLE
                    else View.INVISIBLE
                notifyItemRangeChanged(0, itemCount, "p3x_sel")
            }
        }

        private fun p3xToggle(position: Int) {
            org.akanework.gramophone.logic.P3xSelection.register(p3xRedraw)
            org.akanework.gramophone.logic.P3xSelectionBar.ensure(activity) {
                mqState?.playlist?.second?.toList() ?: emptyList()
            }
            org.akanework.gramophone.logic.P3xSelection.toggle(getItem(position))
        }

        private fun p3xSelectable(holder: ViewHolder, position: Int) {
            val selection = org.akanework.gramophone.logic.P3xSelection
            holder.itemView.foreground = if (selection.has(getItem(position).mediaId))
                android.graphics.drawable.ColorDrawable(0x50FFFFFF) else null
            holder.itemView.setOnLongClickListener {
                val p = holder.bindingAdapterPosition
                if (p >= 0) p3xToggle(p)
                true
            }
        }

        private fun p3xHandleRight(holder: ViewHolder) {
            val parent = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            val unset = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
            val handle = holder.dragHandle
            val lp = handle.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            if (lp.endToEnd == R.id.more) return
            lp.startToStart = R.id.more
            lp.endToEnd = R.id.more
            handle.layoutParams = lp
            val side = (10 * handle.resources.displayMetrics.density).toInt()
            handle.setPaddingRelative(side, handle.paddingTop, side, handle.paddingBottom)
            val cover = holder.itemView.findViewById<View>(R.id.coverCardView)
            val c = cover.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            c.startToEnd = unset
            c.startToStart = parent
            cover.layoutParams = c
        }

        private fun p3xBind(holder: ViewHolder, position: Int, payloads: List<Any?>) {
            holder.dragHandle.visibility = if (mqState!!.isDetached()) View.GONE else View.VISIBLE
            // swiping removes, so the drag handle takes the place of the old X button
            holder.closeButton.visibility = View.INVISIBLE
            p3xHandleRight(holder)
            if (payloads.isNotEmpty()) {
                if (payloads.none { it is Boolean && it }) {
                    holder.nowPlaying.drawable?.level =
                        if (!mqState!!.isDetached() && currentIsPlaying == true) 1 else 0
                    return
                }
                if (currentMediaItemIndex == null || position != currentMediaItemIndex) {
                    (holder.nowPlaying.drawable as? NowPlayingDrawable?)?.level2Done = Runnable {
                        holder.nowPlaying.visibility = View.GONE
                        holder.nowPlaying.setImageDrawable(null)
                    }
                    holder.nowPlaying.drawable?.level = 2
                    return
                }
            } else {
                super.onBindViewHolder(holder, position, payloads)
                if (currentMediaItemIndex == null || position != currentMediaItemIndex)
                    return
            }
            if (holder.nowPlaying.visibility != View.VISIBLE) {
                holder.nowPlaying.setImageDrawable(
                    NowPlayingDrawable(holder.itemView.context)
                        .also {
                            it.level =
                                if (!mqState!!.isDetached() && currentIsPlaying == true) 1 else 0
                        })
                holder.nowPlaying.visibility = View.VISIBLE
            }
        }

        override fun onViewRecycled(holder: ViewHolder) {
            (holder.itemView.background as? org.akanework.gramophone.logic.P3xRowDecor)?.animate = false
            (holder.nowPlaying.drawable as? NowPlayingDrawable?)?.level2Done = null
            holder.nowPlaying.setImageDrawable(null)
            holder.nowPlaying.visibility = View.GONE
            holder.dragHandle.visibility = if (mqState!!.isDetached()) View.GONE else View.VISIBLE
            holder.closeButton.visibility = View.INVISIBLE
            super.onViewRecycled(holder)
        }

        override fun getItemCount(): Int =
            if (mqState!!.playlist.first.size != mqState!!.playlist.second.size)
                throw IllegalStateException()
            else mqState!!.playlist.first.size

        override fun onClick(pos: Int) {
            if (org.akanework.gramophone.logic.P3xSelection.items.isNotEmpty()) {
                p3xToggle(pos)
                return
            }
            if (mqState!!.isDetached()) {
                mqState!!.detachedQueue?.let {
                    mqState!!.loadDetached(mqState!!.playlist.first[pos])
                }
            } else {
                instance?.seekToDefaultPosition(mqState!!.playlist.first[pos])
            }
        }

        override fun onRowMoved(from: Int, to: Int) {
            val mediaController = activity.getPlayer()
            val from1 = mqState!!.playlist.first.removeAt(from)
            mqState!!.playlist.first.replaceAllSupport { if (it > from1) it - 1 else it }
            val movedItem = mqState!!.playlist.second.removeAt(from1)
            val to1 = if (to > 0) mqState!!.playlist.first[to - 1] + 1 else 0
            mqState!!.playlist.first.replaceAllSupport { if (it >= to1) it + 1 else it }
            mqState!!.playlist.first.add(to, to1)
            mqState!!.playlist.second.add(to1, movedItem)
            mediaController?.moveMediaItem(from1, to1)
            notifyItemMoved(from, to)
            val currentIndex = currentMediaItemIndex
            if (currentIndex != null) {
                if (currentIndex == from)
                    currentMediaItemIndex = to
                else if (from < to && from < currentIndex && currentIndex <= to)
                    currentMediaItemIndex = currentIndex - 1
                else if (from > to && to <= currentIndex && currentIndex < from)
                    currentMediaItemIndex = currentIndex + 1
            }
            mqState!!.updateTimer() // TODO: this could be more efficient
        }

        override fun removeItem(pos: Int) {
            p3xRemove(pos)
        }

        private fun p3xRemove(pos: Int) {
            if (pos >= mqState!!.playlist.first.size) return
            val instance = activity.getPlayer()

            // remove queue if this is the last item, dismiss if no queues left
            if (mqState!!.playlist.first.size <= 1) {
                mqState!!.removeQueue()
                return
            }

            val idx = mqState!!.playlist.first.removeAt(pos)
            mqState!!.playlist.first.replaceAllSupport { if (it > idx) it - 1 else it }
            instance?.removeMediaItem(idx)
            val list = mqState!!.playlist
            val gone = list.second.removeAt(idx)
            org.akanework.gramophone.logic.P3xUndo.offer(activity, "Removed from queue") {
                instance?.addMediaItem(idx, gone)
                if (mqState?.playlist === list && idx <= list.second.size && pos <= list.first.size) {
                    list.first.replaceAllSupport { if (it >= idx) it + 1 else it }
                    list.first.add(pos, idx)
                    list.second.add(idx, gone)
                    notifyDataSetChanged()
                    setCurrentMediaItemIndex(list.first.indexOf(instance?.currentMediaItemIndex ?: 0))
                }
            }

            notifyItemRemoved(pos)
            if (pos == currentMediaItemIndex) {
                notifyItemChanged(currentMediaItemIndex!!, true)
            } else if (pos < (currentMediaItemIndex ?: -1)) {
                currentMediaItemIndex = currentMediaItemIndex!! - 1
            }
            mqState!!.updateTimer() // TODO: this could be more efficient
        }

        override fun getItem(pos: Int) = mqState!!.playlist.second[mqState!!.playlist.first[pos]]
        override fun startDrag(holder: ViewHolder) {
            touchHelper.startDrag(holder)
        }
    }
}

private const val P3X_HIDE_GAIN = 2.5f
private const val P3X_OPEN_GAIN = 1.8f
