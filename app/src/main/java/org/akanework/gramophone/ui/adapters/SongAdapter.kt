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

package org.akanework.gramophone.ui.adapters

import org.akanework.gramophone.logic.P3xToast

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.net.Uri
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.app.ShareCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.LikedSongs
import org.akanework.gramophone.logic.getBooleanStrict
import org.akanework.gramophone.logic.getFile
import org.akanework.gramophone.logic.gramophoneApplication
import org.akanework.gramophone.logic.requireMediaStoreId
import org.akanework.gramophone.logic.setMediaItemsSeamlessly
import org.akanework.gramophone.logic.ui.MyRecyclerView
import org.akanework.gramophone.ui.MediaControllerViewModel
import org.akanework.gramophone.ui.SongPickerActivity
import org.akanework.gramophone.ui.components.NowPlayingDrawable
import org.akanework.gramophone.ui.fragments.ArtistSubFragment
import org.akanework.gramophone.ui.fragments.DetailDialogFragment
import org.akanework.gramophone.ui.fragments.GeneralSubFragment
import org.akanework.gramophone.ui.fragments.SearchFragment
import uk.akane.libphonograph.items.addDate
import uk.akane.libphonograph.items.albumId
import uk.akane.libphonograph.items.artistId
import uk.akane.libphonograph.items.modifiedDate
import uk.akane.libphonograph.manipulator.ItemManipulator
import java.io.File
import java.util.GregorianCalendar

/**
 * [SongAdapter] is an adapter for displaying songs.
 */
