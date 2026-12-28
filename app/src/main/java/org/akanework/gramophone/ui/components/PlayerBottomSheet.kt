/*
 *     Copyright (C) 2024 Akane Foundation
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

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.Log
import androidx.media3.session.MediaController
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetBehavior.BottomSheetCallback
import com.google.android.material.motion.MaterialBottomContainerBackHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.akanework.gramophone.BuildConfig
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.clone
import org.akanework.gramophone.logic.fadOutAnimation
import org.akanework.gramophone.logic.ui.MyBottomSheetBehavior
import org.akanework.gramophone.ui.MainActivity


class PlayerBottomSheet private constructor(
    context: Context, attributeSet: AttributeSet?, defStyleAttr: Int, defStyleRes: Int
) : FrameLayout(context, attributeSet, defStyleAttr, defStyleRes),
    Player.Listener, DefaultLifecycleObserver {
    constructor(context: Context, attributeSet: AttributeSet?)
            : this(context, attributeSet, 0, 0)

    companion object {
        private const val TAG = "PlayerBottomSheet"
    }

    private var standardBottomSheetBehavior: MyBottomSheetBehavior<FrameLayout>? = null

    @SuppressLint("RestrictedApi")
    private var lyricsBackHelper: MaterialBottomContainerBackHelper? = null
    private var bottomSheetBackCallback: OnBackPressedCallback? = null
    val fullPlayer: FullBottomSheet
    private val previewPlayer: View

    private val activity
        get() = context as MainActivity
    private val lifecycleOwner: LifecycleOwner
        get() = activity
    private val handler = Handler(Looper.getMainLooper())
    private val instance: MediaController?
        get() = activity.getPlayer()
    private val fragmentContainer: View by lazy { activity.findViewById(R.id.container)!! }
    private val lyricsFrame: View by lazy { activity.findViewById(R.id.lyric_framelayout)!! }
    private var lastActuallyVisible: Boolean? = null
    private var lastMeasuredHeight: Int? = null
    var visible = false
        set(value) {
            if (field != value) {
                field = value
                // TODO: this should be animated with predictive back once we switch to a better
                //  back stack.
                standardBottomSheetBehavior?.state =
                    if ((instance?.mediaItemCount ?: 0) > 0 && value) {
                        if (standardBottomSheetBehavior?.state
                            != BottomSheetBehavior.STATE_EXPANDED
                        )
                            BottomSheetBehavior.STATE_COLLAPSED
                        else BottomSheetBehavior.STATE_EXPANDED
                    } else {
                        BottomSheetBehavior.STATE_HIDDEN
                    }
            }
        }
    val actuallyVisible: Boolean
        get() = standardBottomSheetBehavior?.state != BottomSheetBehavior.STATE_HIDDEN
    val visibleAndExpanded: Boolean
        get() = standardBottomSheetBehavior?.state == BottomSheetBehavior.STATE_EXPANDED

    init {
        inflate(context, R.layout.bottom_sheet, this)
        visibility = INVISIBLE
        previewPlayer = findViewById(R.id.preview_player)!!
        fullPlayer = findViewById(R.id.full_player)!!

        setOnClickListener { open() }

        activity.controllerViewModel.addRecreationalPlayerListener(activity.lifecycle, this) {
            onMediaItemTransition(
                instance?.currentMediaItem,
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            )
        }
    }

    /** An empty queue must never leave the (empty) player on screen, e.g. after power off. */
    fun hideIfEmpty() {
        if ((instance?.mediaItemCount ?: 0) > 0) return
        // a restored "open" player with nothing to play had hidden the library: bring it back
        p3xShowBehind()
        if (instance != null) p3xWasEmpty = true
        val b = standardBottomSheetBehavior ?: return
        if (b.state != BottomSheetBehavior.STATE_HIDDEN) {
            b.state = BottomSheetBehavior.STATE_HIDDEN
        }
    }

    /** the queue was empty: the next song starts in the mini player, not in a stale open one */
    private var p3xWasEmpty = false

    fun open() {
        val b = standardBottomSheetBehavior ?: return
        if (b.state == BottomSheetBehavior.STATE_COLLAPSED) {
            b.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    private val p3xBehind: List<View> by lazy {
        listOf(R.id.container, R.id.main_bg_image, R.id.main_bg_fade_top, R.id.main_bg_fade_bottom)
            .mapNotNull { activity.findViewById<View>(it) }
    }

    /**
     * The open player covers the whole screen, so drawing the library under it is wasted GPU
     * time (6 ms a frame on the A16). Transparency only: no visibility change, no re-layout.
     */
    private fun p3xBehindAlpha(a: Float) {
        if (Build.VERSION.SDK_INT < 29) return
        p3xBehind.forEach { if (it.transitionAlpha != a) it.transitionAlpha = a }
    }

    private val p3xHideRun = Runnable {
        if (standardBottomSheetBehavior?.state == BottomSheetBehavior.STATE_EXPANDED &&
            fullPlayer.alpha >= 1f &&
            visibility == View.VISIBLE && (instance?.mediaItemCount ?: 0) > 0
        ) {
            p3xBehindAlpha(0f)
            org.akanework.gramophone.logic.P3xPerf.mark("hide_behind")
        }
    }

    /** Only once the player has been fully open and still for a moment. */
    private fun p3xHideBehindLater() {
        removeCallbacks(p3xHideRun)
        postDelayed(p3xHideRun, 400L)
    }

    private fun p3xShowBehind() {
        removeCallbacks(p3xHideRun)
        p3xBehindAlpha(1f)
    }

    private fun p3xLayers(lt: Int) {
        if (previewPlayer.layerType != lt) {
            previewPlayer.setLayerType(lt, null)
            fullPlayer.setLayerType(lt, null)
            lyricsFrame.setLayerType(lt, null)
        }
    }

    private val p3xSettle = Runnable {
        val b = standardBottomSheetBehavior ?: return@Runnable
        if (b.state != BottomSheetBehavior.STATE_EXPANDED) return@Runnable
        postOnAnimation {
            if (standardBottomSheetBehavior?.state == BottomSheetBehavior.STATE_EXPANDED) {
                p3xLayers(View.LAYER_TYPE_NONE)
                org.akanework.gramophone.logic.P3xPerf.mark("layers_off")
                p3xCoverBgs()
            }
        }
    }

    private fun p3xSettleLater() {
        removeCallbacks(p3xSettle)
        postOnAnimation { postOnAnimation(p3xSettle) }
    }

    /**
     * The opaque blurred cover fills the screen, so the sheet background and the player's own
     * solid color under it are two full-screen layers drawn for nothing. They come back as soon
     * as the player moves again (and whenever the player color is re-applied).
     */
    private fun p3xCoverBgs() {
        val pic = fullPlayer.findViewById<android.widget.ImageView>(R.id.bg_blur)?.drawable
        if (pic is android.graphics.drawable.BitmapDrawable) {
            fullPlayer.p3xCovered = true
            setSheetBgAlpha(0f)
            org.akanework.gramophone.logic.P3xPerf.mark("cover_bgs")
        }
    }

    private fun p3xUncoverBgs() {
        fullPlayer.p3xCovered = false
    }

    private val bottomSheetCallback = object : BottomSheetCallback() {
        override fun onStateChanged(
            bottomSheet: View,
            newState: Int,
        ) {
            // while the sheet moves its three big parts only fade: render each once into a
            // layer and fade that, instead of re-drawing every child offscreen on every frame
            val lt = if (newState == BottomSheetBehavior.STATE_DRAGGING ||
                newState == BottomSheetBehavior.STATE_SETTLING
            ) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
            org.akanework.gramophone.logic.P3xPerf.mark("sheet_state", newState.toString())
            if (newState == BottomSheetBehavior.STATE_DRAGGING ||
                newState == BottomSheetBehavior.STATE_SETTLING
            ) org.akanework.gramophone.logic.P3xBoost.poke(context, 1200L)
            if (newState == BottomSheetBehavior.STATE_EXPANDED) {
                // settle a moment later: library hidden first, layers dropped one frame after
                p3xSettleLater()
                p3xHideBehindLater()
                if (instance?.mediaItemCount == 0) post { hideIfEmpty() }
            } else {
                p3xShowBehind()
                removeCallbacks(p3xSettle)
                p3xLayers(lt)
                p3xUncoverBgs()
            }
            when (newState) {
                BottomSheetBehavior.STATE_EXPANDED -> fullPlayer.p3xSetExpanded(true)
                BottomSheetBehavior.STATE_COLLAPSED, BottomSheetBehavior.STATE_HIDDEN ->
                    fullPlayer.p3xSetExpanded(false)
            }
            when (newState) {
                BottomSheetBehavior.STATE_COLLAPSED, BottomSheetBehavior.STATE_HIDDEN ->
                    setSheetBgAlpha(0f)
                BottomSheetBehavior.STATE_EXPANDED -> setSheetBgAlpha(1f)
            }
            when (newState) {
                BottomSheetBehavior.STATE_COLLAPSED -> {
                    fullPlayer.visibilityDueToBottomSheet = GONE
                    previewPlayer.visibility = VISIBLE
                    fragmentContainer.visibility = VISIBLE
                    lyricsFrame.visibility = GONE
                    previewPlayer.alpha = 1f
                    fullPlayer.alpha = 0f
                    lyricsFrame.alpha = 0f
                    bottomSheetBackCallback!!.isEnabled = false
                }

                BottomSheetBehavior.STATE_DRAGGING, BottomSheetBehavior.STATE_SETTLING -> {
                    fullPlayer.visibilityDueToBottomSheet = VISIBLE
                    previewPlayer.visibility = VISIBLE
                    fragmentContainer.visibility = VISIBLE
                    lyricsFrame.visibility = VISIBLE
                }

                BottomSheetBehavior.STATE_EXPANDED -> {
                    previewPlayer.visibility = GONE
                    fullPlayer.visibilityDueToBottomSheet = VISIBLE
                    lyricsFrame.visibility = VISIBLE
                    previewPlayer.alpha = 0f
                    fullPlayer.alpha = 1f
                    lyricsFrame.alpha = 1f
                    bottomSheetBackCallback!!.isEnabled = true
                }

                 BottomSheetBehavior.STATE_HALF_EXPANDED -> {
                    previewPlayer.visibility = GONE
                    fullPlayer.visibilityDueToBottomSheet = VISIBLE
                    fragmentContainer.visibility = VISIBLE
                    lyricsFrame.visibility = VISIBLE
                    previewPlayer.alpha = 0f
                    fullPlayer.alpha = 1f
                    lyricsFrame.alpha = 1f
                    bottomSheetBackCallback!!.isEnabled = true
                }

                BottomSheetBehavior.STATE_HIDDEN -> {
                    previewPlayer.visibility = GONE
                    fullPlayer.visibilityDueToBottomSheet = GONE
                    fragmentContainer.visibility = VISIBLE
                    lyricsFrame.visibility = GONE
                    previewPlayer.alpha = 0f
                    fullPlayer.alpha = 0f
                    lyricsFrame.alpha = 0f
                    bottomSheetBackCallback!!.isEnabled = false
                }
            }
            dispatchBottomSheetInsets()
        }

        override fun onSlide(
            bottomSheet: View,
            slideOffset: Float,
        ) {
            if (slideOffset < 0) {
                // hidden state
                setSheetBgAlpha(0f)
                previewPlayer.alpha = 1 - (-1 * slideOffset)
                fullPlayer.alpha = 0f
                lyricsFrame.alpha = 0f
                return
            }
            if (slideOffset < 1f) p3xShowBehind()
            previewPlayer.alpha = 1 - (slideOffset)
            fullPlayer.alpha = slideOffset
            lyricsFrame.alpha = slideOffset
            setSheetBgAlpha(slideOffset)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        doOnLayout { // wait for CoordinatorLayout to finish to allow getting behaviour
            standardBottomSheetBehavior = MyBottomSheetBehavior.from(this)
            fullPlayer.minimize = {
                standardBottomSheetBehavior!!.state = BottomSheetBehavior.STATE_COLLAPSED
            }
            @SuppressLint("RestrictedApi")
            lyricsBackHelper =
                MaterialBottomContainerBackHelper(fullPlayer.bottomSheetFullLyricView)
            bottomSheetBackCallback = object : OnBackPressedCallback(enabled = false) {
                override fun handleOnBackStarted(backEvent: BackEventCompat) {
                    p3xShowBehind()
                    if (fullPlayer.bottomSheetFullLyricView.isVisible) {
                        @SuppressLint("RestrictedApi")
                        lyricsBackHelper!!.startBackProgress(backEvent)
                    } else {
                        standardBottomSheetBehavior!!.startBackProgress(backEvent)
                    }
                }

                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    if (fullPlayer.bottomSheetFullLyricView.isVisible) {
                        @SuppressLint("RestrictedApi")
                        lyricsBackHelper!!.updateBackProgress(backEvent)
                    } else {
                        standardBottomSheetBehavior!!.updateBackProgress(backEvent)
                    }
                }

                override fun handleOnBackPressed() {
                    if (fullPlayer.bottomSheetFullLyricView.isVisible) {
                        @SuppressLint("RestrictedApi")
                        val backEvent = lyricsBackHelper!!.onHandleBackInvoked()
                        if (backEvent == null || backEvent.progress == 0f
                            || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                        ) {
                            fullPlayer.bottomSheetFullLyricView.fadOutAnimation(FullBottomSheet.LYRIC_FADE_TRANSITION_SEC)
                            return
                        }
                        @SuppressLint("RestrictedApi")
                        lyricsBackHelper!!.finishBackProgressPersistent(
                            backEvent,
                            object : AnimatorListenerAdapter() {
                                override fun onAnimationStart(animation: Animator) {
                                    fullPlayer.bottomSheetFullLyricView.fadOutAnimation(FullBottomSheet.LYRIC_FADE_TRANSITION_SEC)
                                }
                            })
                    } else {
                        standardBottomSheetBehavior!!.handleBackInvoked()
                    }
                }

                override fun handleOnBackCancelled() {
                    p3xHideBehindLater()
                    if (fullPlayer.bottomSheetFullLyricView.isVisible) {
                        @SuppressLint("RestrictedApi")
                        lyricsBackHelper!!.cancelBackProgress()
                    } else {
                        standardBottomSheetBehavior!!.cancelBackProgress()
                    }
                }
            }
            /*
            lyricSheetBackCallback = object : OnBackPressedCallback(enabled = false) {
                override fun handleOnBackPressed() {
                    bottomSheetFullLyricRecyclerView.fadOutAnimation(LYRIC_FADE_TRANSITION_SEC)
                    bottomSheetFullLyricGradientViewUp.fadOutAnimation(LYRIC_FADE_TRANSITION_SEC)
                    bottomSheetFullLyricGradientViewDown.fadOutAnimation(LYRIC_FADE_TRANSITION_SEC)
                    bottomSheetLyricButton.isChecked = false
                    activity.onBackPressedDispatcher.addCallback(activity, bottomSheetBackCallback!!)
                    bottomSheetBackCallback!!.isEnabled = true
                }
            }

             */
            activity.onBackPressedDispatcher.addCallback(activity, bottomSheetBackCallback!!)
            standardBottomSheetBehavior!!.addBottomSheetCallback(bottomSheetCallback)
            hideIfEmpty()
            // this is required after onRestoreSavedInstanceState() in BottomSheetBehaviour
            bottomSheetCallback.onStateChanged(this, standardBottomSheetBehavior!!.state)
            lifecycleOwner.lifecycle.addObserver(this)
            updatePeekHeight()
            dispatchBottomSheetInsets()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        lastActuallyVisible = null
        lastMeasuredHeight = null
        fullPlayer.minimize = null
        lifecycleOwner.lifecycle.removeObserver(this)
        standardBottomSheetBehavior?.removeBottomSheetCallback(bottomSheetCallback)
        bottomSheetBackCallback?.remove()
        standardBottomSheetBehavior = null
        onStop(lifecycleOwner)
    }

    /** Collapsed = floating card on transparent sheet; the sheet fills in while expanding. */
    private fun setSheetBgAlpha(offset: Float) {
        val a = (offset.coerceIn(0f, 1f) * 255).toInt()
        val bg = background ?: return
        if (bg.alpha != a) {
            bg.alpha = a
            invalidateOutline()
        }
    }

    private fun updatePeekHeight() {
        previewPlayer.measure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.UNSPECIFIED
        )
        standardBottomSheetBehavior?.setPeekHeight(previewPlayer.measuredHeight, false)
    }

    fun getBottomPadding() = if (lastActuallyVisible == true) lastMeasuredHeight ?: 0 else 0

    private fun dispatchBottomSheetInsets() {
        if (lastMeasuredHeight == previewPlayer.measuredHeight &&
            lastActuallyVisible == actuallyVisible
        ) return
        if (BuildConfig.DEBUG) Log.i(TAG, "dispatching bottom sheet insets")
        lastMeasuredHeight = previewPlayer.measuredHeight
        lastActuallyVisible = actuallyVisible
        // This dispatches the last known insets again to force regeneration of
        // FragmentContainerView's insets which will in turn call generateBottomSheetInsets().
        val i = ViewCompat.getRootWindowInsets(activity.window.decorView)
        if (i != null) {
            ViewCompat.dispatchApplyWindowInsets(activity.window.decorView, i.clone())
        } else Log.e(TAG, "getRootWindowInsets returned null, this should NEVER happen")
    }

    override fun dispatchApplyWindowInsets(platformInsets: WindowInsets): WindowInsets {
        val insets = WindowInsetsCompat.toWindowInsetsCompat(platformInsets)
        val myInsets = insets.getInsets(
            WindowInsetsCompat.Type.systemBars()
                    or WindowInsetsCompat.Type.displayCutout()
        )
        // We here have to set up inset padding manually as the bottom sheet won't know what
        // View is behind the status bar, paddingTopSystemWindowInsets just allows it to go
        // behind it, which differs from the other padding*SystemWindowInsets. We can't use the
        // other padding*SystemWindowInsets to apply systemBars() because previewPlayer and
        // fullPlayer should extend into system bars AND display cutout. previewPlayer can't use
        // fitsSystemWindows because it doesn't want top padding from status bar.
        // We have to do it manually, duh.
        val cardSide = ((if (resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE) 96 else 12) *
                resources.displayMetrics.density).toInt()
        val cardGap = (10 * resources.displayMetrics.density).toInt()
        previewPlayer.setPadding(
            myInsets.left + cardSide, 0, myInsets.right + cardSide, myInsets.bottom + cardGap
        )
        // Let fullPlayer handle insets itself (and discard result as it's irrelevant to hierarchy)
        ViewCompat.dispatchApplyWindowInsets(fullPlayer, insets.clone())
        // Same for lyrics view
        ViewCompat.dispatchApplyWindowInsets(fullPlayer.bottomSheetFullLyricView, insets.clone())
        // Now make sure BottomSheetBehaviour has the correct View height set.
        if (isLaidOut && !isLayoutRequested) {
            updatePeekHeight()
        } else {
            doOnNextLayout {
                updatePeekHeight()
                dispatchBottomSheetInsets()
            }
        }
        val i = insets.getInsetsIgnoringVisibility(
            WindowInsetsCompat.Type.systemBars()
                    or WindowInsetsCompat.Type.displayCutout()
        )
        return WindowInsetsCompat.Builder(insets)
            .setInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout(), Insets.of(0, myInsets.top, 0, 0)
            )
            .setInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout(), Insets.of(0, i.top, 0, 0)
            )
            .build()
            .toWindowInsets()!!
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        val shouldBeHidden = (instance?.mediaItemCount ?: 0) <= 0 || !visible
        visibility = if ((instance?.mediaItemCount ?: 0) > 0) VISIBLE else INVISIBLE
        val hasSongs = (instance?.mediaItemCount ?: 0) > 0
        val fromEmpty = p3xWasEmpty && hasSongs
        if (hasSongs) p3xWasEmpty = false else hideIfEmpty()
        if ((instance?.mediaItemCount ?: 0) > 0)
            activity.findViewById<View>(R.id.idle_play)?.visibility = GONE
        CoroutineScope(Dispatchers.Main).launch {
            while (standardBottomSheetBehavior?.state == BottomSheetBehavior.STATE_SETTLING) {
                delay(100)
            }
            doOnLayout {
                val state = standardBottomSheetBehavior?.state
                val newState = if (!shouldBeHidden) {
                    if (fromEmpty && state != BottomSheetBehavior.STATE_COLLAPSED ||
                        state != BottomSheetBehavior.STATE_EXPANDED
                        && state != BottomSheetBehavior.STATE_COLLAPSED) {
                        BottomSheetBehavior.STATE_COLLAPSED
                    } else null
                } else {
                    BottomSheetBehavior.STATE_HIDDEN
                }
                // if we are destroyed after onMediaItemTransition but before this runs,
                // standardBottomSheetBehavior will be null
                if (newState != null) {
                    standardBottomSheetBehavior?.state = newState
                } else if (state == BottomSheetBehavior.STATE_EXPANDED) {
                    // the controller can connect after the player was already restored open
                    p3xHideBehindLater()
                }
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)
        fullPlayer.onStop()
    }
}