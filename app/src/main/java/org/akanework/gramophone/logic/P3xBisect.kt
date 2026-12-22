package org.akanework.gramophone.logic

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.akanework.gramophone.R
import org.akanework.gramophone.ui.MainActivity

/**
 * One tap test: opens the player, skips songs by itself (next, previous, next, previous) and
 * measures every frame, once with everything shown and then with one part of the player hidden
 * at a time. The part whose removal saves the most frame time is what makes switching slow.
 */
object P3xBisect {
    @Volatile
    var pending = false
    private var running = false
    private val h = Handler(Looper.getMainLooper())

    private class Variant(val label: String, val views: List<View>)

    private class Stat {
        val total = ArrayList<Float>()
        val gpu = ArrayList<Float>()
        val issue = ArrayList<Float>()
        var late = 0
        var steps = 0
        var stepMs = 0f
    }

    fun maybeStart(a: MainActivity) {
        if (!pending || running) return
        pending = false
        if (Build.VERSION.SDK_INT < 31) {
            Toast.makeText(a, "The song switch test needs Android 12 or newer", Toast.LENGTH_LONG).show()
            return
        }
        running = true
        tryStart(a, 0)
    }

    private fun tryStart(a: MainActivity, tries: Int) {
        val p = a.getPlayer()
        if (p == null || p.mediaItemCount == 0) {
            if (tries < 12) {
                h.postDelayed({ tryStart(a, tries + 1) }, 500L)
            } else {
                running = false
                Toast.makeText(a, "Song switch test: play a queue with at least 8 songs first", Toast.LENGTH_LONG).show()
            }
            return
        }
        if (p.mediaItemCount < 8) {
            running = false
            Toast.makeText(a, "Song switch test: the queue needs at least 8 songs", Toast.LENGTH_LONG).show()
            return
        }
        a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Toast.makeText(a, "Song switch test running, about a minute. Do not touch the screen", Toast.LENGTH_LONG).show()
        if (!p.isPlaying) p.play()
        a.playerBottomSheet.open()
        h.postDelayed({ if (Build.VERSION.SDK_INT >= 31) build(a) }, 1800L)
    }

    private fun name(v: View): String {
        val id = try {
            if (v.id != View.NO_ID) v.resources.getResourceEntryName(v.id) else null
        } catch (_: Throwable) {
            null
        }
        return (id ?: v.javaClass.simpleName) + " " + v.width + "x" + v.height
    }

    @RequiresApi(31)
    private fun build(a: MainActivity) {
        val full = a.playerBottomSheet.fullPlayer
        val area = full.width.toFloat() * full.height.toFloat()
        val vs = ArrayList<Variant>()
        vs.add(Variant("nothing hidden", emptyList()))
        val behind = listOf(R.id.container, R.id.main_bg_image, R.id.main_bg_fade_top, R.id.main_bg_fade_bottom)
            .mapNotNull { a.findViewById<View>(it) }
        if (behind.isNotEmpty()) vs.add(Variant("the library under the player", behind))
        val big = ArrayList<View>()
        for (i in 0 until full.childCount) {
            val c = full.getChildAt(i)
            if (c.visibility == View.VISIBLE && c.width.toFloat() * c.height >= area * 0.06f) big.add(c)
        }
        big.take(7).forEach { vs.add(Variant(name(it), listOf(it))) }
        big.filterIsInstance<ViewGroup>().take(2).forEach { g ->
            for (j in 0 until g.childCount) {
                val c = g.getChildAt(j)
                if (c.visibility == View.VISIBLE && c.width.toFloat() * c.height >= area * 0.06f) {
                    vs.add(Variant(name(g) + " > " + name(c), listOf(c)))
                }
            }
        }
        listOf(R.id.slider_squiggly, R.id.actionBar).forEach { id ->
            full.findViewById<View>(id)?.let { vs.add(Variant(name(it), listOf(it))) }
        }
        val list = ArrayList(vs.take(15))
        list.add(Variant("nothing hidden (again)", emptyList()))
        runVariant(a, list, 0, ArrayList())
    }