class SongAdapter(
    val fragment: Fragment?,
    val queueTitle: Flow<String>?,
    songList: Flow<List<MediaItem>?> = (fragment?.requireContext() ?: fallbackContext!!)
        .gramophoneApplication.reader.songListFlow,
    helper: Sorter.NaturalOrderHelper<MediaItem>? = null,
    isSubFragment: Int? = null,
    allowDiffUtils: Boolean = false,
    rawOrderExposed: Sorter.Type? = if (isSubFragment == null) Sorter.Type.ByTitleAscending else null,
    val folder: Boolean = false,
    fallbackContext: AppCompatActivity? = null
) : BaseAdapter<MediaItem>
    (
    fragment,
    liveData = songList,
    sortHelper = MediaItemHelper,
    naturalOrderHelper = helper,
    initialSortType =
        (if (helper != null) Sorter.Type.NaturalOrder else (if (folder) Sorter.Type
            .ByFilePathAscending else rawOrderExposed ?: Sorter.Type.ByTitleAscending)),
    canSort = true,
    pluralStr = R.plurals.songs,
    defaultLayoutType = LayoutType.COMPACT_LIST,
    isSubFragment = isSubFragment,
    rawOrderExposed = rawOrderExposed,
    allowDiffUtils = allowDiffUtils,
    hasMenu = isSubFragment != R.id.songs,
    fallbackContext = fallbackContext
), SharedPreferences.OnSharedPreferenceChangeListener,
    org.akanework.gramophone.logic.P3xRefreshable {

    init {
        lateInit()
    }

    fun getSongList() = list?.second ?: emptyList()

    fun getActivity() = mainActivity

    private var showFileNames = false
    private var idToPosMap: HashMap<String, List<Int?>>? = null
    private var currentMediaItem: String? = null
        set(value) {
            if (field != value) {
                val oldValue = field
                field = value
                if (idToPosMap != null) {
                    val oldPos = idToPosMap!![oldValue]
                    val newPos = idToPosMap!![value]
                    oldPos?.forEach {
                        it?.let {
                            notifyItemChanged(it, true)
                        }
                    }
                    newPos?.forEach {
                        it?.let {
                            notifyItemChanged(it, true)
                        }
                    }
                }
            }
        }
    private var currentIsPlaying: Boolean? = null
        set(value) {
            if (field != value) {
                field = value
                if (value != null && currentMediaItem != null) {
                    idToPosMap?.get(currentMediaItem)?.forEach {
                        it?.let {
                            notifyItemChanged(it, false)
                        }
                    }
                }
            }
        }

    init {
        if (fragment != null) {
            val mediaControllerViewModel: MediaControllerViewModel by fragment.activityViewModels()
            mediaControllerViewModel.addRecreationalPlayerListener(
                fragment.viewLifecycleOwner.lifecycle,
                object : Player.Listener {
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        currentMediaItem = mediaItem?.mediaId
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        currentIsPlaying =
                            playWhenReady &&
                                    mediaControllerViewModel.get()!!.playbackState != Player.STATE_ENDED
                                    && mediaControllerViewModel.get()!!.playbackState != Player.STATE_IDLE
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        currentIsPlaying =
                            mediaControllerViewModel.get()!!.playWhenReady
                                    && playbackState != Player.STATE_ENDED &&
                                    mediaControllerViewModel.get()!!.playbackState != Player.STATE_IDLE
                    }
                }
            ) {
                currentMediaItem = it.currentMediaItem?.mediaId
                currentIsPlaying =
                    it.playWhenReady && it.playbackState != Player.STATE_ENDED && it.playbackState != Player.STATE_IDLE
            }
        }
    }

    private val likedListener: () -> Unit = { onLikedChanged() }
    private var swipeCallback: SongSwipeCallback? = null
    private var swipeToast: P3xToast? = null

    private fun p3xToast(text: String) {
        swipeToast?.cancel()
        swipeToast = P3xToast.makeText(context, text, Toast.LENGTH_SHORT).also { it.show() }
    }

    /** Swipe left: like (or unlike when it already is liked). */
    private fun p3xSwipeLike(song: MediaItem) {
        val entry = uk.akane.libphonograph.manipulator.PlaylistSerializer.Entry.ofMediaItem(song)
            ?: return
        val nowLiked = !LikedSongs.isLiked(song.mediaId)
        LikedSongs.setLocal(song.mediaId, nowLiked)
        mainActivity.markIsFavoriteStatus(listOf(entry), nowLiked)
    }

    /** Swipe right: play next. Songs swiped one after another line up in swipe order. */
    private fun p3xSwipePlayNext(song: MediaItem) {
        val player = mainActivity.getPlayer() ?: return
        if (org.akanework.gramophone.logic.PendingNext.isPending(song.mediaId)) {
            // swiping the same song again cancels its play-next
            var i = player.mediaItemCount - 1
            while (i > player.currentMediaItemIndex) {
                val it = player.getMediaItemAt(i)
                if (it.mediaId == song.mediaId && it.mediaMetadata.extras?.getBoolean(P3X_SWIPE_KEY) == true)
                    player.removeMediaItem(i)
                i--
            }
            return
        }
        val extras = android.os.Bundle(song.mediaMetadata.extras ?: android.os.Bundle.EMPTY)
        extras.putBoolean(P3X_SWIPE_KEY, true)
        val marked = song.buildUpon().setMediaMetadata(
            song.mediaMetadata.buildUpon().setExtras(extras).build()
        ).build()
        if (player.mediaItemCount == 0) {
            player.setMediaItem(marked)
            player.prepare()
            player.play()
            p3xToast(context.getString(R.string.p3x_swipe_next))
            return
        }
        val current = player.currentMediaItemIndex
        var idx = current + 1
        while (idx < player.mediaItemCount &&
            player.getMediaItemAt(idx).mediaMetadata.extras?.getBoolean(P3X_SWIPE_KEY) == true
        ) idx++
        player.addMediaItem(idx, marked)
        val place = idx - current
        p3xToast(
            if (place <= 1) context.getString(R.string.p3x_swipe_next)
            else context.getString(R.string.p3x_swipe_next_n, place)
        )
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun onLikedChanged() {
        notifyItemRangeChanged(0, getSongList().size, "p3x_color") // pink titles, rows keep their scroll
        val st = sortType.value
        if (st == Sorter.Type.ByLikedDescending || st == Sorter.Type.ByLikedAscending)
            resortTrigger.value++
    }

    private val lyricsCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val lyricsPending = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    override fun hasLyrics(item: MediaItem): Boolean {
        lyricsCache[item.mediaId]?.let { return it }
        if (lyricsPending.add(item.mediaId)) {
            val f = item.getFile()
            val id = item.mediaId
            org.akanework.gramophone.logic.P3xLyricsProbe.executor.execute {
                val r = f != null && org.akanework.gramophone.logic.P3xLyricsProbe.has(f)
                lyricsCache[id] = r
                if (r) recyclerView?.post {
                    val idx = getSongList().indexOfFirst { it.mediaId == id }
                    if (idx >= 0) notifyItemChanged(idx)
                }
            }
        }
        return false
    }

    override fun titleColorOf(item: MediaItem): Int? =
        if (org.akanework.gramophone.logic.PendingNext.isPending(item.mediaId))
            org.akanework.gramophone.logic.PendingNext.BLUE
        else if (LikedSongs.isLiked(item.mediaId)) LikedSongs.PINK else null

    /** The title color [song] will have once the swipe action has run. */
    private fun p3xColorAfterSwipe(song: MediaItem, like: Boolean): Int? {
        val pending = org.akanework.gramophone.logic.PendingNext.isPending(song.mediaId)
        val liked = LikedSongs.isLiked(song.mediaId)
        val blue = org.akanework.gramophone.logic.PendingNext.BLUE
        return if (like) {
            if (pending) blue else if (!liked) LikedSongs.PINK else null
        } else if (pending) {
            if (liked) LikedSongs.PINK else null
        } else if (mainActivity.getPlayer()?.mediaItemCount == 0) {
            titleColorOf(song) // it starts playing right away, nothing is queued
        } else blue
    }

    private fun p3xSwipeTint(holder: ViewHolder, song: MediaItem, like: Boolean, f: Float) {
        val from = titleColorOf(song)
        val to = if (f > 0f) p3xColorAfterSwipe(song, like) else from
        holder.title.tag = if (f > 0f && from != to) org.akanework.gramophone.logic.P3xTint.KEEP else null
        if (f > 0f && from != to) {
            val def = holder.defaultTitleColors.defaultColor
            holder.title.setTextColor(
                androidx.core.graphics.ColorUtils.blendARGB(from ?: def, to ?: def, f)
            )
            holder.titleColored = true
        } else if (from != null) {
            holder.title.setTextColor(from)
            holder.titleColored = true
        } else if (holder.titleColored) {
            holder.title.setTextColor(holder.defaultTitleColors)
            holder.titleColored = false
        }
    }

    private val pendingListener: (Set<String>) -> Unit = { changed ->
        getSongList().forEachIndexed { i, s ->
            if (changed.contains(s.mediaId)) notifyItemChanged(i, "p3x_color")
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: MyRecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        LikedSongs.addListener(likedListener)
        p3xDrag = org.akanework.gramophone.logic.P3xDragSelect(recyclerView, this) { getSongList() }
            .also { recyclerView.addOnItemTouchListener(it) }
        org.akanework.gramophone.logic.PendingNext.addListener(pendingListener)
        swipeCallback = SongSwipeCallback(
            context,
            { getSongList().getOrNull(it) },
            { layoutType?.isGrid != true },
            ::p3xSwipeLike,
            ::p3xSwipePlayNext,
            { notifyItemChanged(it, true) },
            ::p3xSwipeTint
        ).also { it.attach(recyclerView) }
        if (folder) {
            prefs.registerOnSharedPreferenceChangeListener(this)
            showFileNames = prefs.getBooleanStrict("show_file_names", true)
        }
    }

    override fun onDetachedFromRecyclerView(recyclerView: MyRecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        LikedSongs.removeListener(likedListener)
        p3xDrag?.let { recyclerView.removeOnItemTouchListener(it) }
        p3xDrag = null
        org.akanework.gramophone.logic.PendingNext.removeListener(pendingListener)
        swipeCallback?.detach(recyclerView)
        swipeCallback = null
        if (folder)
            prefs.unregisterOnSharedPreferenceChangeListener(this)
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        if ((key == null || key == "show_file_names") && folder) {
            showFileNames = this.prefs.getBooleanStrict("show_file_names", true)
            notifyDataSetChanged()
        }
    }

    fun getPlayingSong(): Int? {
        return if (currentMediaItem != null) {
            idToPosMap?.get(currentMediaItem)?.firstOrNull()
        } else null
    }

    override fun onListUpdated() {
        // TODO run this method on a different thread / in advance
        idToPosMap = hashMapOf()
        list!!.second.forEachIndexed { i, item ->
            idToPosMap!![item.mediaId] = (idToPosMap!![item.mediaId] ?: emptyList()).plus(listOf(i))
        }
    }

    override fun virtualTitleOf(item: MediaItem): String {
        return "null"
    }

    override fun titleOf(item: MediaItem): String? {
        return if (showFileNames) item.getFile()?.name else super.titleOf(item)
    }

    override fun onClick(item: MediaItem, position: Int) {
        if (isSubFragment == R.id.songs) {
            (context as SongPickerActivity).onSelected(item)
            return
        }
        val mediaController = mainActivity.getPlayer()
        val title = runBlocking { queueTitle!!.first() }
        mediaController?.apply {
            val songList = getSongList()
            // If the currently playing song is also the clicked song, then we continue playing the
            // song and open full player, but we still replace the list. This is intended to copy
            // UX of Chinese players that open full player when clicking song, and we don't want
            // this UX to break if list is different for some reason.
            val currentItem = currentMediaItem
            setMediaItemsSeamlessly(songList, position, title)
            prepare()
            play()
            if (currentItem?.mediaId == songList[position].mediaId && fragment !is SearchFragment) {
                mainActivity.playerBottomSheet.open()
            }
        }
    }

    override fun onMenu(item: MediaItem, popupMenu: PopupMenu) {
        p3xSongMenu(mainActivity, item, popupMenu)
    }

    // ------------------------------------------------------------ multi-select + row highlight

    private val p3xDensity = context.resources.displayMetrics.density

    override fun p3xRefresh() {
        val n = getItemCount()
        if (n > 0) notifyItemRangeChanged(0, n, "p3x_sel")
    }

    private fun p3xApplyDecor(holder: ViewHolder, position: Int) {
        val l = getSongList()
        if (position < 0 || position >= l.size) return
        val id = l[position].mediaId
        val playing = currentMediaItem != null && id == currentMediaItem
        val sel = org.akanework.gramophone.logic.P3xSelection.has(id)
        val bg = holder.itemView.background
        if (!playing && !sel) {
            if (bg is org.akanework.gramophone.logic.P3xRowDecor) {
                bg.animate = false
                holder.itemView.background = null
            }
            return
        }
        val d = (bg as? org.akanework.gramophone.logic.P3xRowDecor)
            ?: org.akanework.gramophone.logic.P3xRowDecor(p3xDensity).also {
                holder.itemView.background = it
            }
        d.playing = playing
        d.selected = sel
        if (playing) holder.nowPlaying.visibility = View.GONE // the row bars replace it
        d.animate = playing && currentIsPlaying == true
    }

    override fun onViewRecycled(holder: ViewHolder) {
        (holder.itemView.background as? org.akanework.gramophone.logic.P3xRowDecor)?.animate = false
        super.onViewRecycled(holder)
    }

    private var p3xDrag: org.akanework.gramophone.logic.P3xDragSelect? = null

    override fun onRowTap(item: MediaItem, position: Int): Boolean {
        if (org.akanework.gramophone.logic.P3xSelection.items.isEmpty()) return false
        org.akanework.gramophone.logic.P3xSelection.register(this)
        org.akanework.gramophone.logic.P3xSelection.toggle(item)
        return true
    }

    override fun onRowLongPress(item: MediaItem, position: Int): Boolean {
        org.akanework.gramophone.logic.P3xSelection.register(this)
        org.akanework.gramophone.logic.P3xSelection.toggle(item)
        org.akanework.gramophone.logic.P3xSelectionBar.ensure(mainActivity) { getSongList() }
        p3xDrag?.arm(position)
        return true
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty() || payloads.any { it != "p3x_sel" }) p3xBind(holder, position, payloads)
        p3xApplyDecor(holder, position)
    }

    private fun p3xBind(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == "p3x_color" }) {
            // only the color changed: touch nothing else so scrolling titles keep scrolling
            val tc = titleColorOf(getSongList()[position])
            if (tc != null) {
                holder.title.setTextColor(tc)
                holder.titleColored = true
            } else if (holder.titleColored) {
                holder.title.setTextColor(holder.defaultTitleColors)
                holder.titleColored = false
            }
            return
        }
        if (payloads.isNotEmpty()) {
            if (payloads.none { it is Boolean && it }) {
                holder.nowPlaying.drawable?.level = if (currentIsPlaying == true) 1 else 0
                return
            }
            if (currentMediaItem == null || getSongList()[position].mediaId != currentMediaItem) {
                (holder.nowPlaying.drawable as? NowPlayingDrawable?)?.level2Done = Runnable {
                    holder.nowPlaying.visibility = View.GONE
                    holder.nowPlaying.setImageDrawable(null)
                }
                holder.nowPlaying.drawable?.level = 2
                return
            }
        } else {
            super.onBindViewHolder(holder, position, payloads)
            if (currentMediaItem == null || getSongList()[position].mediaId != currentMediaItem)
                return
        }
        holder.nowPlaying.setImageDrawable(
            NowPlayingDrawable(context)
                .also { it.level = if (currentIsPlaying == true) 1 else 0 })
        holder.nowPlaying.visibility = View.VISIBLE
    }

    object MediaItemHelper : Sorter.Helper<MediaItem>(
        setOf(
            Sorter.Type.ByTitleDescending, Sorter.Type.ByTitleAscending,
            Sorter.Type.ByArtistDescending, Sorter.Type.ByArtistAscending,
            Sorter.Type.ByAlbumTitleDescending, Sorter.Type.ByAlbumTitleAscending,
            Sorter.Type.ByAlbumArtistDescending, Sorter.Type.ByAlbumArtistAscending,
            Sorter.Type.ByAlbumArtistYearDescending, Sorter.Type.ByAlbumArtistYearAscending,
            Sorter.Type.ByAlbumYearDescending, Sorter.Type.ByAlbumYearAscending,
            Sorter.Type.ByAddDateDescending, Sorter.Type.ByAddDateAscending,
            Sorter.Type.ByReleaseDateDescending, Sorter.Type.ByReleaseDateAscending,
            Sorter.Type.ByModifiedDateDescending, Sorter.Type.ByModifiedDateAscending,
            Sorter.Type.ByFilePathDescending, Sorter.Type.ByFilePathAscending,
            Sorter.Type.ByDiscAndTrack,
            Sorter.Type.ByLikedDescending, Sorter.Type.ByLikedAscending,
            Sorter.Type.Random
        )
    ) {
        override fun isLiked(item: MediaItem): Boolean {
            return LikedSongs.isLiked(item.mediaId)
        }

        override fun getId(item: MediaItem): String {
            return item.mediaId
        }

        override fun getFile(item: MediaItem): File {
            return item.getFile()!!
        }

        override fun getTitle(item: MediaItem): String {
            return item.mediaMetadata.title.toString()
        }

        override fun getArtist(item: MediaItem): String? {
            return item.mediaMetadata.artist?.toString()
        }

        override fun getAlbumTitle(item: MediaItem): String {
            return item.mediaMetadata.albumTitle?.toString() ?: ""
        }

        override fun getAlbumArtist(item: MediaItem): String {
            return item.mediaMetadata.albumArtist?.toString() ?: ""
        }

        override fun getAlbumYear(item: MediaItem): Int? {
            return item.mediaMetadata.releaseYear
        }

        override fun getCover(item: MediaItem): Uri? {
            return item.mediaMetadata.artworkUri
        }

        override fun getDiscAndTrack(item: MediaItem): Int {
            return (item.mediaMetadata.discNumber ?: 0) * 1000 + (item.mediaMetadata.trackNumber
                ?: 0)
        }

        override fun getAddDate(item: MediaItem): Long {
            return item.mediaMetadata.addDate ?: -1
        }

        override fun getReleaseDate(item: MediaItem): Long {
            if (item.mediaMetadata.releaseYear == null && item.mediaMetadata.releaseMonth == null
                && item.mediaMetadata.releaseDay == null
            ) {
                return GregorianCalendar(
                    item.mediaMetadata.recordingYear ?: 0,
                    (item.mediaMetadata.recordingMonth ?: 1) - 1,
                    item.mediaMetadata.recordingDay ?: 0, 0, 0, 0
                )
                    .timeInMillis
            }
            return GregorianCalendar(
                item.mediaMetadata.releaseYear ?: 0,
                (item.mediaMetadata.releaseMonth ?: 1) - 1,
                item.mediaMetadata.releaseDay ?: 0, 0, 0, 0
            )
                .timeInMillis
        }

        override fun getModifiedDate(item: MediaItem): Long {
            return item.mediaMetadata.modifiedDate ?: -1
        }
    }
}
private const val P3X_SWIPE_KEY = "p3x_swipe"
