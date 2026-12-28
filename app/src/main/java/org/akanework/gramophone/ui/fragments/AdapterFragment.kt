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

package org.akanework.gramophone.ui.fragments

import org.akanework.gramophone.logic.p3xAnimate
import org.akanework.gramophone.ui.MainActivity
import org.akanework.gramophone.logic.gramophoneApplication
import kotlinx.coroutines.flow.combine
import android.content.Context
import android.content.IntentSender
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import me.zhanghai.android.fastscroll.PopupTextProvider
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener
import org.akanework.gramophone.logic.ui.ItemHeightHelper
import org.akanework.gramophone.logic.ui.MyRecyclerView
import org.akanework.gramophone.ui.adapters.AlbumAdapter
import org.akanework.gramophone.ui.adapters.ArtistAdapter
import org.akanework.gramophone.ui.adapters.BaseAdapter
import org.akanework.gramophone.ui.adapters.DateAdapter
import org.akanework.gramophone.ui.adapters.DetailedFolderAdapter
import org.akanework.gramophone.ui.adapters.GenreAdapter
import org.akanework.gramophone.ui.adapters.PlaylistAdapter
import org.akanework.gramophone.ui.adapters.SongAdapter
import org.akanework.gramophone.ui.adapters.Sorter

/**
 * AdapterFragment:
 *   This fragment is the container for any list that contains
 * recyclerview in the program.
 *
 * @author nift4
 */
class AdapterFragment : BaseFragment(null) {
    override val allowImageBackground: Boolean
        get() = true

    companion object {
        private const val TAG = "AdapterFragment"
        // first visible row and its offset per tab, kept while the app lives
        private val p3xScroll = HashMap<String, Pair<Int, Int>>()
    }

