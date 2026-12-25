package org.akanework.gramophone.logic

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.preference.PreferenceManager

/**
 * Real crossfade: a second small player takes over the last seconds of the ending song and fades
 * it out, while the main player already starts the next song and fades it in.
 */
class P3xCrossfade(
    private val context: Context,
    private val main: ExoPlayer,
) : Player.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    private var tail: ExoPlayer? = null
    private var preparedFor: String? = null
    private var fadeStart = 0L
    private var fadeLength = 0L
    private var ownSeek = false
    var switching = false
        private set

    private val tick = object : Runnable {
        override fun run() {
            val wait = step()
            if (main.playWhenReady) handler.postDelayed(this, wait)
        }
    }

    fun start() {
        main.addListener(this)
        handler.post(tick)
    }

    fun release() {
        handler.removeCallbacks(tick)
        stopFade()
    }

    private fun stopFade() {
        fadeStart = 0L
        preparedFor = null
        tail?.release()
        tail = null
        main.volume = 1f
    }

    private fun step(): Long {
        if (fadeStart != 0L) {
            val f = ((SystemClock.elapsedRealtime() - fadeStart).toFloat() / fadeLength).coerceIn(0f, 1f)
            // equal power curve, so the loudness does not dip in the middle
            main.volume = kotlin.math.sin(f * Math.PI / 2).toFloat()
            tail?.volume = kotlin.math.cos(f * Math.PI / 2).toFloat()
            if (f >= 1f) stopFade()
            return 40L
        }
        if (!prefs.getBoolean("p3x_xfade", false) || !main.isPlaying) return 500L
        val item = main.currentMediaItem ?: return 500L
        val length = main.duration
        val fade = prefs.getInt("p3x_xfade_ms", 3000).toLong()
        if (length == C.TIME_UNSET || length < fade * 4 || main.pauseAtEndOfMediaItems ||
            main.repeatMode == Player.REPEAT_MODE_ONE || !main.hasNextMediaItem()
        ) return 500L
        val speed = main.playbackParameters.speed
        val left = ((length - main.currentPosition) / speed).toLong()
        if (left > fade + 5000L) return 500L
        if (preparedFor != item.mediaId) {
            tail?.release()
            tail = ExoPlayer.Builder(context).build().also {
                it.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false
                )
                it.setMediaItem(item, (length - fade * speed).toLong().coerceAtLeast(0L))
                it.prepare()
            }
            preparedFor = item.mediaId
        }
        val t = tail ?: return 500L
        if (left > fade) return (left - fade).coerceIn(10L, 200L)
        if (t.playbackState != Player.STATE_READY) return 40L
        t.playbackParameters = main.playbackParameters
        if (abs(t.currentPosition - main.currentPosition) > 150L) t.seekTo(main.currentPosition)
        t.play()
        fadeStart = SystemClock.elapsedRealtime()
        fadeLength = left.coerceAtLeast(300L)
        main.volume = 0f
        ownSeek = true
        switching = true
        main.seekToNextMediaItem()
        ownSeek = false
        handler.post { switching = false }
        return 40L
    }

    private fun abs(v: Long) = kotlin.math.abs(v)

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        handler.removeCallbacks(tick)
        if (playWhenReady) handler.post(tick) else stopFade()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
    ) {
        // any jump by the user ends the fade
        if (!ownSeek && reason == Player.DISCONTINUITY_REASON_SEEK) stopFade()
    }
}
