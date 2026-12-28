/*
 *     Copyright (C) 2023 Akane Foundation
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

import org.akanework.gramophone.logic.P3xAnim
import org.akanework.gramophone.logic.P3xSync
import org.akanework.gramophone.logic.P3xOpt
import org.akanework.gramophone.logic.P3xWaveform
import org.akanework.gramophone.logic.p3xBlendTint
import org.akanework.gramophone.logic.p3xSwapIcon
import org.akanework.gramophone.logic.p3xStart
import org.akanework.gramophone.logic.p3xCancel
import org.akanework.gramophone.logic.p3xAnimate
import org.akanework.gramophone.logic.p3xBoost
import org.akanework.gramophone.logic.gramophoneApplication
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.DialogInterface
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.text.format.DateFormat
import android.util.AttributeSet
import android.view.AbsSavedState
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.view.WindowInsets
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.TooltipCompat
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.animation.addListener
import androidx.core.animation.doOnEnd
import androidx.core.content.edit
import androidx.core.graphics.Insets
import androidx.core.graphics.TypefaceCompat
import androidx.core.os.BundleCompat
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.postOnAnimationDelayed
import androidx.core.widget.NestedScrollView
import androidx.core.widget.TextViewCompat
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.ViewModel
import androidx.media3.common.C
import androidx.media3.common.HeartRating
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.Log
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.preference.PreferenceManager
import coil3.asDrawable
import coil3.dispose
import coil3.imageLoader
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowConversionToBitmap
import coil3.request.allowHardware
import coil3.request.error
import coil3.size.Scale
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import com.google.common.util.concurrent.Futures
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.GramophonePlaybackService
import org.akanework.gramophone.logic.Haptics
import org.akanework.gramophone.logic.LikedSongs
import org.akanework.gramophone.logic.p3xPop
import org.akanework.gramophone.logic.clone
import org.akanework.gramophone.logic.dpToPx
import org.akanework.gramophone.logic.fadInAnimation
import org.akanework.gramophone.logic.fadOutAnimation
import org.akanework.gramophone.logic.getAudioFormat
import org.akanework.gramophone.logic.getBooleanStrict
import org.akanework.gramophone.logic.getIntStrict
import org.akanework.gramophone.logic.getLyrics
import org.akanework.gramophone.logic.getTimer
import org.akanework.gramophone.logic.p3xUnder
import org.akanework.gramophone.logic.playOrPause
import org.akanework.gramophone.logic.setTextAnimation
import org.akanework.gramophone.logic.setTimer
import org.akanework.gramophone.logic.startAnimation
import org.akanework.gramophone.logic.updateMargin
import org.akanework.gramophone.logic.utils.AudioFormatDetector
import org.akanework.gramophone.logic.utils.AudioFormatDetector.AudioFormatInfo
import org.akanework.gramophone.logic.utils.AudioFormatDetector.AudioQuality
import org.akanework.gramophone.logic.utils.AudioFormatDetector.SpatialFormat
import org.akanework.gramophone.logic.utils.CalculationUtils
import org.akanework.gramophone.logic.utils.ColorUtils
import org.akanework.gramophone.logic.utils.Flags
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.ui.fragments.ArtistSubFragment
import org.akanework.gramophone.ui.fragments.DetailDialogFragment
import org.akanework.gramophone.ui.fragments.GeneralSubFragment
import uk.akane.libphonograph.items.albumId
import uk.akane.libphonograph.items.artistId
import uk.akane.libphonograph.manipulator.PlaylistSerializer.Entry
import java.text.NumberFormat
import java.text.ParseException
import kotlin.math.max
import kotlin.math.min

@SuppressLint("NotifyDataSetChanged")
class FullBottomSheet
    (context: Context, attrs: AttributeSet?, defStyleAttr: Int, defStyleRes: Int) :
    ConstraintLayout(context, attrs, defStyleAttr, defStyleRes), Player.Listener,
    SharedPreferences.OnSharedPreferenceChangeListener, MaterialButton.OnCheckedChangeListener {
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) :
            this(context, attrs, defStyleAttr, 0)

    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, 0)

    private val activity
        get() = context as MainActivity
    private val instance: MediaBrowser?
        get() = activity.getPlayer()
    var minimize: (() -> Unit)? = null

    private val viewModel by activity.viewModels<MyViewModel>()
    private var wrappedContext: Context? = null
    private var currentJob: CoroutineScope? = null
    private val p3xColorAnims = ArrayList<ValueAnimator>()
    private var currentDisposable: Disposable? = null
    private var isUserTracking = false
    private var runnableRunning = false
    private var firstTime = false
    private var enableQualityInfo = true
    private var polish: PlayerPolish? = null

    private val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
    private var currentFormat: AudioFormatDetector.AudioFormats? = null

    companion object {
        const val SLIDER_UPDATE_INTERVAL: Long = 100
        val BACKGROUND_COLOR_TRANSITION_SEC: Long get() = P3xAnim.exact(600L)

        /** base ms so that the manual (system scale 0) driver also lasts exactly 600 ms */
        val P3X_COLOR_BASE: Long get() = (600_000L / P3xAnim.real(1000L)).coerceAtLeast(1L)
        const val FOREGROUND_COLOR_TRANSITION_SEC: Long = 150
        const val LYRIC_FADE_TRANSITION_SEC: Long = 125
        private const val TAG = "FullBottomSheet"
    }

    private val touchListener =
        object : SeekBar.OnSeekBarChangeListener, Slider.OnSliderTouchListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val dest = instance?.mediaMetadata?.durationMs
                    if (dest != null) {
                        bottomSheetFullPosition.text =
                            CalculationUtils.convertDurationToTimeStamp((progress.toLong()))
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isUserTracking = true
                progressDrawable.animate = false
                p3xSeek?.playing = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val mediaId = instance?.currentMediaItem
                if (mediaId != null) {
                    if (seekBar != null) {
                        instance?.seekTo((seekBar.progress.toLong()))
                        bottomSheetFullLyricView.updateLyricPositionFromPlaybackPos()
                        polish?.updateLyricLine()
                    }
                }
                isUserTracking = false
                progressDrawable.animate =
                    instance?.isPlaying == true || instance?.playWhenReady == true
                p3xSeek?.playing = instance?.isPlaying == true
            }

            override fun onStartTrackingTouch(slider: Slider) {
                isUserTracking = true
            }

            override fun onStopTrackingTouch(slider: Slider) {
                val mediaId = instance?.currentMediaItem
                if (mediaId != null) {
                    instance?.seekTo((slider.value.toLong()))
                    bottomSheetFullLyricView.updateLyricPositionFromPlaybackPos()
                    polish?.updateLyricLine()
                }
                isUserTracking = false
            }
        }
    private val formatUpdateRunnable = Runnable {
        updateQualityIndicators(p3xFormatInfo())
    }
    var visibilityDueToLyrics: Int = VISIBLE
        set(value) {
            if (field != value) {
                field = value
                if (visibilityDueToBottomSheet == VISIBLE) {
                    visibility = value
                }
            }
        }
    var visibilityDueToBottomSheet: Int = GONE
        set(value) {
            if (field != value) {
                field = value
                if (value == VISIBLE) {
                    visibility = visibilityDueToLyrics
                } else {
                    visibility = value
                }
            }
        }
    private val bottomSheetFullCover: TransformableImageView
    private val bottomSheetFullTitle: TextView
    private val bottomSheetFullSubtitle: TextView
    private val bottomSheetFullControllerButton: MaterialButton
    private val bottomSheetFullNextButton: MaterialButton
    private val bottomSheetFullPreviousButton: MaterialButton
    private val bottomSheetFullDuration: TextView
    private val bottomSheetFullPosition: TextView
    private var bottomSheetFullQualityDetails: TextView
    private val bottomSheetFullSlideUpButton: MaterialButton
    private val bottomSheetShuffleButton: MaterialButton
    private val bottomSheetLoopButton: MaterialButton
    private val bottomSheetPlaylistButton: MaterialButton
    private val bottomSheetTimerButton: MaterialButton
    private val bottomSheetPlaybackSpeedButton: MaterialButton
    private val bottomSheetFavoriteButton: MaterialButton
    private val p3xHeart: android.widget.ImageView?
    private val p3xMore: android.widget.ImageView?
    private val p3xAdd: android.widget.ImageView?
    private var p3xLiked = false
    private var p3xPendingUntil = 0L
    private var p3xLastTransitionId: String? = null
    private var p3xLastChangeAt = 0L
    private val p3xColorRun = Runnable { addColorScheme() }
    private var p3xFmtKey: String? = null
    private var p3xGoodInfo: AudioFormatInfo? = null
    private var p3xGoodKey: String? = null
    private var p3xLoopRes = 0

    private fun p3xLoopTint() = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(p3xAccent, androidx.core.graphics.ColorUtils.setAlphaComponent(p3xAccent, 110))
    )

    private fun p3xSetLoopIcon(res: Int) {
        if (p3xLoopRes == res) return
        val first = p3xLoopRes == 0
        p3xLoopRes = res
        bottomSheetLoopButton.p3xSwapIcon(AppCompatResources.getDrawable(context, res), !first)
    }

    /**
     * Quality line for the current song. A like rewrites the playing item, and for a moment the
     * format list is empty, doubled or missing the bitrate: for the SAME song keep what we know
     * and only fill gaps, so the line never flickers or disappears.
     */
    private fun p3xFormatInfo(): AudioFormatInfo? {
        if (!enableQualityInfo) {
            p3xGoodInfo = null
            p3xGoodKey = null
            return null
        }
        val raw = AudioFormatDetector.detectAudioFormat(currentFormat)
        val key = instance?.currentMediaItem?.mediaId
        val good = p3xGoodInfo
        val info = if (key != null && key == p3xGoodKey && good != null) {
            if (raw == null) good else raw.copy(
                sampleRate = raw.sampleRate ?: good.sampleRate,
                bitDepth = raw.bitDepth ?: good.bitDepth,
                sourceChannels = raw.sourceChannels ?: good.sourceChannels,
                bitrate = raw.bitrate ?: good.bitrate
            )
        } else raw
        if (info != null || key != p3xGoodKey) {
            p3xGoodInfo = info
            p3xGoodKey = key
        }
        return info
    }
    private var p3xAccent: Int = Color.WHITE
        set(v) {
            field = v
            org.akanework.gramophone.logic.P3xAccent.set(v)
        }
    private var p3xPlaylists: List<uk.akane.libphonograph.items.Playlist> = emptyList()

    private fun p3xUpdatePlaylistLabel(item: MediaItem?) {
        val tv = findViewById<android.widget.TextView>(R.id.p3x_in_playlist) ?: return
        val id = item?.mediaId
        val names = if (id == null) emptyList() else p3xPlaylists.filter { p ->
            p !is uk.akane.libphonograph.dynamicitem.Favorite &&
                    p !is uk.akane.libphonograph.dynamicitem.RecentlyAdded &&
                    p.songList.any { it.mediaId == id }
        }.map { it.title ?: "" }.filter { it.isNotEmpty() }
        if (names.isEmpty()) tv.visibility = View.GONE else {
            tv.text = names.first() + if (names.size > 1) " +${names.size - 1}" else ""
            tv.visibility = View.VISIBLE
        }
    }
    private var p3xAnim: ValueAnimator? = null
    var p3xTitleBase: Int = 0
        private set
    val bottomSheetLyricButton: MaterialButton
    private val bottomSheetFullSeekBar: SeekBar
    private val bottomSheetFullSlider: Slider
    private val bottomSheetFullCoverFrame: MaterialCardView
    val bottomSheetFullLyricView: LyricsView by lazy {
        (parent as ViewGroup).findViewById<LyricsView>(R.id.lyric_frame)!!.also { v ->
            v.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xE62A2A2A.toInt())
                cornerRadius = 28 * resources.displayMetrics.density
            }
        }
    }
    private val progressDrawable: SquigglyProgress
    private var p3xSeek: P3xSeekDrawable? = null

    private fun p3xSeekStyle() = prefs.getString("p3x_seek_style", "0")?.toIntOrNull() ?: 0
    private var pqs: PlaylistQueueSheet? = null
    private var p3xNoCoverUntil = 0L
    private val p3xPrefetchRun = Runnable {
        val c = instance ?: return@Runnable
        val t = c.currentTimeline
        if (t.isEmpty) return@Runnable
        val repeat = if (c.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL
            else Player.REPEAT_MODE_OFF
        for (forward in listOf(true, false)) {
            var i = c.currentMediaItemIndex
            for (step in 0 until 2) {
                i = if (forward) t.getNextWindowIndex(i, repeat, c.shuffleModeEnabled)
                    else t.getPreviousWindowIndex(i, repeat, c.shuffleModeEnabled)
                if (i == C.INDEX_UNSET) break
                val u = c.getMediaItemAt(i).mediaMetadata.artworkUri ?: continue
                ArtBlur.load(context, u) { }
                val w = bottomSheetFullCover.width
                val h = bottomSheetFullCover.height
                if (w > 0 && h > 0) context.imageLoader.enqueue(
                    coil3.request.ImageRequest.Builder(context).data(u).size(w, h)
                        .scale(Scale.FILL).build()
                )
            }
        }
    }
    private val p3xCoverAction = Runnable {
        if (android.os.SystemClock.uptimeMillis() < p3xNoCoverUntil) return@Runnable
        activity.startFragment(DetailDialogFragment()) {
            putString("Id", instance?.currentMediaItem?.mediaId)
        }
    }

    init {
        inflate(context, R.layout.full_player, this)
        bottomSheetFullCoverFrame = findViewById(R.id.album_cover_frame)
        bottomSheetFullCover = findViewById(R.id.full_sheet_cover)
        bottomSheetFullTitle = findViewById(R.id.full_song_name)
        bottomSheetFullSubtitle = findViewById(R.id.full_song_artist)
        bottomSheetFullPreviousButton = findViewById(R.id.sheet_previous_song)
        bottomSheetFullControllerButton = findViewById(R.id.sheet_mid_button)
        bottomSheetFullNextButton = findViewById(R.id.sheet_next_song)
        bottomSheetFullPosition = findViewById(R.id.position)
        bottomSheetFullDuration = findViewById(R.id.duration)
        bottomSheetFullSeekBar = findViewById(R.id.slider_squiggly)
        bottomSheetFullSlider = findViewById(R.id.slider_vert)
        bottomSheetFullSlideUpButton = findViewById(R.id.slide_down)
        bottomSheetShuffleButton = findViewById(R.id.sheet_random)
        bottomSheetLoopButton = findViewById(R.id.sheet_loop)
        bottomSheetTimerButton = findViewById(R.id.timer)
        bottomSheetPlaybackSpeedButton = findViewById(R.id.playback_speed)
        bottomSheetFavoriteButton = findViewById(R.id.favor)
        p3xHeart = findViewById(R.id.p3x_heart)
        bottomSheetShuffleButton.visibility = View.GONE
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            context.gramophoneApplication.reader.playlistListFlow.collect {
                p3xPlaylists = it
                p3xUpdatePlaylistLabel(instance?.currentMediaItem)
            }
        }
        listOf(bottomSheetShuffleButton, bottomSheetFavoriteButton,
            bottomSheetTimerButton).forEach { b ->
            b.addOnCheckedChangeListener { v, _ -> v.p3xPop() }
        }
        // repeat: same smooth animation and duration as the play button (icon swap + tint blend)
        bottomSheetLoopButton.addOnCheckedChangeListener { v, checked ->
            val off = androidx.core.graphics.ColorUtils.setAlphaComponent(p3xAccent, 110)
            v.p3xBlendTint(if (checked) off else p3xAccent, if (checked) p3xAccent else off, p3xLoopTint())
        }
        p3xTitleBase = bottomSheetFullTitle.textColors.defaultColor
        p3xHeart?.setOnClickListener { p3xToggleLike() }
        p3xMore = null // the "..." button now lives in the bottom row (playlist slot)
        p3xAdd = findViewById(R.id.p3x_add)
        p3xAdd?.imageTintList = ColorStateList.valueOf(p3xTitleBase)
        p3xAdd?.setOnClickListener {
            val song = instance?.currentMediaItem
            if (song != null) {
                Haptics.tick(context)
                activity.addToPlaylistDialog(song)
            }
        }
        bottomSheetPlaylistButton = findViewById(R.id.playlist)
        bottomSheetLyricButton = findViewById(R.id.lyrics)
        bottomSheetFullQualityDetails = findViewById(R.id.quality_details)
        refreshSettings(null)
        prefs.registerOnSharedPreferenceChangeListener(this)
        polish = PlayerPolish(this, activity).also { it.attach() }
        activity.controllerViewModel.customCommandListeners.addCallback(activity.lifecycle) { _, command, _ ->
            when (command.customAction) {
                GramophonePlaybackService.SERVICE_TIMER_CHANGED -> updateTimer()

                GramophonePlaybackService.SERVICE_GET_LYRICS -> {
                    val parsedLyrics = instance?.getLyrics()
                    // the full lyrics screen is closed: feeding it only forced a re-layout
                    if (bottomSheetFullLyricView.visibility == VISIBLE) {
                        bottomSheetFullLyricView.updateLyrics(parsedLyrics)
                    }
                    polish?.setLyrics(parsedLyrics)
                }

                GramophonePlaybackService.SERVICE_GET_AUDIO_FORMAT -> {
                    val format = instance?.getAudioFormat()
                    val fmtKey = instance?.currentMediaItem?.mediaId
                    // a null report for the same song (e.g. right after a like) must not hide the line
                    if (format != null || fmtKey != p3xFmtKey) this.currentFormat = format
                    p3xFmtKey = fmtKey
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
                        !handler.hasCallbacks(formatUpdateRunnable)
                    ) {
                        // TODO: is 300ms long enough wait for stuff like bitrate? 100ms isn't.
                        handler.postDelayed(formatUpdateRunnable, 300)
                    }
                }

                else -> {
                    return@addCallback Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                }
            }
            return@addCallback Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        val seekBarProgressWavelength =
            context.resources
                .getDimensionPixelSize(R.dimen.media_seekbar_progress_wavelength)
                .toFloat()
        val seekBarProgressAmplitude =
            context.resources
                .getDimensionPixelSize(R.dimen.media_seekbar_progress_amplitude)
                .toFloat()
        val seekBarProgressPhase =
            context.resources
                .getDimensionPixelSize(R.dimen.media_seekbar_progress_phase)
                .toFloat()
        val seekBarProgressStrokeWidth =
            context.resources
                .getDimensionPixelSize(R.dimen.media_seekbar_progress_stroke_width)
                .toFloat()

        bottomSheetFullSeekBar.progressDrawable = SquigglyProgress().also {
            progressDrawable = it
            it.waveLength = seekBarProgressWavelength
            it.lineAmplitude = seekBarProgressAmplitude
            it.phaseSpeed = seekBarProgressPhase
            it.strokeWidth = seekBarProgressStrokeWidth
            it.transitionEnabled = true
            it.animate = false
        }
        // the 15 seek bar styles replace the old wave and slider
        p3xSeek = P3xSeekDrawable(context.resources.displayMetrics.density, p3xSeekStyle())
        bottomSheetFullSeekBar.progressDrawable = p3xSeek
        bottomSheetFullSeekBar.thumb = null
        bottomSheetFullSeekBar.splitTrack = false

        bottomSheetFullCover.setOnClickListener {
            // wait a moment: a second tap means "like", not "open details"
            removeCallbacks(p3xCoverAction)
            postDelayed(p3xCoverAction, 330L)
        }

        bottomSheetFullTitle.setOnClickListener {
            minimize?.invoke()
            activity.startFragment(GeneralSubFragment()) {
                putString("Id", instance?.currentMediaItem?.mediaMetadata?.albumId?.toString())
                putInt("Item", R.id.album)
            }
        }

        if (Flags.FORMAT_INFO_DIALOG) {
            bottomSheetFullQualityDetails.setOnClickListener {
                MaterialAlertDialogBuilder(wrappedContext ?: context)
                    .setTitle(R.string.audio_signal_chain)
                    .setMessage(
                        currentFormat?.prettyToString(context)
                            ?: context.getString(R.string.audio_not_initialized)
                    )
                    .setPositiveButton(android.R.string.ok) { _, _ -> }
                    .show()
            }
        }

        bottomSheetFullSubtitle.setOnClickListener {
            minimize?.invoke()
            activity.startFragment(ArtistSubFragment()) {
                putString("Id", instance?.currentMediaItem?.mediaMetadata?.artistId?.toString())
                putInt("Item", R.id.artist)
            }
        }

        bottomSheetTimerButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            val t = instance?.getTimer()
            val currentText = if (t?.first != null) context.getString(R.string.timer_expiry,
                DateFormat.getTimeFormat(context).format(System.currentTimeMillis() + t.first!!)
            ) else if (t?.second == true) context.getString(R.string.timer_expiry_end_of_this_song)
            else null
            if (currentText != null) {
                val dialog = MaterialAlertDialogBuilder(wrappedContext ?: context)
                    .setTitle(R.string.timer)
                    .setView(R.layout.dialog_sleep_timer_active)
                    .setNeutralButton(R.string.unset)  { _, _ ->
                        instance?.setTimer(0, false)
                    }
                    .setPositiveButton(android.R.string.ok) { _, _ -> }
                    .show()
                dialog.findViewById<TextView>(R.id.textView)!!.text = currentText
                dialog.findViewById<CheckBox>(R.id.checkBox)!!.let {
                    if (t!!.first == null) {
                        it.visibility = GONE
                    } else {
                        it.isChecked = t.second
                        it.setOnCheckedChangeListener { _, value ->
                            val newTime = instance?.getTimer()
                            instance?.setTimer(newTime?.first ?: 0, value)
                        }
                    }
                }
            } else {
                val dialog = MaterialAlertDialogBuilder(wrappedContext ?: context)
                    .setTitle(R.string.timer)
                    .setView(R.layout.dialog_sleep_timer)
                    .setNegativeButton(android.R.string.cancel) { _, _ -> }
                    .show()
                val lv = dialog.findViewById<ListView>(R.id.listView)!!
                val checkbox = dialog.findViewById<CheckBox>(R.id.checkBox)!!
                checkbox.isChecked = prefs.getBooleanStrict("lastTimerEos", false)
                val minutes = listOf(0, 1, 3, 5, 10, 15, 20, 30, 45, 60, 90)
                val items = minutes.map {
                    if (it > 0)
                        context.resources.getQuantityString(
                            R.plurals.minutes, it,
                            it
                        )
                    else
                        context.resources.getString(R.string.timer_end_of_this_song)
                } + context.resources.getString(R.string.other)
                lv.adapter = ArrayAdapter(
                    context, android.R.layout.simple_list_item_1,
                    items
                )
                lv.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
                    dialog.dismiss()
                    if (position == minutes.size) {
                        lateinit var et: EditText
                        lateinit var cb: CheckBox
                        // TODO find out why wrapped context does not work
                        val dialog2 = MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.timer)
                            .setView(R.layout.dialog_sleep_timer_custom)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                try {
                                    instance?.setTimer((NumberFormat.getInstance().parse(
                                        et.editableText.toString())!!.toFloat() * 60f *
                                            1000f).toInt(), cb.isChecked)
                                } catch (_: ParseException) {
                                    // race condition with button enable
                                }
                            }
                            .setNegativeButton(android.R.string.cancel) { _, _ -> }
                            .show()
                        val b = dialog2.getButton(DialogInterface.BUTTON_POSITIVE)
                        b.isEnabled = false
                        et = dialog2.findViewById(R.id.editText)!!
                        et.addTextChangedListener {
                            b.isEnabled = try {
                                NumberFormat.getInstance().parse(it.toString())!!.toFloat()
                                true
                            } catch (_: ParseException) {
                                false
                            }
                        }
                        cb = dialog2.findViewById(R.id.checkBox)!!
                        cb.isChecked = checkbox.isChecked
                    } else {
                        val duration = minutes[position] * 60 * 1000
                        val eos = duration == 0 || checkbox.isChecked
                        instance?.setTimer(duration, eos)
                    }
                }
            }
        }

        bottomSheetLoopButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            instance?.repeatMode =
                if (instance?.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF
                else Player.REPEAT_MODE_ONE
        }

        bottomSheetPlaybackSpeedButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            if (instance != null)
                showPlaybackSpeedDialog()
        }

        bottomSheetFavoriteButton.addOnCheckedChangeListener(this)

        // the "..." button took the old queue button's slot; the queue opens by swiping up
        bottomSheetPlaylistButton.setOnClickListener { v ->
            ViewCompat.performHapticFeedback(v, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            val item = instance?.currentMediaItem ?: return@setOnClickListener
            val pm = androidx.appcompat.widget.PopupMenu(context, v)
            org.akanework.gramophone.ui.adapters.p3xSongMenu(activity, item, pm)
            pm.menu.findItem(R.id.details)?.isVisible = false
            pm.menu.add("Playback speed").setOnMenuItemClickListener {
                org.akanework.gramophone.logic.P3xSpeed.show(activity)
                true
            }
            pm.menu.add("Sleep timer").setOnMenuItemClickListener {
                org.akanework.gramophone.logic.P3xSleep.show(activity)
                true
            }
            org.akanework.gramophone.logic.P3xSkipSilence.addTo(context, pm.menu)
            pm.show()
        }
        bottomSheetFullControllerButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            instance?.playOrPause()
        }
        // long press: stop playback and empty the queue, so the idle shuffle circle comes back
        bottomSheetFullControllerButton.setOnLongClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.LONG_PRESS)
            instance?.let { c ->
                org.akanework.gramophone.logic.P3xUndo.clearQueue(activity, c) {
                p3xKillQueue()
                c.stop()
                c.clearMediaItems()
                activity.playerBottomSheet.hideIfEmpty()
                postDelayed({ p3xKillQueue() }, 350L)
                }
            }
            true
        }
        bottomSheetFullPreviousButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            instance?.seekToPrevious()
        }
        bottomSheetFullPreviousButton.setOnLongClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.LONG_PRESS)
            instance?.seekBack()
            true
        }
        bottomSheetFullNextButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            instance?.seekToNext()
        }
        bottomSheetFullNextButton.setOnLongClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.LONG_PRESS)
            instance?.seekForward()
            true
        }
        bottomSheetShuffleButton.addOnCheckedChangeListener { _, isChecked ->
            instance?.shuffleModeEnabled = isChecked
        }

        bottomSheetFullSlider.addOnChangeListener { _, value, isUser ->
            if (isUser) {
                val dest = instance?.mediaMetadata?.durationMs
                if (dest != null) {
                    bottomSheetFullPosition.text =
                        CalculationUtils.convertDurationToTimeStamp((value).toLong())
                }
            }
        }

        bottomSheetFullSeekBar.setOnSeekBarChangeListener(touchListener)
        bottomSheetFullSlider.addOnSliderTouchListener(touchListener)

        bottomSheetFullSlideUpButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            minimize?.invoke()
        }

        bottomSheetLyricButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
            bottomSheetFullLyricView.updateLyrics(instance?.getLyrics())
            bottomSheetFullLyricView.fadInAnimation(LYRIC_FADE_TRANSITION_SEC)
        }

        bottomSheetShuffleButton.setOnClickListener {
            ViewCompat.performHapticFeedback(it, HapticFeedbackConstantsCompat.CONTEXT_CLICK)
        }

        val colorSecondaryContainer =
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSecondaryContainer,
                -1
            )
        val colorSurface = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurface,
            -1
        )
        val backgroundProcessedColor = ColorUtils.getColor(
            colorSurface,
            ColorUtils.ColorType.COLOR_BACKGROUND_ELEVATED,
            context
        )
        val colorContrastFainted = ColorUtils.getColor(
            colorSecondaryContainer,
            ColorUtils.ColorType.COLOR_CONTRAST_FAINTED,
            context
        )
        setBackgroundColor(backgroundProcessedColor)
        bottomSheetFullSlider.trackInactiveTintList = ColorStateList.valueOf(colorContrastFainted)

        activity.controllerViewModel.addRecreationalPlayerListener(activity.lifecycle, this) {
            firstTime = true
            updateTimer()
            onRepeatModeChanged(instance?.repeatMode ?: Player.REPEAT_MODE_OFF)
            onShuffleModeEnabledChanged(instance?.shuffleModeEnabled == true)
            onPlaybackStateChanged(instance?.playbackState ?: Player.STATE_IDLE)
            onMediaItemTransition(
                instance?.currentMediaItem,
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            )
            onMediaMetadataChanged(instance?.mediaMetadata ?: MediaMetadata.EMPTY)
            firstTime = false
        }
    }

    override fun onAttachedToWindow() {
        removeCallbacks(p3xWarmRunnable)
        postDelayed(p3xWarmRunnable, 4000L)
        super.onAttachedToWindow()
        val colorPrimary =
            MaterialColors.getColor(
                context,
                androidx.appcompat.R.attr.colorPrimary,
                -1
            )
        val colorSurface = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurface,
            -1
        )
        val backgroundProcessedColor = ColorUtils.getColor(
            colorSurface,
            ColorUtils.ColorType.COLOR_BACKGROUND_ELEVATED,
            context
        )
        bottomSheetFullLyricView.updateTextColor(
            androidx.core.graphics.ColorUtils.compositeColors(
                androidx.core.graphics.ColorUtils.setAlphaComponent(colorPrimary, 77),
                backgroundProcessedColor
            ),
            colorPrimary,
            androidx.core.graphics.ColorUtils.compositeColors(
                androidx.core.graphics.ColorUtils.setAlphaComponent(colorPrimary, 200),
                backgroundProcessedColor
            ),
        )
        bottomSheetFullSeekBar.progressTintList = ColorStateList.valueOf(p3xBoost(colorPrimary))
    }

    override fun onSaveInstanceState(): Parcelable {
        return Bundle().apply {
            putParcelable("Super", super.onSaveInstanceState())
            putBoolean("Lyrics", bottomSheetFullLyricView.isVisible)
        }
    }

    override fun onRestoreInstanceState(state: Parcelable?) {
        state as Bundle?
        if (state != null) {
            bottomSheetFullLyricView.isVisible = state.getBoolean("Lyrics")
            super.onRestoreInstanceState(BundleCompat.getParcelable(state, "Super", AbsSavedState::class.java))
        } else {
            super.onRestoreInstanceState(null)
        }
    }

    private fun updateTimer() {
        val t = instance?.getTimer()
        bottomSheetTimerButton.isChecked = t?.first != null || t?.second == true
        TooltipCompat.setTooltipText(
            bottomSheetTimerButton,
            if (t?.first != null) context.getString(
                if (t.second) R.string.timer_expiry_eos else R.string.timer_expiry,
                DateFormat.getTimeFormat(context).format(System.currentTimeMillis() + t.first!!)
            ) else if (t?.second == true) context.getString(R.string.timer_expiry_end_of_this_song)
            else context.getString(R.string.timer)
        )
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == "color_accuracy" || key == "content_based_color") {
            if (DynamicColors.isDynamicColorAvailable() &&
                prefs.getBooleanStrict("content_based_color", true)
            ) {
                addColorScheme()
            } else {
                removeColorScheme()
            }
        } else {
            refreshSettings(key)
        }
    }

    private fun refreshSettings(key: String?) {
        if (key == null || key == "p3x_seek_style") {
            bottomSheetFullSlider.visibility = GONE
            bottomSheetFullSeekBar.visibility = VISIBLE
            p3xSeek?.style = p3xSeekStyle()
            p3xWaveSchedule(instance?.currentMediaItem)
        }
        if (key == null || key == "audio_quality_info") {
            enableQualityInfo = prefs.getBooleanStrict("audio_quality_info", true)
            updateQualityIndicators(p3xFormatInfo())
        }
        if (key == null) {
            // the title is always centered and never bold
            bottomSheetFullTitle.gravity = Gravity.CENTER
            bottomSheetFullSubtitle.gravity = Gravity.CENTER
            bottomSheetFullTitle.typeface = TypefaceCompat.create(context, null, 400, false)
        }
        if (!prefs.getBoolean("p3x_corner0", false)) {
            // one time: the album corner default is 0 now
            prefs.edit().remove("album_round_corner").putBoolean("p3x_corner0", true).apply()
        }
        if (key == null || key == "album_round_corner") {
            bottomSheetFullCoverFrame.radius = prefs.getIntStrict(
                "album_round_corner",
                context.resources.getInteger(R.integer.round_corner_radius)
            ).dpToPx(context).toFloat()
        }
        if (key == null || key == "cookie_cover") {
            bottomSheetFullCover.setClip(prefs.getBooleanStrict("cookie_cover", false))
        }
    }

    private fun showPlaybackSpeedDialog() {
        val context = wrappedContext ?: context
        val initialPlaybackParameters = instance!!.playbackParameters
        val wantsToBeLocked = prefs.getBoolean("playback_tempo_pitch_locked", true)
        val isLocked =
            initialPlaybackParameters.pitch == initialPlaybackParameters.speed && wantsToBeLocked

        val tempoSlider = Slider(context).apply {
            valueFrom = 0.25f
            valueTo = 4.0f
            stepSize = 0.01f
            value = initialPlaybackParameters.speed.coerceIn(0.25f, 4.0f)
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { layoutParams = it }
        }

        val tempoText = TextView(context).apply {
            text = context.getString(
                R.string.tempo_pitch_value,
                context.getString(R.string.tempo),
                tempoSlider.value
            )
            gravity = Gravity.CENTER
            textSize = 16f
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { layoutParams = it }
        }

        val pitchSlider = Slider(context).apply {
            valueFrom = 0.25f
            valueTo = 4.0f
            stepSize = 0.01f
            value = initialPlaybackParameters.pitch.coerceIn(0.25f, 4.0f)
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { layoutParams = it }
        }

        val pitchText = TextView(context).apply {
            text = context.getString(
                R.string.tempo_pitch_value,
                context.getString(R.string.pitch),
                pitchSlider.value
            )
            gravity = Gravity.CENTER
            textSize = 16f
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { layoutParams = it }
        }

        val lockCheckbox = MaterialCheckBox(context).apply {
            text = context.getString(R.string.lock_tempo_pitch)
            isChecked = isLocked
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { layoutParams = it }
        }

        pitchSlider.isEnabled = !isLocked
        pitchText.isEnabled = !isLocked

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                48.dpToPx(context), 16.dpToPx(context),
                48.dpToPx(context), 0
            )
            addView(tempoText)
            addView(tempoSlider)
            addView(pitchText)
            addView(pitchSlider)
            addView(lockCheckbox)
        }

        tempoSlider.addOnChangeListener { _, value, fromUser ->
            tempoText.text = context.getString(
                R.string.tempo_pitch_value,
                context.getString(R.string.tempo),
                value
            )
            if (fromUser) {
                if (lockCheckbox.isChecked) {
                    pitchSlider.value = value
                }
                instance?.playbackParameters =
                    PlaybackParameters(tempoSlider.value, pitchSlider.value)
            }
        }

        pitchSlider.addOnChangeListener { _, value, fromUser ->
            pitchText.text = context.getString(
                R.string.tempo_pitch_value,
                context.getString(R.string.pitch),
                value
            )
            if (fromUser) {
                instance?.playbackParameters =
                    PlaybackParameters(tempoSlider.value, pitchSlider.value)
            }
        }

        lockCheckbox.setOnCheckedChangeListener { _, isChecked ->
            pitchSlider.isEnabled = !isChecked
            pitchText.isEnabled = !isChecked
            if (isChecked) {
                pitchSlider.value = tempoSlider.value
                instance?.playbackParameters =
                    PlaybackParameters(tempoSlider.value, pitchSlider.value)
            }
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.playback_speed)
            .setView(NestedScrollView(context).apply { addView(container) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                prefs.edit {
                    putBoolean("playback_tempo_pitch_locked", lockCheckbox.isChecked)
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                instance?.playbackParameters = initialPlaybackParameters
                if (wantsToBeLocked != isLocked) { // if external app changed speed/pitch.
                    prefs.edit {
                        putBoolean("playback_tempo_pitch_locked", false)
                    }
                }
            }
            .setNeutralButton(R.string.reset) { _, _ ->
                prefs.edit {
                    putBoolean("playback_tempo_pitch_locked", true)
                }
                instance?.playbackParameters = PlaybackParameters(1f, 1f)
            }
            .show()
    }

    fun onStop() {
        pqs?.dismiss()
        runnableRunning = false
    }

    override fun dispatchApplyWindowInsets(platformInsets: WindowInsets): WindowInsets {
        val insets = WindowInsetsCompat.toWindowInsetsCompat(platformInsets)
        val myInsets = insets.getInsets(
            WindowInsetsCompat.Type.systemBars()
                    or WindowInsetsCompat.Type.displayCutout()
        )
        setPadding(myInsets.left, myInsets.top, myInsets.right, myInsets.bottom)
        ViewCompat.dispatchApplyWindowInsets(bottomSheetFullLyricView, insets.clone())
        return WindowInsetsCompat.Builder(insets)
            .setInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout(), Insets.NONE
            )
            .setInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout(), Insets.NONE
            )
            .build()
            .toWindowInsets()!!
    }

    private fun removeColorScheme(key: String = "") {
        currentJob?.cancel()
        currentDisposable?.dispose()
        currentDisposable = null
        wrappedContext = null
        currentJob = CoroutineScope(Dispatchers.Default)
        currentJob!!.launch {
            applyColorScheme(true, key)
        }
    }

    private fun addColorScheme(forItem: MediaItem? = null) {
        currentJob?.cancel()
        currentDisposable?.dispose()
        currentDisposable = null
        val job = CoroutineScope(Dispatchers.Default)
        currentJob = job
        val mediaItem = forItem ?: instance?.currentMediaItem
        val p3xCoverKey = mediaItem?.mediaMetadata?.artworkUri?.toString() ?: ""
        val colorCacheKey = mediaItem?.mediaMetadata?.artworkUri?.let {
            "$it|" + prefs.getBoolean("color_accuracy", false)
        }
        job.launch {
            if (viewModel.lastBitmapUri?.equals(mediaItem?.mediaMetadata?.artworkUri) == true) {
                wrappedContext = makeWrappedContext(context,
                    viewModel.lastDynamicColorsOptions!!)
                applyColorScheme(false, p3xCoverKey)
                return@launch
            }
            val cachedOptions = colorCacheKey?.let { P3xColorCache.map.get(it) }
            if (cachedOptions != null) {
                // this cover was already analysed, skip the expensive color computation
                viewModel.lastBitmapUri = mediaItem?.mediaMetadata?.artworkUri
                viewModel.lastDynamicColorsOptions = cachedOptions
                wrappedContext = makeWrappedContext(context, cachedOptions)
                applyColorScheme(true, p3xCoverKey)
                return@launch
            }
            currentDisposable = context.imageLoader.enqueue(
                ImageRequest.Builder(context).apply {
                    data(mediaItem?.mediaMetadata?.artworkUri)
                    val colorAccuracy = prefs.getBoolean("color_accuracy", false)
                    if (colorAccuracy) {
                        size(256, 256)
                    } else {
                        size(16, 16)
                    }
                    allowConversionToBitmap(true)
                    scale(Scale.FILL)
                    target(onSuccess = {
                        val drawable = it.asDrawable(context.resources)
                        job.launch {
                            val bitmap = if (drawable is BitmapDrawable) drawable.bitmap else {
                                removeColorScheme(p3xCoverKey)
                                return@launch
                            }
                            val options = DynamicColorsOptions.Builder()
                                    .setContentBasedSource(bitmap)
                                    .build() // <-- this is computationally expensive!
                            viewModel.lastBitmapUri = mediaItem?.mediaMetadata?.artworkUri
                            viewModel.lastDynamicColorsOptions = options
                            colorCacheKey?.let { P3xColorCache.map.put(it, options) }

                            wrappedContext = makeWrappedContext(context, options)
                            applyColorScheme(true, p3xCoverKey)
                        }
                    }, onError = {
                        removeColorScheme(p3xCoverKey)
                    })
                    error(R.drawable.ic_default_cover)
                    allowHardware(false)
                }.build()
            )
        }
    }

    private fun makeWrappedContext(context: Context, options: DynamicColorsOptions) =
        DynamicColors.wrapContextIfAvailable(
            context,
            options
        ).apply {
            // TODO does https://stackoverflow.com/a/58004553 describe this or another bug? will google ever fix anything?
            resources.configuration.uiMode =
                context.resources.configuration.uiMode
        }.let { themeContext ->
            if (prefs.getBoolean("pureDark", true) &&
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            ) {
                ContextThemeWrapper(themeContext, R.style.ThemeOverlay_PureDark)
            } else themeContext
        }

    private fun updateQualityIndicators(info: AudioFormatInfo?) {
        val oldInfo =
            (bottomSheetFullQualityDetails.getTag(R.id.quality_details) as AudioFormatInfo?)
        if (oldInfo == info) return
        (bottomSheetFullQualityDetails.getTag(R.id.fade_in_animation) as ViewPropertyAnimator?)?.cancel()
        (bottomSheetFullQualityDetails.getTag(R.id.fade_out_animation) as ViewPropertyAnimator?)?.cancel()
        if (info == null && bottomSheetFullQualityDetails.isInvisible) return
        if (oldInfo != null)
            applyQualityInfo(oldInfo)
        bottomSheetFullQualityDetails.setTag(R.id.quality_details, info)
        bottomSheetFullQualityDetails.fadOutAnimation(300) {
            if (info == null)
                return@fadOutAnimation
            applyQualityInfo(info)
            bottomSheetFullQualityDetails.fadInAnimation(300)
        }
    }

    private fun applyQualityInfo(info: AudioFormatInfo) {
        val icon = when (info.spatialFormat) {
            SpatialFormat.SURROUND_5_0,
            SpatialFormat.SURROUND_5_1,
            SpatialFormat.SURROUND_6_1,
            SpatialFormat.SURROUND_7_1 -> R.drawable.ic_surround_sound

            SpatialFormat.DOLBY_AC3,
            SpatialFormat.DOLBY_EAC3,
            SpatialFormat.DOLBY_EAC3_JOC,
            SpatialFormat.DOLBY_AC4,
            SpatialFormat.DOLBY_TRUEHD -> R.drawable.ic_dolby

            SpatialFormat.DTS,
            SpatialFormat.DTS_EXPRESS,
            SpatialFormat.DTS_HD,
            SpatialFormat.DTS_UHD -> R.drawable.ic_dts

            else -> when (info.quality) {
                AudioQuality.HIRES -> R.drawable.ic_high_res
                AudioQuality.HD -> R.drawable.ic_hd
                AudioQuality.CD -> R.drawable.ic_cd
                AudioQuality.HQ -> R.drawable.ic_hq
                AudioQuality.LOSSY -> R.drawable.ic_lossy
                else -> null
            }
        }

        val drawable = icon?.let { iconRes ->
            AppCompatResources.getDrawable(context, iconRes)?.apply {
                setBounds(0, 0, 18.dpToPx(context), 18.dpToPx(context))
            }
        }
        bottomSheetFullQualityDetails.setCompoundDrawablesRelative(drawable, null, null, null)

        bottomSheetFullQualityDetails.text = buildString {
            var hadFirst = false
            info.bitDepth?.let {
                hadFirst = true
                append("${it}bit")
            }
            if (info.sampleRate != null) {
                if (hadFirst)
                    append(" / ")
                else
                    hadFirst = true
                append("${info.sampleRate / 1000f}kHz")
            }
            if (info.sourceChannels != null) {
                if (hadFirst)
                    append(" / ")
                else
                    hadFirst = true
                append("${info.sourceChannels}ch")
            }
            info.bitrate?.let {
                if (hadFirst)
                    append(" / ")
                append("${it / 1000}kbps")
            }
        }
    }

    private suspend fun applyColorScheme(animate: Boolean = true, key: String = "") {
        @Suppress("NAME_SHADOWING") val animate = animate && isShown
        withContext(Dispatchers.Main) {
            p3xColorAnims.forEach { P3xAnim.cancel(it) }
            p3xColorAnims.clear()
        }
        // announce: colors for this cover are ready; then start together with the background fade
        P3xSync.colKey = key
        org.akanework.gramophone.logic.P3xPerf.mark("colors_ready", "animate=$animate")
        if (animate && !P3xOpt.on("opt_snap_colors") && P3xAnim.animatorsOn() &&
            P3xSync.bgKey != key
        ) {
            val t0 = android.os.SystemClock.uptimeMillis()
            while (P3xSync.bgKey != key &&
                android.os.SystemClock.uptimeMillis() - t0 < P3xSync.MAX_WAIT
            ) kotlinx.coroutines.delay(8L)
        }
        val ctx = wrappedContext ?: context

        val colorSurface = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorSurface,
            -1
        )

        val colorOnSurface = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorOnSurface,
            -1
        )

        val colorOnSurfaceVariant = MaterialColors.getColor(
            ctx,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            -1
        )

        val colorPrimary =
            MaterialColors.getColor(
                ctx,
                androidx.appcompat.R.attr.colorPrimary,
                -1
            )

        val colorSecondary =
            MaterialColors.getColor(
                ctx,
                com.google.android.material.R.attr.colorSecondary,
                -1
            )

        val colorSecondaryContainer =
            MaterialColors.getColor(
                ctx,
                com.google.android.material.R.attr.colorSecondaryContainer,
                -1
            )

        val colorOnSecondaryContainer =
            MaterialColors.getColor(
                ctx,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
                -1
            )

        val selectorBackground =
            AppCompatResources.getColorStateList(
                ctx,
                R.color.sl_check_button
            )

        val selectorFavBackground =
            AppCompatResources.getColorStateList(
                ctx,
                R.color.sl_fav_button
            )

        val backgroundProcessedColor = ColorUtils.getColor(
            colorSurface,
            ColorUtils.ColorType.COLOR_BACKGROUND_ELEVATED,
            ctx
        )

        val colorContrastFainted = ColorUtils.getColor(
            colorSecondaryContainer,
            ColorUtils.ColorType.COLOR_CONTRAST_FAINTED,
            ctx
        )

        val lyricsTextColor = androidx.core.graphics.ColorUtils.compositeColors(
            androidx.core.graphics.ColorUtils.setAlphaComponent(colorPrimary, 77),
            backgroundProcessedColor
        )

        val lyricsHighlightTlColor = androidx.core.graphics.ColorUtils.compositeColors(
            androidx.core.graphics.ColorUtils.setAlphaComponent(colorPrimary, 200),
            backgroundProcessedColor
        )

        if (animate && !P3xOpt.on("opt_snap_colors")) {

            val surfaceTransition = ValueAnimator.ofArgb(
                (background as ColorDrawable).color or -0x1000000,
                backgroundProcessedColor
            )

            val primaryTransition = ValueAnimator.ofArgb(
                p3xTitleBase,
                colorPrimary
            )
            val p3xFromSub = bottomSheetFullSubtitle.currentTextColor
            val p3xFromTitle = bottomSheetFullTitle.currentTextColor
            val p3xFromInfo = bottomSheetFullQualityDetails.currentTextColor
            val p3xFromPos = bottomSheetFullPosition.currentTextColor

            val secondaryContainerTransition = ValueAnimator.ofArgb(
                bottomSheetFullControllerButton.backgroundTintList!!.defaultColor,
                colorSecondaryContainer
            )

            val onSecondaryContainerTransition = ValueAnimator.ofArgb(
                bottomSheetFullControllerButton.iconTint.defaultColor,
                colorPrimary
            )

            val colorContrastFaintedTransition = ValueAnimator.ofArgb(
                bottomSheetFullSlider.trackInactiveTintList.defaultColor,
                colorContrastFainted
            )

            val colorOnSurfaceTransition = ValueAnimator.ofArgb(
                bottomSheetLyricButton.iconTint.defaultColor,
                colorOnSurface
            )

            val lyricTextColorTransition = ValueAnimator.ofArgb(
                bottomSheetFullLyricView.defaultTextColor,
                lyricsTextColor
            )

            val lyricHighlightTlColorTransition = ValueAnimator.ofArgb(
                bottomSheetFullLyricView.highlightTlTextColor,
                lyricsHighlightTlColor
            )

            val loopTransition = ValueAnimator.ofArgb(
                bottomSheetLoopButton.iconTint.getColorForState(
                    bottomSheetLoopButton.drawableState, Color.RED
                ),
                selectorBackground.getColorForState(
                    bottomSheetLoopButton.drawableState, Color.RED
                )
            )

            val shuffleTransition = ValueAnimator.ofArgb(
                bottomSheetShuffleButton.iconTint.getColorForState(
                    bottomSheetShuffleButton.drawableState, Color.RED
                ),
                selectorBackground.getColorForState(
                    bottomSheetShuffleButton.drawableState, Color.RED
                )
            )

            val favoriteTransition = ValueAnimator.ofArgb(
                bottomSheetFavoriteButton.iconTint.getColorForState(
                    bottomSheetFavoriteButton.drawableState, Color.RED
                ),
                selectorFavBackground.getColorForState(
                    bottomSheetFavoriteButton.drawableState, Color.RED
                )
            )

            surfaceTransition.apply {
                addUpdateListener { animation ->
                    setBackgroundColor(
                        animation.animatedValue as Int
                    )
                    
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            primaryTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    polish?.recolorGhostTitles(progressColor)
                    val subColor = androidx.core.graphics.ColorUtils.blendARGB(
                        p3xFromSub, colorSecondary, animation.animatedFraction
                    )
                    bottomSheetFullSubtitle.setTextColor(subColor)
                    polish?.recolorGhostArtists(subColor)
                    val fr = animation.animatedFraction
                    if (!p3xLiked && p3xAnim?.isRunning != true)
                        bottomSheetFullTitle.setTextColor(
                            androidx.core.graphics.ColorUtils.blendARGB(p3xFromTitle, colorPrimary, fr)
                        )
                    val infoC = androidx.core.graphics.ColorUtils.blendARGB(
                        p3xFromInfo, colorOnSurfaceVariant, fr
                    )
                    bottomSheetFullQualityDetails.setTextColor(infoC)
                    TextViewCompat.setCompoundDrawableTintList(
                        bottomSheetFullQualityDetails, ColorStateList.valueOf(infoC)
                    )
                    val posC = androidx.core.graphics.ColorUtils.blendARGB(
                        p3xFromPos, colorOnSurfaceVariant, fr
                    )
                    bottomSheetFullPosition.setTextColor(posC)
                    bottomSheetFullDuration.setTextColor(posC)
                    val boosted = ColorStateList.valueOf(p3xBoost(progressColor))
                    bottomSheetFullSlider.thumbTintList = boosted
                    bottomSheetFullSlider.trackActiveTintList = boosted
                    bottomSheetFullSeekBar.progressTintList = boosted
                    bottomSheetFullSeekBar.thumbTintList = boosted
                    p3xAdd?.imageTintList = boosted
                    p3xMore?.imageTintList = boosted
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            secondaryContainerTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    bottomSheetFullControllerButton.backgroundTintList =
                        ColorStateList.valueOf(p3xBoost(progressColor))
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            onSecondaryContainerTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    p3xAccent = p3xBoost(progressColor)
                    val accList = ColorStateList.valueOf(p3xAccent)
                    bottomSheetFullControllerButton.iconTint = accList
                    bottomSheetPlaylistButton.iconTint = accList
                    bottomSheetLoopButton.iconTint = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(p3xAccent, androidx.core.graphics.ColorUtils.setAlphaComponent(p3xAccent, 110))
                    )
                    p3xHeart?.let { h ->
                        if (!p3xLiked && p3xAnim?.isRunning != true)
                            h.imageTintList = ColorStateList.valueOf(p3xAccent)
                    }
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            colorContrastFaintedTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    bottomSheetFullSlider.trackInactiveTintList =
                        ColorStateList.valueOf(p3xBoost(progressColor))
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            colorOnSurfaceTransition.apply {
                addUpdateListener { animation ->
                    val c = ColorStateList.valueOf(animation.animatedValue as Int)
                    bottomSheetTimerButton.iconTint = c
                    bottomSheetPlaybackSpeedButton.iconTint = c
                    bottomSheetLyricButton.iconTint = c
                    bottomSheetFullNextButton.iconTint = c
                    bottomSheetFullPreviousButton.iconTint = c
                    bottomSheetFullSlideUpButton.iconTint = c
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            lyricTextColorTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    // lyrics are always white: nothing to fade
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            lyricHighlightTlColorTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    // lyrics are always white: nothing to fade
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            loopTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    // the repeat tint follows the accent animator above
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            shuffleTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    bottomSheetShuffleButton.iconTint = ColorStateList.valueOf(progressColor)
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            favoriteTransition.apply {
                addUpdateListener { animation ->
                    val progressColor = animation.animatedValue as Int
                    bottomSheetFavoriteButton.iconTint = ColorStateList.valueOf(progressColor)
                }
                duration = BACKGROUND_COLOR_TRANSITION_SEC
            }

            withContext(Dispatchers.Main) {
                p3xColorAnims.addAll(listOf(
                    surfaceTransition, primaryTransition, secondaryContainerTransition,
                    onSecondaryContainerTransition, colorContrastFaintedTransition,
                    colorOnSurfaceTransition, lyricTextColorTransition,
                    lyricHighlightTlColorTransition, loopTransition, shuffleTransition,
                    favoriteTransition
                ))
                surfaceTransition.p3xStart(P3X_COLOR_BASE)
                primaryTransition.p3xStart(P3X_COLOR_BASE)
                secondaryContainerTransition.p3xStart(P3X_COLOR_BASE)
                onSecondaryContainerTransition.p3xStart(P3X_COLOR_BASE)
                colorContrastFaintedTransition.p3xStart(P3X_COLOR_BASE)
                colorOnSurfaceTransition.p3xStart(P3X_COLOR_BASE)
                lyricTextColorTransition.p3xStart(P3X_COLOR_BASE)
                lyricHighlightTlColorTransition.p3xStart(P3X_COLOR_BASE)
                loopTransition.p3xStart(P3X_COLOR_BASE)
                shuffleTransition.p3xStart(P3X_COLOR_BASE)
                favoriteTransition.p3xStart(P3X_COLOR_BASE)

                // Note: Animator.addListener isn't thread-safe on all Android versions, ensure we
                // stay on the main thread to avoid crashes.
                surfaceTransition.awaitEnd()
                primaryTransition.awaitEnd()
                secondaryContainerTransition.awaitEnd()
                onSecondaryContainerTransition.awaitEnd()
                colorContrastFaintedTransition.awaitEnd()
                colorOnSurfaceTransition.awaitEnd()
                lyricTextColorTransition.awaitEnd()
                lyricHighlightTlColorTransition.awaitEnd()
                loopTransition.awaitEnd()
                shuffleTransition.awaitEnd()
                favoriteTransition.awaitEnd()
            }
        }

        currentJob = null
        postOnAnimation {
            org.akanework.gramophone.logic.P3xPerf.mark("colors_final_block")
            setBackgroundColor(backgroundProcessedColor)
            
            p3xTitleBase = colorPrimary
            polish?.recolorGhostTitles(colorPrimary)
            p3xAdd?.imageTintList = ColorStateList.valueOf(p3xBoost(colorPrimary))
            p3xMore?.imageTintList = ColorStateList.valueOf(p3xBoost(colorPrimary))
            bottomSheetFullTitle.setTextColor(
                if (p3xLiked) LikedSongs.PINK else colorPrimary
            )
            bottomSheetFullSubtitle.setTextColor(
                colorSecondary
            )
            polish?.recolorGhostArtists(colorSecondary)
            bottomSheetFullControllerButton.backgroundTintList =
                ColorStateList.valueOf(p3xBoost(colorSecondaryContainer))
            bottomSheetFullControllerButton.iconTint =
                ColorStateList.valueOf(p3xBoost(colorPrimary))

            bottomSheetFullSlider.thumbTintList =
                ColorStateList.valueOf(p3xBoost(colorPrimary))
            bottomSheetFullSlider.trackActiveTintList =
                ColorStateList.valueOf(p3xBoost(colorPrimary))
            bottomSheetFullSeekBar.progressTintList =
                ColorStateList.valueOf(p3xBoost(colorPrimary))
            bottomSheetFullSeekBar.thumbTintList =
                ColorStateList.valueOf(p3xBoost(colorPrimary))
            bottomSheetFullSlider.trackInactiveTintList =
                ColorStateList.valueOf(p3xBoost(colorContrastFainted))
            TextViewCompat.setCompoundDrawableTintList(
                bottomSheetFullQualityDetails,
                ColorStateList.valueOf(colorOnSurfaceVariant)
            )
            bottomSheetFullQualityDetails.setTextColor(
                colorOnSurfaceVariant
            )
            bottomSheetFullLyricView.updateTextColor(
                lyricsTextColor,
                colorPrimary,
                lyricsHighlightTlColor,
            )

            bottomSheetTimerButton.iconTint =
                ColorStateList.valueOf(colorOnSurface)
            bottomSheetPlaybackSpeedButton.iconTint =
                ColorStateList.valueOf(colorOnSurface)
            p3xAccent = p3xBoost(colorPrimary)
            p3xSettleHeart()
            bottomSheetPlaylistButton.iconTint =
                ColorStateList.valueOf(p3xAccent)
            bottomSheetShuffleButton.iconTint =
                selectorBackground
            bottomSheetLoopButton.iconTint = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(p3xAccent, androidx.core.graphics.ColorUtils.setAlphaComponent(p3xAccent, 110))
            )
            bottomSheetLyricButton.iconTint =
                ColorStateList.valueOf(colorOnSurface)
            bottomSheetFavoriteButton.iconTint =
                selectorFavBackground

            bottomSheetFullNextButton.iconTint =
                ColorStateList.valueOf(colorOnSurface)
            bottomSheetFullPreviousButton.iconTint =
                ColorStateList.valueOf(colorOnSurface)
            bottomSheetFullSlideUpButton.iconTint =
                ColorStateList.valueOf(colorOnSurface)

            bottomSheetFullPosition.setTextColor(
                colorOnSurfaceVariant
            )
            bottomSheetFullDuration.setTextColor(
                colorOnSurfaceVariant
            )
        }
    }

    private suspend fun ValueAnimator.awaitEnd() {
        if (!isStarted && !P3xAnim.isManualRunning(this))
            return
        val waiter = CompletableDeferred<Unit>()
        doOnEnd {
            waiter.complete(Unit)
        }
        if (!isStarted && !P3xAnim.isManualRunning(this))
            return
        waiter.await()
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int
    ) {
        p3xPendingUntil = 0L
        org.akanework.gramophone.logic.P3xPerf.mark("song_change", mediaItem?.mediaMetadata?.title?.toString() ?: "")
        org.akanework.gramophone.logic.P3xPerf.timedPhase("song_change", 1800L)
        org.akanework.gramophone.logic.P3xBoost.poke(context, 1800L)
        removeCallbacks(p3xPrefetchRun)
        postDelayed(p3xPrefetchRun, 500L)
        p3xSetLiked((mediaItem?.mediaMetadata?.userRating as? HeartRating)?.isHeart == true)
        p3xUpdatePlaylistLabel(mediaItem)
        // liking rewrites the item (same song, playlist changed): do not redo cover, colors and
        // title, that is what made the repeat button flicker
        val p3xKey = mediaItem?.let {
            it.mediaId + "|" + it.mediaMetadata.artworkUri + "|" + it.mediaMetadata.title +
                    "|" + it.mediaMetadata.artist
        }
        p3xShown = p3xKey
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
            p3xKey != null && p3xKey == p3xLastTransitionId) {
            return
        }
        p3xLastTransitionId = p3xKey
        val p3xNow = android.os.SystemClock.uptimeMillis()
        val p3xRapid = p3xNow - p3xLastChangeAt < 700L
        p3xLastChangeAt = p3xNow
        removeCallbacks(p3xColorRun)
        if (instance?.mediaItemCount != 0) {
            bottomSheetFullCover.dispose()
            bottomSheetFullCover.loadNoPlaceholder(mediaItem?.mediaMetadata?.artworkUri) {
                scale(Scale.FILL)
                error(R.drawable.ic_default_cover)
            }
            if (P3xOpt.on("opt_no_palette")) {
                // no cover analysis at all: keep the neutral theme colors
                if (viewModel.lastBitmapUri != null) {
                    viewModel.lastBitmapUri = null
                    removeColorScheme()
                }
            } else if (DynamicColors.isDynamicColorAvailable() &&
                prefs.getBooleanStrict("content_based_color", true)
            ) {
                // skipping fast: only the song you stop on gets its colors analysed
                // the swipe release already started this song's colors: no second pass
                val p3xDone = mediaItem?.let { it.mediaId + "|" + it.mediaMetadata.artworkUri } == p3xEarlyKey && p3xNow - p3xEarlyAt < 1500L
                p3xEarlyKey = null
                if (!p3xDone) {
                    if (p3xRapid) postDelayed(p3xColorRun, 160L) else addColorScheme()
                }
            }
            if (P3xOpt.on("opt_no_palette") || !(DynamicColors.isDynamicColorAvailable() &&
                    prefs.getBooleanStrict("content_based_color", true))
            ) {
                P3xSync.colKey = mediaItem?.mediaMetadata?.artworkUri?.toString() ?: ""
            }
            bottomSheetFullTitle.setTextAnimation(
                mediaItem?.mediaMetadata?.title ?: "",
                skipAnimation = firstTime
            )
            bottomSheetFullSubtitle.setTextAnimation(
                mediaItem?.mediaMetadata?.artist ?: context.getString(R.string.unknown_artist),
                skipAnimation = firstTime
            )
            updateDuration()
            p3xWaveSchedule(mediaItem)
        } else {
            bottomSheetFullCover.dispose()
        }
    }

    /** Real waveform: only for the Waveform style, and late on purpose (see P3xWaveform). */
    private fun p3xWaveSchedule(item: MediaItem?) {
        p3xSeek?.setWave(null)
        P3xWaveform.cancel()
        if (item == null || p3xSeekStyle() != 4 || P3xOpt.on("opt_no_wave")) return
        val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri ?: return
        val id = item.mediaId
        // decoding starts right away (small delay for the song change animation); the real
        // waveform appears 5 s into the song, or as soon as it is ready if that is later
        P3xWaveform.request(context.applicationContext, id + "|" + uri, uri, 3000L) { w ->
            val show = Runnable {
                if (instance?.currentMediaItem?.mediaId == id) p3xSeek?.setWave(w)
            }
            val pos = instance?.currentPosition ?: 0L
            if (pos >= 5000L) show.run() else postDelayed(show, 5000L - pos)
            // fill the cache for the next song so its waveform is ready before it starts
            val c = instance
            if (c != null && c.hasNextMediaItem()) {
                val n = c.getMediaItemAt(c.nextMediaItemIndex)
                val nu = n.requestMetadata.mediaUri ?: n.localConfiguration?.uri
                if (nu != null) P3xWaveform.prefetch(
                    context.applicationContext, n.mediaId + "|" + nu, nu, 4000L
                )
            }
        }
    }

    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
        val isHeart = (mediaMetadata.userRating as? HeartRating)?.isHeart == true
        p3xSetLiked(isHeart)
        if (bottomSheetFavoriteButton.isChecked != isHeart) {
            bottomSheetFavoriteButton.removeOnCheckedChangeListener(this)
            bottomSheetFavoriteButton.isChecked =
                (mediaMetadata.userRating as? HeartRating)?.isHeart == true
        }
        bottomSheetFavoriteButton.addOnCheckedChangeListener(this) // see onCheckedChanged
        instance?.currentMediaItem?.let {
            val now = instance?.currentMediaItem?.mediaId
            val key = it.mediaId + "|" + it.mediaMetadata.artworkUri + "|" +
                    it.mediaMetadata.title + "|" + it.mediaMetadata.artist
            if (p3xShown?.startsWith("$now|") == true && p3xShown != key)
                onMediaItemTransition(it, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        }
    }

    private var p3xShown: String? = null

    private fun updateDuration() {
        val duration = instance?.contentDuration?.let { if (it == C.TIME_UNSET) null else it }
            ?: instance?.currentMediaItem?.mediaMetadata?.durationMs
        p3xSeek?.mark = org.akanework.gramophone.logic.P3xResume.mark(
            instance?.currentMediaItem?.mediaId, duration ?: 0L
        )
        if (duration != null && duration.toInt() != bottomSheetFullSeekBar.max) {
            bottomSheetFullDuration.setTextAnimation(
                CalculationUtils.convertDurationToTimeStamp(duration)
            )
            val position =
                CalculationUtils.convertDurationToTimeStamp(instance?.currentPosition ?: 0)
            if (!isUserTracking) {
                bottomSheetFullSeekBar.max = duration.toInt()
                bottomSheetFullSeekBar.progress = instance?.currentPosition?.toInt() ?: 0
                bottomSheetFullSlider.valueTo = duration.toFloat().coerceAtLeast(1f)
                bottomSheetFullSlider.value =
                    min(instance?.currentPosition?.toFloat() ?: 0f, bottomSheetFullSlider.valueTo)
                bottomSheetFullPosition.text = position
            }
            bottomSheetFullLyricView.updateLyricPositionFromPlaybackPos()
            polish?.updateLyricLine()
        }
    }

    /** Title color for [item]: bright pink when liked, normal theme color otherwise. */
    fun p3xTitleColorFor(item: MediaItem?): Int =
        if (LikedSongs.isLiked(item?.mediaId)) LikedSongs.PINK else p3xTitleBase

    /**
     * The moment a swipe is released and a song change is committed: the title color and the
     * accent switch to the incoming song at once, without waiting for the player.
     */
    private var p3xEarlyKey: String? = null
    private var p3xEarlyAt = 0L

    fun p3xEarlyChange(item: MediaItem) {
        try {
            val liked = LikedSongs.isLiked(item.mediaId)
            p3xLiked = liked
            bottomSheetFullTitle.setTextColor(p3xTitleColorFor(item))
            p3xHeart?.imageTintList = ColorStateList.valueOf(if (liked) LikedSongs.PINK else p3xAccent)
            if (!P3xOpt.on("opt_no_palette") && DynamicColors.isDynamicColorAvailable() &&
                prefs.getBooleanStrict("content_based_color", true)
            ) {
                p3xEarlyKey = item.mediaId + "|" + item.mediaMetadata.artworkUri
                p3xEarlyAt = android.os.SystemClock.uptimeMillis()
                addColorScheme(item)
            }
        } catch (_: Throwable) {
        }
    }

    private fun p3xToggleLike() {
        val song = instance?.currentMediaItem ?: return
        val entry = Entry.ofMediaItem(song) ?: return
        val now = !p3xLiked
        p3xLiked = now
        // the player reports the old rating until the favorites file is written, ignore that
        p3xPendingUntil = android.os.SystemClock.uptimeMillis() + 6000L
        p3xRenderLiked(true)
        activity.markIsFavoriteStatus(listOf(entry), now)
    }

    /** Applies the liked state reported by the player (song change / rating change). */
    private fun p3xSetLiked(liked: Boolean) {
        if (liked != p3xLiked && android.os.SystemClock.uptimeMillis() < p3xPendingUntil) return
        if (liked == p3xLiked) {
            if (p3xAnim?.isRunning == true) return
            val heartOk = p3xHeart == null || p3xHeart.imageTintList?.defaultColor ==
                (if (liked) LikedSongs.PINK else p3xAccent)
            val titleOk = bottomSheetFullTitle.currentTextColor ==
                (if (liked) LikedSongs.PINK else p3xTitleBase)
            if (heartOk && titleOk) return
        }
        p3xLiked = liked
        p3xRenderLiked(false)
    }

    /** Heart color from the latest accent, unless the like animation is still driving it. */
    private fun p3xSettleHeart() {
        if (p3xAnim?.isRunning == true) return
        p3xHeart?.imageTintList = ColorStateList.valueOf(if (p3xLiked) LikedSongs.PINK else p3xAccent)
    }

    private fun p3xRenderLiked(animate: Boolean) {
        val heart = p3xHeart
        val toHeart = if (p3xLiked) LikedSongs.PINK else p3xAccent
        val toTitle = if (p3xLiked) LikedSongs.PINK else p3xTitleBase
        p3xAnim?.cancel()
        p3xAnim = null
        if (!animate) {
            heart?.imageTintList = ColorStateList.valueOf(toHeart)
            bottomSheetFullTitle.setTextColor(toTitle)
            return
        }
        val fromHeart = heart?.imageTintList?.defaultColor ?: p3xAccent
        val fromTitle = bottomSheetFullTitle.currentTextColor
        val liked = p3xLiked
        val base = 320L
        val peak = 0.35f
        // ONE animator drives scale and both colors, so the pop, the tint and the buzz stay in step
        p3xAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = P3xAnim.ms(base)
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val f = it.animatedFraction
                val ce = android.view.animation.DecelerateInterpolator(1.4f).getInterpolation(f)
                heart?.imageTintList = ColorStateList.valueOf(
                    androidx.core.graphics.ColorUtils.blendARGB(
                        fromHeart, if (liked) LikedSongs.PINK else p3xAccent, ce
                    )
                )
                bottomSheetFullTitle.setTextColor(
                    androidx.core.graphics.ColorUtils.blendARGB(fromTitle, toTitle, ce)
                )
                val sc = if (liked) {
                    if (f < peak) {
                        val g = f / peak
                        1f + 0.35f * Math.sin(g * Math.PI / 2).toFloat()
                    } else {
                        val g = (f - peak) / (1f - peak)
                        1f + 0.35f * (1f - g) * (1f - g) * Math.cos(g * Math.PI).toFloat()
                    }
                } else {
                    1f - 0.2f * Math.sin(f * Math.PI).toFloat()
                }
                heart?.scaleX = sc
                heart?.scaleY = sc
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    heart?.scaleX = 1f
                    heart?.scaleY = 1f
                    heart?.imageTintList =
                        ColorStateList.valueOf(if (p3xLiked) LikedSongs.PINK else p3xAccent)
                }
            })
            p3xStart(base)
        }
        // the buzz lands exactly when the heart reaches its biggest size
        heart?.let { h ->
            h.p3xCancel()
            h.scaleX = 1f
            h.scaleY = 1f
            h.postDelayed({
                Haptics.heart(context, liked)
            }, if (liked) (P3xAnim.real(base) * peak).toLong() else 0L)
        }
    }

    override fun onCheckedChanged(button: MaterialButton?, isChecked: Boolean) {
        instance?.currentMediaItem?.let { song ->
            val entry = Entry.ofMediaItem(song)
            if (entry != null)
                activity.markIsFavoriteStatus(listOf(entry), isChecked)
        }
        bottomSheetFavoriteButton.removeOnCheckedChangeListener(this) // see onMediaMetadataChanged
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int
    ) {
        positionRunnable.run()
    }

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
        bottomSheetShuffleButton.isChecked = shuffleModeEnabled
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        when (repeatMode) {
            Player.REPEAT_MODE_ALL -> {
                bottomSheetLoopButton.isChecked = true
                p3xSetLoopIcon(R.drawable.ic_repeat)
            }

            Player.REPEAT_MODE_ONE -> {
                bottomSheetLoopButton.isChecked = true
                p3xSetLoopIcon(R.drawable.ic_repeat_one)
            }

            Player.REPEAT_MODE_OFF -> {
                bottomSheetLoopButton.isChecked = false
                p3xSetLoopIcon(R.drawable.ic_repeat)
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        onPlaybackStateChanged(instance?.playbackState ?: Player.STATE_IDLE)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (instance?.isPlaying == true) {
            if (bottomSheetFullControllerButton.getTag(R.id.play_next) as Int? != 1) {
                bottomSheetFullControllerButton.p3xSwapIcon(
                    AppCompatResources.getDrawable(
                        wrappedContext ?: context,
                        R.drawable.ic_pause_filled
                    ),
                    bottomSheetFullControllerButton.getTag(R.id.play_next) != null
                )
                bottomSheetFullControllerButton.setTag(R.id.play_next, 1)
            }
            if (!isUserTracking) {
                progressDrawable.animate = true
                p3xSeek?.playing = true
            }
            if (!runnableRunning) {
                runnableRunning = true
                handler.postDelayed(positionRunnable, P3xOpt.sliderInterval())
            }
            bottomSheetFullCover.startRotation()
        } else if (playbackState != Player.STATE_BUFFERING) {
            if (bottomSheetFullControllerButton.getTag(R.id.play_next) as Int? != 2) {
                bottomSheetFullControllerButton.p3xSwapIcon(
                    AppCompatResources.getDrawable(
                        wrappedContext ?: context,
                        R.drawable.ic_play_arrow_filled
                    ),
                    bottomSheetFullControllerButton.getTag(R.id.play_next) != null
                )
                bottomSheetFullControllerButton.setTag(R.id.play_next, 2)
                bottomSheetFullCover.stopRotation()
            }
            if (!isUserTracking) {
                progressDrawable.animate = false
                p3xSeek?.playing = false
            }
        }
    }

    // https://developer.android.com/media/implement/surfaces/pause-and-resume-media-playback-with-spacebar
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        //androidx.media3.common.util.Log.e("hi","$keyCode") TODO this method is no-op, but why?
        return when (keyCode) {
            KeyEvent.KEYCODE_SPACE -> {
                instance?.playOrPause(); true
            }

            KeyEvent.KEYCODE_DPAD_LEFT -> {
                instance?.seekToPrevious(); true
            }

            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                instance?.seekToNext(); true
            }

            else -> super.onKeyUp(keyCode, event)
        }
    }

    /** A fresh queue sheet for the swipe-up gesture (null when it cannot open right now). */
    fun p3xNewQueueSheet(): PlaylistQueueSheet? {
        if (instance == null || (instance?.mediaItemCount ?: 0) == 0) return null
        val cur = pqs
        if (cur != null && cur.isShowing) {
            // a warm sheet is reused when the queue did not change since it was prepared
            if (cur.p3xWarm && !cur.p3xOpened && cur.p3xSignature == cur.p3xComputeSignature()) return cur
            if (cur.p3xOpened) return null
            p3xDropWarm()
        }
        return p3xMakeQueueSheet()
    }

    private var p3xExpanded = false
    private val p3xWarmRunnable = Runnable { p3xWarmNow() }

    private fun p3xMakeQueueSheet(): PlaylistQueueSheet =
        PlaylistQueueSheet(wrappedContext ?: context, activity).also { q ->
            pqs = q
            q.setOnDismissListener {
                if (pqs === q) pqs = null
                removeCallbacks(p3xWarmRunnable)
                postDelayed(p3xWarmRunnable, 400L)
            }
        }

    /** Removes the queue sheet for good (used when the queue is emptied). */
    private fun p3xKillQueue() {
        val q = pqs ?: return
        pqs = null
        q.setOnDismissListener(null)
        removeCallbacks(p3xWarmRunnable)
        runCatching { q.p3xSilentDismiss() }
    }

    private fun p3xDropWarm() {
        val q = pqs ?: return
        if (q.p3xOpened) return
        pqs = null
        q.setOnDismissListener(null)
        try {
            q.p3xSilentDismiss()
        } catch (_: Throwable) {
        }
    }

    private var p3xWarmTries = 0

    private fun p3xWarmNow() {
        if (!org.akanework.gramophone.logic.P3xOpt.flag("p3x_queue_warm", false)) return
        if (pqs != null) return
        if (android.os.SystemClock.uptimeMillis() - p3xLastChangeAt < 1500L) {
            // building the queue sheet is heavy: wait until the songs stop changing
            postDelayed(p3xWarmRunnable, 800L)
            return
        }
        if (instance == null || instance?.mediaItemCount == 0) {
            // not ready yet (app just started): look again in a moment, a few times
            if (p3xWarmTries++ < 8) postDelayed(p3xWarmRunnable, 2500L)
            return
        }
        p3xWarmTries = 0
        p3xMakeQueueSheet().p3xWarmUp()
    }

    /** Called by the main sheet: the queue is prepared (invisible) only while the player is open. */
    /** While the blurred cover fills the screen the solid player color under it is not drawn. */
    var p3xCovered = false
        set(value) {
            field = value
            p3xApplyCover()
        }

    private fun p3xApplyCover() {
        val d = background ?: return
        val pic = findViewById<android.widget.ImageView>(R.id.bg_blur)?.drawable
        d.alpha = if (p3xCovered && pic != null) 0 else 255
    }

    override fun setBackgroundColor(color: Int) {
        super.setBackgroundColor(color)
        if (p3xCovered) p3xApplyCover()
    }

    fun p3xSetExpanded(e: Boolean) {
        if (p3xExpanded == e) return
        p3xExpanded = e
        org.akanework.gramophone.logic.P3xPerf.phase(if (e) "player_open" else "idle")
        removeCallbacks(p3xWarmRunnable)
        if (e) {
            // the queue sheet now stays prepared (invisible) for the whole session; it is only
            // rebuilt when the queue changed behind its back
            val q = pqs
            if (q != null && q.isShowing && q.p3xWarm && !q.p3xOpened &&
                q.p3xSignature != q.p3xComputeSignature()
            ) p3xDropWarm()
            if (pqs == null) postDelayed(p3xWarmRunnable, 100L)
        }
    }

    // the button stays "checked" after lyrics are closed with back, so ask the view itself
    fun p3xLyricsOpen(): Boolean = bottomSheetFullLyricView.visibility == VISIBLE

    /** Double tap on the cover: like / unlike. */
    fun p3xDoubleTapLike() {
        removeCallbacks(p3xCoverAction)
        p3xNoCoverUntil = android.os.SystemClock.uptimeMillis() + 700L
        if (instance?.currentMediaItem == null) return
        // double tap flips it: like when not liked, unlike when liked (different haptics)
        ViewCompat.performHapticFeedback(
            this,
            if (p3xLiked) HapticFeedbackConstantsCompat.LONG_PRESS else HapticFeedbackConstantsCompat.CONTEXT_CLICK
        )
        p3xToggleLike()
    }

    fun p3xOpenLyrics() {
        if (!p3xLyricsOpen()) bottomSheetLyricButton.callOnClick()
    }

    private fun p3xHit(v: View, ev: MotionEvent) = v.p3xUnder(ev)

    private val p3xScrub by lazy {
        org.akanework.gramophone.logic.P3xScrub(
            this,
            allowed = { ev ->
                !p3xLyricsOpen() && listOf<View>(
                    bottomSheetFullControllerButton, bottomSheetFullPreviousButton,
                    bottomSheetFullNextButton, bottomSheetFullSeekBar
                ).none { p3xHit(it, ev) }
            },
            position = {
                instance?.let { p -> p.currentPosition to p.duration }
            },
            preview = { pos, length ->
                isUserTracking = true
                bottomSheetFullSeekBar.max = length.toInt()
                bottomSheetFullSeekBar.progress = pos.toInt()
                bottomSheetFullPosition.text = CalculationUtils.convertDurationToTimeStamp(pos)
            },
            done = { pos ->
                if (pos != null) instance?.seekTo(pos)
                isUserTracking = false
            }
        )
    }

    private var p3xTapTime = 0L
    private var p3xTapSide = 0
    private var p3xTapX = 0f
    private var p3xTapY = 0f

    /** -1 left / 1 right of the title and artist text (their empty space), 0 anywhere else. */
    private fun p3xEmptySide(ev: MotionEvent): Int {
        val title: TextView = bottomSheetFullTitle
        val artist: TextView = bottomSheetFullSubtitle
        if (!title.isShown) return 0
        val d = resources.displayMetrics.density
        val at = IntArray(2)
        // one solid band from just above the title to just below the artist: no dead gaps
        artist.getLocationOnScreen(at)
        val bottom = at[1] + artist.height + 8 * d
        title.getLocationOnScreen(at)
        val top = at[1] - 8 * d
        if (ev.rawY < top || ev.rawY > bottom) return 0
        val t = if (ev.rawY <= at[1] + title.height) title else artist
        t.getLocationOnScreen(at)
        // both lines are centered; on the words themselves a tap still opens album / artist
        val w = t.paint.measureText(t.text.toString()).coerceAtMost(t.width.toFloat())
        val center = at[0] + t.width / 2f
        if (kotlin.math.abs(ev.rawX - center) <= w / 2 + 12 * d) return 0
        return if (ev.rawX < center) -1 else 1
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val cancel = {
            val now = android.os.SystemClock.uptimeMillis()
            val c = MotionEvent.obtain(now, now,
                MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
            super.dispatchTouchEvent(c)
            c.recycle()
        }
        if (p3xScrub.handle(ev, cancel)) return true
        // a generous target around the lyric line: 12dp extra on every side
        if (ev.actionMasked == MotionEvent.ACTION_UP && !p3xLyricsOpen()) {
            val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
            val line = findViewById<View>(R.id.p3x_lyric_line)
            if (line != null && ev.eventTime - ev.downTime < 400L &&
                kotlin.math.abs(ev.rawX - p3xTapX) < slop &&
                kotlin.math.abs(ev.rawY - p3xTapY) < slop &&
                line.p3xUnder(ev, 12 * resources.displayMetrics.density) &&
                p3xEmptySide(ev) == 0 && !bottomSheetFullTitle.p3xUnder(ev)
            ) {
                cancel()
                p3xOpenLyrics()
                return true
            }
        }
        val dtap = !p3xLyricsOpen() &&
                androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                    .getBoolean("p3x_dtap", true)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            p3xTapX = ev.rawX
            p3xTapY = ev.rawY
            if (dtap && p3xEmptySide(ev) != 0) {
                // nothing clickable may be under the finger: claim it, or the UP never arrives
                super.dispatchTouchEvent(ev)
                return true
            }
        } else if (ev.actionMasked == MotionEvent.ACTION_UP && dtap) {
            val slop = 2 * android.view.ViewConfiguration.get(context).scaledTouchSlop
            val side = if (kotlin.math.abs(ev.rawX - p3xTapX) < slop &&
                kotlin.math.abs(ev.rawY - p3xTapY) < slop) p3xEmptySide(ev) else 0
            if (side != 0) {
                if (side == p3xTapSide && ev.eventTime - p3xTapTime < 350L) {
                    instance?.let { p ->
                        val end = if (p.duration > 0) p.duration else Long.MAX_VALUE
                        val step = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
                            .getInt("p3x_dtap_sec", 10).coerceIn(2, 40) * 1000L
                        p.seekTo((p.currentPosition + side * step).coerceIn(0L, end))
                    }
                    performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                    p3xTapTime = 0L
                } else {
                    p3xTapSide = side
                    p3xTapTime = ev.eventTime
                }
                cancel() // empty space: never counts as a tap on the title or artist
                return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (polish?.handleTouch(ev) == true) return true
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val p = polish
        if (p != null) {
            if (p.handleTouch(event)) return true
            if (event.actionMasked == MotionEvent.ACTION_DOWN && p.isTracking) return true
        }
        return super.onTouchEvent(event)
    }

    private val positionRunnable = object : Runnable {
        override fun run() {
            updateDuration() // TODO: figure out which callback this can be put in.
            val position =
                CalculationUtils.convertDurationToTimeStamp(instance?.currentPosition ?: 0)
            if (!isUserTracking) {
                bottomSheetFullSeekBar.progress = instance?.currentPosition?.toInt() ?: 0
                bottomSheetFullSlider.value =
                    min(instance?.currentPosition?.toFloat() ?: 0f, bottomSheetFullSlider.valueTo)
                bottomSheetFullPosition.text = position
            }
            bottomSheetFullLyricView.updateLyricPositionFromPlaybackPos()
            polish?.updateLyricLine()
            if (instance?.isPlaying == true && runnableRunning) {
                handler.postDelayed(this, P3xOpt.sliderInterval())
            } else {
                runnableRunning = false
            }
        }
    }

    class MyViewModel : ViewModel() {
        var lastBitmapUri: Uri? = null
        var lastDynamicColorsOptions: DynamicColorsOptions? = null
    }

}

/** Color schemes already computed from covers, the computation is expensive on old phones. */
private object P3xColorCache {
    val map = android.util.LruCache<String, DynamicColorsOptions>(300)
}