    private lateinit var adapter: BaseInterface<*>
    private lateinit var recyclerView: MyRecyclerView
    private var pendingRequest: Bundle? = null
    private lateinit var intentSender: ActivityResultLauncher<IntentSenderRequest>

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (savedInstanceState?.containsKey("pendingRequest") == true) {
            pendingRequest = savedInstanceState.getBundle("pendingRequest")
        }
        val listView = inflater.inflate(R.layout.fragment_recyclerview, container, false)
        // wrapper so the library "N songs" row can stay pinned on top while scrolling
        val rootView = android.widget.FrameLayout(inflater.context).apply {
            tag = org.akanework.gramophone.ui.adapters.BaseDecorAdapter.STICKY_TAG
            addView(
                listView, android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        recyclerView = listView.findViewById(R.id.recyclerview)
        if (resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        ) {
            // room for the rail; the pinned header above keeps the full width
            (listView.layoutParams as android.widget.FrameLayout.LayoutParams).rightMargin =
                (56 * resources.displayMetrics.density).toInt()
        }
        recyclerView.setRecycledViewPool((requireParentFragment() as ViewPagerFragment).recycledViewPool)
        recyclerView.enableEdgeToEdgePaddingListener()
        adapter = createAdapter(savedInstanceState)
        recyclerView.adapter = adapter.concatAdapter
        p3xRestoreScroll()
        run {
            val d = resources.displayMetrics.density
            val spinner = android.widget.ProgressBar(requireContext()).apply {
                isIndeterminate = true
                alpha = 0f
                elevation = 6 * d
                setBackgroundResource(R.drawable.p3x_pull_bg)
                val pd = (6 * d).toInt()
                setPadding(pd, pd, pd, pd)
            }
            rootView.addView(spinner, android.widget.FrameLayout.LayoutParams(
                (40 * d).toInt(), (40 * d).toInt(), android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL))
            spinner.translationY = -60 * d
            var startY = 0f
            var pull = 0f
            var busy = false
            val trigger = 72 * d
            recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
                override fun onInterceptTouchEvent(rv: RecyclerView, e: android.view.MotionEvent): Boolean {
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> { startY = e.y; pull = 0f }
                        android.view.MotionEvent.ACTION_MOVE -> if (!busy && !rv.canScrollVertically(-1)) {
                            val dy = (e.y - startY) * 0.5f
                            if (dy > 0f) {
                                pull = dy.coerceAtMost(trigger * 1.4f)
                                spinner.alpha = (pull / trigger).coerceIn(0f, 1f)
                                spinner.translationY = -60 * d + pull
                                spinner.rotation = pull * 3f
                            }
                        } else if (!busy) pull = 0f
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                            if (!busy && pull >= trigger) {
                                busy = true
                                spinner.p3xAnimate().translationY(16 * d).alpha(1f).setDuration(150).start()
                                (activity as? MainActivity)?.updateLibrary(smartScanFirst = true, then = {
                                    spinner.p3xAnimate().alpha(0f).translationY(-60 * d).setDuration(250)
                                        .withEndAction { busy = false }.start()
                                })
                            } else if (!busy) {
                                spinner.p3xAnimate().alpha(0f).translationY(-60 * d).setDuration(200).start()
                            }
                            pull = 0f
                        }
                    }
                    return false
                }
            })
        }
        recyclerView.setItemViewCacheSize(16) // keep rows just scrolled past, no rebinding when scrolling back
        recyclerView.setAppBar((requireParentFragment() as ViewPagerFragment).appBarLayout)
        recyclerView.fastScroll(adapter, adapter.itemHeightHelper)
        (adapter as? RequestAdapter)?.let { it1 ->
            intentSender =
                registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
                    it1.onRequest(it.resultCode, pendingRequest.also { pendingRequest = null }
                        ?: throw IllegalStateException("pendingRequest null, why?"))
                }
        }
        val pl = adapter
        if (pl is PlaylistAdapter) {
            val d = resources.displayMetrics.density
            val plus = android.widget.ImageButton(inflater.context).apply {
                setImageResource(R.drawable.outline_add_24)
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
                val p = (30 * d).toInt()
                setPadding(p, p, p, p)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(0x33FFFFFF)
                    cornerRadius = 44 * d
                    setStroke((2 * d).toInt(), 0x99FFFFFF.toInt())
                }
                contentDescription = getString(R.string.create_playlist)
                tag = org.akanework.gramophone.logic.P3xTint.TILE
                visibility = View.GONE
                setOnClickListener { pl.p3xCreatePlaylist() }
            }
            rootView.addView(
                plus, android.widget.FrameLayout.LayoutParams(
                    (128 * d).toInt(), (128 * d).toInt(), android.view.Gravity.CENTER
                )
            )
            val upd = {
                plus.visibility =
                    if (pl.p3xNoOwn()) View.VISIBLE else View.GONE
            }
            pl.concatAdapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() = upd()
                override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = upd()
                override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = upd()
            })
            upd()
        }
        return rootView
    }

    private fun p3xScrollKey() = adapter.javaClass.name + "|" + arguments.toString()

    private fun p3xRestoreScroll() {
        val saved = p3xScroll[p3xScrollKey()] ?: return
        val lm = recyclerView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager ?: return
        val concat = adapter.concatAdapter
        fun go(): Boolean {
            if (concat.itemCount <= saved.first) return false
            lm.scrollToPositionWithOffset(saved.first, saved.second)
            return true
        }
        if (go()) return
        concat.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = check()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = check()
            private fun check() {
                if (go()) concat.unregisterAdapterDataObserver(this)
            }
        })
    }

    override fun onDestroyView() {
        try {
            val lm = recyclerView.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager
            if (lm != null) {
                val pos = lm.findFirstVisibleItemPosition()
                if (pos >= 0) p3xScroll[p3xScrollKey()] = Pair(pos, lm.findViewByPosition(pos)?.top ?: 0)
            }
        } catch (_: Throwable) {
        }
        adapter.onFullyDrawnListener = null
        super.onDestroyView()
    }

    fun onTabReselected() {
        adapter.onTabReselected()
    }

    fun startRequest(sender: IntentSender, data: Bundle) {
        pendingRequest = data
        intentSender.launch(IntentSenderRequest.Builder(sender).build())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (pendingRequest != null) {
            outState.putBundle("pendingRequest", pendingRequest)
        }
        if (adapter is DetailedFolderAdapter) {
            (adapter as DetailedFolderAdapter).onSaveInstanceState(outState)
        }
    }

    private fun createAdapter(savedInstanceState: Bundle?): BaseInterface<*> {
        val id = arguments?.getInt("ID", -1)
        val qTitle = getQueueTitle()
        return when (id) {
            R.id.songs -> SongAdapter(
                this, qTitle,
                songList = requireContext().gramophoneApplication.reader.songListFlow
                    .combine(org.akanework.gramophone.logic.P3xSearch.query) { list, q ->
                        if (list == null || q.isBlank()) list else {
                            val needle = q.trim().lowercase()
                            list.filter { m ->
                                (m.mediaMetadata.title?.toString() ?: "").lowercase().contains(needle) ||
                                (m.mediaMetadata.artist?.toString() ?: "").lowercase().contains(needle) ||
                                (m.mediaMetadata.albumTitle?.toString() ?: "").lowercase().contains(needle)
                            }
                        }
                    }
            )
            R.id.albums -> AlbumAdapter(this, qTitle)
            R.id.artists -> ArtistAdapter(this)
            R.id.genres -> GenreAdapter(this)
            R.id.dates -> DateAdapter(this)
            R.id.folders -> DetailedFolderAdapter(this, false, savedInstanceState)
            R.id.detailed_folders -> DetailedFolderAdapter(this, true, savedInstanceState)
            R.id.playlists -> PlaylistAdapter(this)
            -1, null -> throw IllegalArgumentException("unset ID value")
            else -> throw IllegalArgumentException("invalid ID value")
        }.apply {
            onFullyDrawnListener =
                { (requireParentFragment() as ViewPagerFragment).maybeReportFullyDrawn(id) }
        }
    }

    fun getQueueTitle(): Flow<String> {
        val stringId = when (arguments?.getInt("ID", -1)) {
            R.id.songs -> R.string.category_songs
            R.id.albums -> R.string.category_albums
            R.id.artists -> R.string.category_artists
            R.id.genres -> R.string.category_genres
            R.id.dates -> R.string.category_dates
            R.id.folders -> R.string.folders
            R.id.detailed_folders -> R.string.folders
            R.id.playlists -> R.string.category_playlists
            -1, null -> throw IllegalArgumentException("unset ID value")
            else -> throw IllegalArgumentException("invalid ID value")
        }
        return flowOf(requireContext().getString( stringId))
    }

    abstract class BaseInterface<T : RecyclerView.ViewHolder>
        : MyRecyclerView.Adapter<T>(), PopupTextProvider {
        abstract val concatAdapter: ConcatAdapter
        abstract val itemHeightHelper: ItemHeightHelper?
        var onFullyDrawnListener: (() -> Unit)? = null
        abstract fun onTabReselected()
        protected fun reportFullyDrawn() {
            onFullyDrawnListener?.invoke()
            onFullyDrawnListener = null
        }

        // for decor
        abstract val context: Context
        abstract val layoutInflater: LayoutInflater
        abstract val canChangeLayout: Boolean
        abstract val sortType: StateFlow<Sorter.Type>
        abstract val sortTypes: Set<Sorter.Type>
        abstract var layoutType: BaseAdapter.LayoutType?
        abstract fun sort(type: Sorter.Type)
        abstract val itemCountForDecor: Int
    }

    interface RequestAdapter {
        fun onRequest(resultCode: Int, data: Bundle)
    }
}
