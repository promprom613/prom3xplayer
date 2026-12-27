package org.akanework.gramophone.logic

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Listening totals (time only counts while the player is playing) and the resume positions
 * of long songs. Both are fed by the playback service.
 */
object P3xStats {
    private const val KEY = "json"
    private var data: JSONObject? = null
    private var dirty = false

    private fun prefs(c: Context) = c.getSharedPreferences("p3x_stats", 0)

    /** Main thread only. */
    fun read(c: Context): JSONObject = data ?: (try {
        JSONObject(prefs(c).getString(KEY, null) ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }).also {
        if (!it.has("since")) it.put("since", System.currentTimeMillis())
        data = it
    }

    fun day(time: Long): String = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(time))

    private fun child(o: JSONObject, k: String) =
        o.optJSONObject(k) ?: JSONObject().also { o.put(k, it) }

    private fun persist(c: Context) {
        if (!dirty) return
        dirty = false
        prefs(c).edit().putString(KEY, read(c).toString()).apply()
    }

    fun reset(c: Context) {
        data = null
        dirty = false
        prefs(c).edit().clear().apply()
    }

    fun watch(c: Context, player: Player) {
        val h = Handler(Looper.getMainLooper())
        var id: String? = null
        var title = ""
        var artist = ""
        var playing = false
        var mark = 0L
        var session = 0L
        var counted = false
        var saved = 0L

        // books the time since the last call to the song that was playing during it
        fun book() {
            val now = SystemClock.elapsedRealtime()
            val ms = if (playing) now - mark else 0L
            mark = now
            val key = id ?: return
            if (ms <= 0L) return
            session += ms
            val root = read(c)
            val song = child(child(root, "songs"), key)
            song.put("t", title).put("a", artist).put("ms", song.optLong("ms") + ms)
            if (!counted && session >= 30_000L) {
                counted = true
                song.put("p", song.optInt("p") + 1)
                val now2 = System.currentTimeMillis()
                val months = child(song, "m")
                val month = day(now2).take(6)
                months.put(month, months.optInt(month) + 1)
                song.put("l", now2)
            }
            val wall = System.currentTimeMillis()
            val days = child(root, "days")
            days.put(day(wall), days.optLong(day(wall)) + ms)
            val hours = child(root, "hours")
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY).toString()
            hours.put(hour, hours.optLong(hour) + ms)
            dirty = true
        }

        fun follow() {
            val item = player.currentMediaItem
            if (item?.mediaId != id) {
                id = item?.mediaId
                session = 0L
                counted = false
                id?.let { P3xResume.start(c, it) }
            }
            title = item?.mediaMetadata?.title?.toString().orEmpty()
            artist = item?.mediaMetadata?.artist?.toString().orEmpty()
            playing = player.isPlaying
        }

        fun remember() {
            val item = player.currentMediaItem ?: return
            val length = player.duration.takeIf { it > 0 } ?: item.mediaMetadata.durationMs ?: 0L
            P3xResume.remember(c, item.mediaId, player.currentPosition, length)
        }

        val tick = object : Runnable {
            override fun run() {
                book()
                if (player.isPlaying) {
                    remember()
                    if (SystemClock.elapsedRealtime() - saved > 30_000L) {
                        saved = SystemClock.elapsedRealtime()
                        persist(c)
                    }
                    h.postDelayed(this, 5000L)
                }
            }
        }

        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
            ) {
                // leaving a song: keep where it was left
                val old = oldPosition.mediaItem ?: return
                if (old.mediaId == newPosition.mediaItem?.mediaId) {
                    // the same song started over
                    if (newPosition.positionMs < 3_000L && oldPosition.positionMs > 20_000L)
                        P3xResume.start(c, old.mediaId)
                } else P3xResume.remember(
                    c, old.mediaId, oldPosition.positionMs, old.mediaMetadata.durationMs ?: 0L
                )
            }

            override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    book()
                    session = 0L
                    counted = false
                    item?.let { P3xResume.start(c, it.mediaId) }
                }
            }

            override fun onEvents(p: Player, events: Player.Events) {
                if (!events.containsAny(
                        Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_TIMELINE_CHANGED
                    )
                ) return
                book()
                val was = playing
                follow()
                if (was != playing) {
                    h.removeCallbacks(tick)
                    if (playing) h.postDelayed(tick, 5000L) else {
                        remember()
                        persist(c)
                    }
                }
            }
        })
        follow()
        mark = SystemClock.elapsedRealtime()
        if (playing) h.postDelayed(tick, 5000L)
    }
}
