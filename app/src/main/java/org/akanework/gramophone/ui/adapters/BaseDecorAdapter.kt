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

import org.akanework.gramophone.logic.getFile
import android.content.Context
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.edit
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.ui.ItemHeightHelper
import org.akanework.gramophone.logic.ui.MyRecyclerView
import org.akanework.gramophone.logic.ui.QuickLinearSmoothScroller
import org.akanework.gramophone.logic.setMediaItemsWithTitle
import org.akanework.gramophone.ui.fragments.AdapterFragment
import org.akanework.gramophone.ui.getAdapterType

open class BaseDecorAdapter<T : AdapterFragment.BaseInterface<*>>(
    protected val adapter: T,
    private val pluralStr: Int
) : MyRecyclerView.Adapter<BaseDecorAdapter.ViewHolder>(), ItemHeightHelper {

    protected val context: Context = adapter.context
    private val dpHeight = context.resources.getDimensionPixelSize(R.dimen.decor_height)
    private var recyclerView: MyRecyclerView? = null
    private var prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
    private var hostPager: org.akanework.gramophone.ui.fragments.ViewPagerFragment? = null
    private var stickyPending = false
    private var stickyFailed = false
    private var sizeKey = 0
    private var sizeText = ""
    private var lastHasImage: Boolean? = null
    private var stickyView: View? = null
    private var stickyHolder: ViewHolder? = null
    private var railSortAction: ((View) -> Unit)? = null
    private val railTarget = object : org.akanework.gramophone.logic.P3xRailActions.Target {
        override fun sort(anchor: View) {
            if (adapter.sortType.value != Sorter.Type.None || adapter.canChangeLayout) railSortAction?.invoke(anchor)
        }

        override fun search() {
            val open = org.akanework.gramophone.logic.P3xSearch.openBar
            if (open != null) open() else
                (context as? org.akanework.gramophone.ui.MainActivity)?.startFragment(
                    org.akanework.gramophone.ui.fragments.SearchFragment()
                )
        }

        override fun more(anchor: View) {
            val pm = PopupMenu(context, anchor)
            pm.inflate(R.menu.home_menu)
            pm.menu.removeItem(R.id.search)
            org.akanework.gramophone.logic.P3xSkipSilence.addTo(context, pm.menu)
            pm.setOnMenuItemClickListener { item ->
                hostPager?.runMenuItem(item.itemId)
                true
            }
            pm.show()
        }
    }
    private var stickyFrame: FrameLayout? = null
    private var stickyScroll: RecyclerView.OnScrollListener? = null
    private var stickyLayout: View.OnLayoutChangeListener? = null
    var jumpUpPos: (() -> Int)? = null
    var jumpDownPos: (() -> Int)? = null
    var offsetPos: (() -> Int)? = null

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): ViewHolder {
        val view = adapter.layoutInflater.inflate(R.layout.general_decor, parent, false)
        hostPager = try {
            androidx.fragment.app.FragmentManager.findFragment<androidx.fragment.app.Fragment>(parent)
                .parentFragment as? org.akanework.gramophone.ui.fragments.ViewPagerFragment
        } catch (_: Exception) {
            null
        }
        if (hostPager != null) setupSticky(parent)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        bindDecor(holder)
        // the real row is only a spacer, the pinned copy is the visible bar
        holder.itemView.visibility =
            if (hostPager != null && !stickyFailed) View.INVISIBLE else View.VISIBLE
        // keep the pinned copy in sync with the real row
        stickyHolder?.let { if (it !== holder) bindDecor(it) }
    }

    // ------------------------------------------------ pinned copy of the row (library tabs only)

    private fun setupSticky(rvGroup: ViewGroup) {
        if (stickyView != null || stickyPending) return
        val rv = rvGroup as? RecyclerView ?: return
        stickyPending = true
        // not while the list is in the middle of its own layout pass
        rv.post {
            stickyPending = false
            if (recyclerView === rv && stickyView == null) createSticky(rv)
        }
    }

    private fun createSticky(rv: RecyclerView) {
        try {
            createStickyUnsafe(rv)
            if (stickyView == null) throw IllegalStateException("no sticky host")
        } catch (_: Throwable) {
            removeSticky()
            stickyFailed = true
            rv.findViewHolderForAdapterPosition(0)?.itemView?.visibility = View.VISIBLE
        }
    }

    private fun createStickyUnsafe(rv: RecyclerView) {
        val frame = rv.parent as? FrameLayout ?: return
        if (frame.tag != STICKY_TAG) return
        val v = android.view.LayoutInflater.from(rv.context)
            .inflate(R.layout.general_decor, frame, false)
        v.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dpHeight, Gravity.TOP
        )
        v.translationY = rv.paddingTop.toFloat()
        v.visibility = View.VISIBLE
        // Swallow stray touches so the list below does not scroll under the bar, but let the thin
        // right strip through: that is where the fast scroll handle lives.
        val strip = (12 * rv.resources.displayMetrics.density).toInt()
        v.setOnTouchListener { view, e -> e.x <= view.width - strip && e.y <= dpHeight }
        applyStickyLook(v, rv)
        val h = ViewHolder(v)
        frame.addView(v)
        stickyView = v
        stickyHolder = h
        stickyFrame = frame
        bindDecor(h)
        val sl = object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                ensureStickyText()
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                ensureStickyText()
            }
        }
        stickyScroll = sl
        rv.addOnScrollListener(sl)
        val ll = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateSticky() }
        stickyLayout = ll
        rv.addOnLayoutChangeListener(ll)
    }

    /**
     * Full-width bar. Over the library background picture it is a dark fade with a soft tail
     * (no hard edge), otherwise a plain surface colored bar.
     */
    private fun applyStickyLook(v: View, rv: RecyclerView) {
        val density = rv.resources.displayMetrics.density
        val bg = rv.rootView?.findViewById<android.widget.ImageView>(R.id.main_bg_image)
        val hasImage = bg != null && bg.visibility == View.VISIBLE && bg.drawable != null
        val extra = (20 * density).toInt()
        val base = if (hasImage) 0xFF000000.toInt() else
            MaterialColors.getColor(v, com.google.android.material.R.attr.colorSurface)
        v.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                androidx.core.graphics.ColorUtils.setAlphaComponent(base, 0xF2),
                androidx.core.graphics.ColorUtils.setAlphaComponent(base, 0xD9),
                androidx.core.graphics.ColorUtils.setAlphaComponent(base, 0x00)
            )
        )
        v.setPadding(rv.paddingLeft, 0, rv.paddingRight, extra)
        val lp = v.layoutParams
        if (lp != null && lp.height != dpHeight + extra) {
            lp.height = dpHeight + extra
            v.layoutParams = lp
        }
    }

    private fun updateSticky() {
        val rv = recyclerView ?: return
        val v = stickyView ?: return
        val hasImage = rv.rootView?.findViewById<android.widget.ImageView>(R.id.main_bg_image)
            ?.let { it.visibility == View.VISIBLE && it.drawable != null } == true
        if (hasImage != lastHasImage) {
            lastHasImage = hasImage
            applyStickyLook(v, rv)
        }
        ensureStickyText()
        if (v.visibility != View.VISIBLE) v.visibility = View.VISIBLE
        if (v.alpha != 1f) v.alpha = 1f
        val ty = rv.paddingTop.toFloat()
        if (v.translationY != ty) v.translationY = ty
    }

    /** The pinned bar must always show its text: rebind it if anything blanked or hid it. */
    private fun ensureStickyText() {
        val h = stickyHolder ?: return
        val c = h.counter
        if (c.text.isNullOrEmpty() || c.visibility != View.VISIBLE || c.alpha != 1f) {
            c.visibility = View.VISIBLE
            c.alpha = 1f
            bindDecor(h)
        }
    }

    private fun removeSticky() {
        val rv = recyclerView
        stickyScroll?.let { rv?.removeOnScrollListener(it) }
        stickyLayout?.let { rv?.removeOnLayoutChangeListener(it) }
        stickyScroll = null
        stickyLayout = null
        stickyView = null
        stickyHolder = null
        stickyFrame = null
    }

    private fun bindDecor(holder: ViewHolder) {
        val count = adapter.itemCountForDecor
        holder.playAll.visibility =
            if (adapter is SongAdapter && adapter.isSubFragment != R.id.songs ||
                adapter is AlbumAdapter) View.VISIBLE else View.GONE
        holder.shuffleAll.visibility =
            if (adapter is SongAdapter && adapter.isSubFragment != R.id.songs ||
                adapter is AlbumAdapter) View.VISIBLE else View.GONE
        val topLevel = hostPager != null
        if (topLevel) {
            // library header = one row: count | sort, search, menu
            holder.playAll.visibility = View.GONE
            holder.shuffleAll.visibility = View.GONE
        }
        // sort, search and menu live in the floating ActionRail now
        holder.search.visibility = View.GONE
        holder.more.visibility = View.GONE
        holder.search.setOnClickListener {
            val open = org.akanework.gramophone.logic.P3xSearch.openBar
            if (open != null) open() else
            (context as? org.akanework.gramophone.ui.MainActivity)?.startFragment(
                org.akanework.gramophone.ui.fragments.SearchFragment()
            )
        }
        holder.more.setOnClickListener { anchor ->
            val pm = PopupMenu(context, anchor)
            pm.inflate(R.menu.home_menu)
            pm.menu.removeItem(R.id.search)
            org.akanework.gramophone.logic.P3xSkipSilence.addTo(context, pm.menu)
            pm.setOnMenuItemClickListener { item ->
                hostPager?.runMenuItem(item.itemId)
                true
            }
            pm.show()
        }
        holder.counter.text = context.resources.getQuantityString(pluralStr, count, count)
        val totalMs = when (adapter) {
            is SongAdapter -> adapter.getSongList().sumOf { it.mediaMetadata.durationMs ?: 0L }
            is AlbumAdapter -> adapter.getAlbumList().sumOf { a ->
                a.songList.sumOf { it.mediaMetadata.durationMs ?: 0L }
            }
            else -> 0L
        }
        if (adapter is SongAdapter) {
            val songs = adapter.getSongList()
            // order independent, so sorting does not recompute; the old text stays until the new one is ready
            var idSum = 0
            for (sg in songs) idSum += sg.mediaId.hashCode()
            val key = songs.size * 31 + idSum
            if (key != sizeKey) {
                sizeKey = key
                Thread {
                    var total = 0L
                    for (s in songs) total += s.getFile()?.length() ?: 0L
                    val gb = total / 1073741824.0
                    val txt = if (gb >= 1.0) "%.1fGB".format(gb) else "%dMB".format(total / 1048576L)
                    holder.counter.post { if (sizeKey == key) { sizeText = txt; bindDecor(holder) } }
                }.start()
            }
        }
        if (totalMs >= 60_000L) {
            val h = totalMs / 3_600_000L
            val m = (totalMs / 60_000L) % 60
            holder.counter.text = holder.counter.text.toString() + " · " +
                    (if (h > 0) "%dh%02dmin".format(h, m) else "%dmin".format(m)) +
                    (if (sizeText.isNotEmpty()) " · $sizeText" else "")
        }
        if (adapter is SongAdapter) {
            holder.counter.setOnClickListener {
                goToPlayingSong()
            }
        }
        holder.sortButton.visibility =
            if (adapter.sortType.value != Sorter.Type.None || adapter.canChangeLayout) View.VISIBLE else View.GONE
        if (topLevel) {
            holder.sortButton.visibility = View.GONE
            val rv = recyclerView ?: (holder.itemView.parent as? RecyclerView)
            if (rv != null) {
                org.akanework.gramophone.logic.P3xRailActions.entries[this] =
                    org.akanework.gramophone.logic.P3xRailActions.Entry(rv, railTarget)
            }
        }
        val sortAction: (View) -> Unit = { view ->
            val popupMenu = PopupMenu(context, view)
            popupMenu.inflate(R.menu.sort_menu)
            val buttonMap = mapOf(
                Pair(R.id.natural, Sorter.Type.NaturalOrder),
                Pair(R.id.name, Sorter.Type.ByTitleAscending),
                Pair(R.id.liked, Sorter.Type.ByLikedDescending),
                Pair(R.id.random, Sorter.Type.Random),
                Pair(R.id.artist, Sorter.Type.ByArtistAscending),
                Pair(R.id.artist_year, Sorter.Type.ByArtistYearAscending),
                Pair(R.id.album, Sorter.Type.ByAlbumTitleAscending),
                Pair(R.id.album_artist, Sorter.Type.ByAlbumArtistAscending),
                Pair(R.id.album_artist_year, Sorter.Type.ByAlbumArtistYearAscending),
                Pair(R.id.album_year, Sorter.Type.ByAlbumYearDescending),
                Pair(R.id.size, Sorter.Type.BySizeDescending),
                Pair(R.id.add_date, Sorter.Type.ByAddDateDescending),
                Pair(R.id.release_date, Sorter.Type.ByReleaseDateDescending),
                Pair(R.id.mod_date, Sorter.Type.ByModifiedDateDescending),
                Pair(R.id.file_path, Sorter.Type.ByFilePathAscending)
            )
            val layoutMap = mapOf(
                Pair(R.id.list, BaseAdapter.LayoutType.LIST),
                Pair(R.id.compact_list, BaseAdapter.LayoutType.COMPACT_LIST),
                Pair(R.id.grid, BaseAdapter.LayoutType.GRID),
                Pair(R.id.compact_grid, BaseAdapter.LayoutType.COMPACT_GRID),
                Pair(R.id.p3x_tiny_list, BaseAdapter.LayoutType.TINY_LIST),
                Pair(R.id.p3x_text_list, BaseAdapter.LayoutType.TEXT_LIST),
                Pair(R.id.p3x_large_list, BaseAdapter.LayoutType.LARGE_LIST),
                Pair(R.id.p3x_mini_grid, BaseAdapter.LayoutType.MINI_GRID),
                Pair(R.id.p3x_wide_list, BaseAdapter.LayoutType.WIDE_LIST)
            )
            buttonMap.forEach {
                popupMenu.menu.findItem(it.key).isVisible = adapter.sortTypes.contains(it.value)
            }
            layoutMap.forEach {
                popupMenu.menu.findItem(it.key).isVisible = adapter.canChangeLayout
            }
            popupMenu.menu.findItem(R.id.display).isVisible = adapter.canChangeLayout

            val currentSort = adapter.sortType.value
            val activeEntry = buttonMap.entries.find { it.value == currentSort || Sorter.Type.inverse(it.value) == currentSort }

            if (activeEntry == null) {
                throw IllegalStateException("Invalid sortType ${adapter.sortType.value.name}")
            }

            popupMenu.menu.findItem(activeEntry.key).isChecked = true
            popupMenu.menu.findItem(R.id.p3x_reshuffle).isVisible = currentSort == Sorter.Type.Random

            if (adapter.canChangeLayout) {
                when (adapter.layoutType) {
                    in layoutMap.values -> {
                        popupMenu.menu.findItem(
                            layoutMap.entries
                                .first { it.value == adapter.layoutType }.key
                        ).isChecked = true
                    }

                    else -> throw IllegalStateException("Invalid layoutType ${adapter.layoutType?.name}")
                }
            }

            val reverseItem = popupMenu.menu.findItem(R.id.reverse_order)
            val inverse = Sorter.Type.inverse(adapter.sortType.value)
            if (inverse == null) {
                reverseItem.isVisible = false
            } else {
                reverseItem.isChecked = currentSort != activeEntry.value && currentSort != Sorter.Type.None
            }

            popupMenu.setOnMenuItemClickListener { menuItem ->
                when (menuItem.itemId) {
                    in buttonMap.keys -> {
                        if (!menuItem.isChecked) {
                            val baseType = buttonMap[menuItem.itemId]!!
                            val reverse = prefs.getBoolean("S" + getAdapterType(adapter) +
                                    "_reverse_" + baseType, false)
                            val targetType = if (!reverse) baseType else
                                Sorter.Type.inverse(baseType) ?: baseType
                            reverseItem.isChecked = reverse
                            if (baseType == Sorter.Type.Random)
                                (adapter as? BaseAdapter<*>)?.p3xNewSeed()
                            adapter.sort(targetType)
                            menuItem.isChecked = true
                            prefs.edit {
                                putString(
                                    "S" + getAdapterType(adapter).toString(),
                                    targetType.toString()
                                )
                            }
                        }
                        true
                    }

                    in layoutMap.keys -> {
                        if (!menuItem.isChecked) {
                            adapter.layoutType = layoutMap[menuItem.itemId]!!
                            menuItem.isChecked = true
                            prefs.edit {
                                putString(
                                    "L" + getAdapterType(adapter).toString(),
                                    layoutMap[menuItem.itemId].toString()
                                )
                            }
                        }
                        true
                    }

                    R.id.p3x_reshuffle -> {
                        (adapter as? BaseAdapter<*>)?.let {
                            it.p3xNewSeed()
                            it.p3xReshuffle()
                        }
                        true
                    }

                    R.id.reverse_order -> {
                        menuItem.isChecked = !menuItem.isChecked
                        val activeId = buttonMap.entries.first {
                            it.value == adapter.sortType.value || Sorter.Type.inverse(it.value) == adapter.sortType.value 
                        }.key
                        val baseType = buttonMap[activeId]!!
                        val targetType = if (menuItem.isChecked) Sorter.Type.inverse(baseType) ?: baseType else baseType
                        adapter.sort(targetType)
                        prefs.edit {
                            putBoolean("S" + getAdapterType(adapter) + "_reverse_" + baseType,
                                menuItem.isChecked)
                            putString(
                                "S" + getAdapterType(adapter).toString(),
                                targetType.toString()
                            )
                        }
                        true
                    }

                    else -> onExtraMenuButtonPressed(menuItem)
                }
            }
            onSortButtonPressed(popupMenu)
            popupMenu.show()
        }
        railSortAction = sortAction
        holder.sortButton.setOnClickListener(sortAction)
        holder.playAll.setOnClickListener {
            if (adapter is SongAdapter) {
                val controller = adapter.getActivity().getPlayer()
                val songList = adapter.getSongList()
                controller?.apply {
                    setMediaItemsWithTitle(
                        songList,
                        title = runBlocking { adapter.queueTitle!!.first() },
                        shuffleEnabled = false,
                        repeatMode = REPEAT_MODE_OFF,
                    )
                    if (songList.isNotEmpty()) {
                        prepare()
                        play()
                    }
                }
            } else if (adapter is AlbumAdapter) {
                val list = adapter.getAlbumList()
                val controller = adapter.getActivity().getPlayer()
                controller?.apply {
                    list.takeIf { it.isNotEmpty() }?.also { albums ->
                        setMediaItemsWithTitle(
                            albums.flatMap { it.songList },
                            title = runBlocking { adapter.queueTitle.first() },
                            shuffleEnabled = false,
                            repeatMode = REPEAT_MODE_OFF,
                        )
                        prepare()
                        play()
                    } ?: setMediaItems(listOf())
                }
            }
        }
        holder.shuffleAll.setOnClickListener {
            ShortcutManagerCompat.reportShortcutUsed(context, "shuffle_all")
            if (adapter is SongAdapter) {
                val songList = adapter.getSongList()
                val controller = adapter.getActivity().getPlayer()
                controller?.apply {
                    setMediaItemsWithTitle(
                        songList,
                        title = runBlocking { adapter.queueTitle!!.first() },
                        shuffleEnabled = true,
                    )
                    if (songList.isNotEmpty()) {
                        prepare()
                        play()
                    }
                }
            } else if (adapter is AlbumAdapter) {
                val list = adapter.getAlbumList()
                val controller = adapter.getActivity().getPlayer()
                controller?.apply {
                    list.takeIf { it.isNotEmpty() }?.also { albums ->
                        setMediaItemsWithTitle(
                            albums.shuffled().flatMap { it.songList },
                            title = context.getString(R.string.shuffled,
                                    runBlocking { adapter.queueTitle.first() }),
                            shuffleEnabled = false,
                            repeatMode = REPEAT_MODE_OFF,
                        )
                        prepare()
                        play()
                    } ?: setMediaItems(listOf())
                }
            }
        }
        holder.jumpUp.visibility = if (jumpUpPos != null) View.VISIBLE else View.GONE
        holder.jumpUp.setOnClickListener {
            scrollToViewPosition(jumpUpPos!!())
        }
        holder.jumpDown.visibility = if (jumpDownPos != null) View.VISIBLE else View.GONE
        holder.jumpDown.setOnClickListener {
            scrollToViewPosition(jumpDownPos!!())
        }
    }

    fun goToPlayingSong() {
        if (adapter is SongAdapter) {
            adapter.getPlayingSong()?.let { scrollToViewPosition(
                (offsetPos?.invoke() ?: 0) + itemCount + it) }
        }
    }

    override fun onViewRecycled(holder: ViewHolder) {
        holder.sortButton.setOnClickListener(null)
        holder.search.setOnClickListener(null)
        holder.more.setOnClickListener(null)
        holder.playAll.setOnClickListener(null)
        holder.shuffleAll.setOnClickListener(null)
        holder.jumpUp.setOnClickListener(null)
        holder.jumpDown.setOnClickListener(null)
        super.onViewRecycled(holder)
    }

    override fun onAttachedToRecyclerView(recyclerView: MyRecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        this.recyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: MyRecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        org.akanework.gramophone.logic.P3xRailActions.entries.remove(this)
        this.recyclerView = null
    }

    private fun scrollToViewPosition(pos: Int) {
        val smoothScroller = object : QuickLinearSmoothScroller(context) {
            override fun calculateDtToFit(
                viewStart: Int,
                viewEnd: Int,
                boxStart: Int,
                boxEnd: Int,
                snapPreference: Int
            ): Int {
                return (super.calculateDtToFit(
                    viewStart,
                    viewEnd,
                    boxStart,
                    boxEnd,
                    snapPreference
                )) + (viewEnd - viewStart) / 2
            }

            override fun getVerticalSnapPreference(): Int {
                return SNAP_TO_START
            }
        }
        smoothScroller.targetPosition = pos
        recyclerView?.startSmoothScrollCompat(smoothScroller)
    }

    protected open fun onSortButtonPressed(popupMenu: PopupMenu) {}
    protected open fun onExtraMenuButtonPressed(menuItem: MenuItem): Boolean = false

    companion object {
        const val STICKY_TAG = "p3x_sticky_host"
    }

    override fun getItemCount(): Int = 1
    override fun getItemViewType(position: Int): Int = R.layout.general_decor

    class ViewHolder(
        view: View,
    ) : RecyclerView.ViewHolder(view) {
        val sortButton: MaterialButton = view.findViewById(R.id.sort)
        val createPlaylist: MaterialButton = view.findViewById(R.id.create_playlist)
        val playAll: MaterialButton = view.findViewById(R.id.play_all)
        val shuffleAll: MaterialButton = view.findViewById(R.id.shuffle_all)
        val search: MaterialButton = view.findViewById(R.id.decor_search)
        val more: MaterialButton = view.findViewById(R.id.decor_more)
        val jumpUp: MaterialButton = view.findViewById(R.id.jumpUp)
        val jumpDown: MaterialButton = view.findViewById(R.id.jumpDown)
        val counter: TextView = view.findViewById(R.id.song_counter)
    }

    fun updateSongCounter() {
        notifyItemChanged(0)
        stickyHolder?.let { bindDecor(it) }
    }

    override fun getItemHeightFromZeroTo(to: Int): Int {
        return if (to > 0) dpHeight else 0
    }
}
