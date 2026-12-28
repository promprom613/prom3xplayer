package org.akanework.gramophone.ui.components

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry

/**
 * A "dialog" that lives inside the activity window instead of in a window of its own:
 * same frame, same touch stream, no hidden window. Offers the small part of the Dialog API the
 * queue sheet used (content, show/dismiss, lifecycle, dismiss listener) plus a scrim and back.
 */
open class P3xOverlay(val context: Context, private val host: ComponentActivity) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    private class Root(c: Context, val owner: P3xOverlay) : FrameLayout(c) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean = owner.dispatchTouchEvent(ev)
        fun superDispatch(ev: MotionEvent): Boolean = super.dispatchTouchEvent(ev)
    }

    private val root = Root(context, this)

    /** full-screen black view behind the sheet; its alpha is the dim */
    val scrimView = View(context).apply {
        setBackgroundColor(Color.BLACK)
        alpha = 0f
        setOnClickListener { onScrimTap() }
    }

    /** root view of the inflated content */
    var sheetView: View? = null
        private set

    var isShowing = false
        private set

    private var dismissListener: (() -> Unit)? = null
    private val backCb = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            onBackRequested()
        }
    }

    init {
        root.addView(
            scrimView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        // the queue belongs to the player screen: it keeps the player's own colors
        if (this is PlaylistQueueSheet) root.tag = org.akanework.gramophone.logic.P3xTint.SKIP
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun setContentView(layoutRes: Int) {
        val v = LayoutInflater.from(context).inflate(layoutRes, root, false)
        root.addView(
            v,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        sheetView = v
    }

    fun <T : View> findViewById(id: Int): T? = root.findViewById(id)

    fun setOnDismissListener(l: (() -> Unit)?) {
        dismissListener = l
    }

    fun setBackEnabled(e: Boolean) {
        backCb.isEnabled = e
    }

    open fun show() {
        if (isShowing) return
        val decor = host.window.decorView as ViewGroup
        decor.addView(
            root,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        isShowing = true
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        host.onBackPressedDispatcher.addCallback(this, backCb)
        host.lifecycle.addObserver(hostObserver)
    }

    private val hostObserver = object : androidx.lifecycle.DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) = dismiss()
    }

    open fun dismiss() {
        if (!isShowing) return
        host.lifecycle.removeObserver(hostObserver)
        isShowing = false
        backCb.isEnabled = false
        backCb.remove()
        (root.parent as? ViewGroup)?.removeView(root)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        dismissListener?.invoke()
    }

    open fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) root.requestUnbufferedDispatch(ev)
        return root.superDispatch(ev)
    }

    open fun onScrimTap() {}

    open fun onBackRequested() {}
}