    @RequiresApi(31)
    private fun runVariant(a: MainActivity, vs: List<Variant>, idx: Int, out: ArrayList<Stat>) {
        if (idx >= vs.size) {
            finish(a, vs, out)
            return
        }
        val p = a.getPlayer()
        if (p == null) {
            finish(a, vs.take(out.size), out)
            return
        }
        val v = vs[idx]
        val saved = v.views.map { it.visibility }
        v.views.forEach { it.visibility = View.INVISIBLE }
        val stat = Stat()
        var lastIv = 0L
        val l = Window.OnFrameMetricsAvailableListener { _, fm, _ ->
            val iv = fm.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
            if (iv != lastIv) {
                // gap between frames while something animates = the fps really delivered
                val gap = (iv - lastIv) / 1e6f
                if (lastIv != 0L && gap < 45f) {
                    stat.steps++
                    stat.stepMs += gap
                }
                if (fm.getMetric(FrameMetrics.TOTAL_DURATION) >
                    fm.getMetric(FrameMetrics.DEADLINE)
                ) stat.late++
                lastIv = iv
                stat.total.add(fm.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6f)
                stat.gpu.add(fm.getMetric(FrameMetrics.GPU_DURATION) / 1e6f)
                stat.issue.add(fm.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) / 1e6f)
            }
        }
        var k = 0
        val step = object : Runnable {
            override fun run() {
                if (k == 0) a.window.addOnFrameMetricsAvailableListener(l, h)
                if (k >= 4) {
                    a.window.removeOnFrameMetricsAvailableListener(l)
                    v.views.forEachIndexed { i, x -> x.visibility = saved[i] }
                    out.add(stat)
                    h.postDelayed({ runVariant(a, vs, idx + 1, out) }, 700L)
                    return
                }
                if (k % 2 == 0) p.seekToNextMediaItem() else p.seekToPreviousMediaItem()
                k++
                h.postDelayed(this, 1400L)
            }
        }
        h.postDelayed(step, 600L)
    }

    private fun pct(l: List<Float>, q: Float): Float {
        if (l.isEmpty()) return 0f
        val s = l.sorted()
        return s[((s.size - 1) * q).toInt()]
    }

    private fun avg(l: List<Float>) = if (l.isEmpty()) 0f else l.sum() / l.size

    private fun finish(a: MainActivity, vs: List<Variant>, out: List<Stat>) {
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        running = false
        @Suppress("DEPRECATION")
        val hz = a.windowManager.defaultDisplay.refreshRate
        val budget = 1000f / hz
        val sb = StringBuilder()
        sb.append("SONG SWITCH TEST  ").append(hz.toInt()).append(" Hz, budget ")
            .append(String.format("%.1f", budget)).append(" ms\n")
        sb.append("4 switches per row, times in ms. less = the hidden part was costing that much\n\n")
        val base = if (out.size >= 2) (avg(out.first().total) + avg(out.last().total)) / 2f else avg(out.firstOrNull()?.total ?: emptyList())
        out.forEachIndexed { i, s ->
            val late = if (s.total.isEmpty()) 0 else (100 * s.late / s.total.size)
            val fps = if (s.stepMs > 0f) s.steps * 1000f / s.stepMs else 0f
            val av = avg(s.total)
            val d = av - base
            sb.append(vs[i].label).append('\n')
            sb.append("  frames ").append(s.total.size)
                .append("  avg ").append(String.format("%.1f", av))
                .append(" (").append(if (i == 0 || i == out.size - 1) "base" else String.format("%+.1f", d)).append(")")
                .append("  p90 ").append(String.format("%.1f", pct(s.total, 0.9f)))
                .append("  gpu ").append(String.format("%.1f", avg(s.gpu)))
                .append("  issue ").append(String.format("%.1f", avg(s.issue)))
                .append("  late ").append(late).append("%  FPS ").append(String.format("%.0f", fps)).append('\n')
        }
        val text = sb.toString()
        val tv = TextView(a).apply {
            this.text = text
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 11f
            setPadding(32, 24, 32, 24)
            setTextIsSelectable(true)
        }
        val sv = ScrollView(a).apply { addView(tv) }
        MaterialAlertDialogBuilder(a).setView(sv)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(android.R.string.copy) { _, _ ->
                val cm = a.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("song switch test", text))
            }
            .show()
    }
}
