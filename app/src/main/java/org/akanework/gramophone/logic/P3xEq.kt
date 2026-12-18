package org.akanework.gramophone.logic

// p3x-eq-v3
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.view.Gravity
import android.view.ViewGroup.LayoutParams
import android.widget.*
import org.akanework.gramophone.ui.MainActivity
import kotlin.math.ln

/** Basic system effects. 10 sliders are mapped onto the device's real bands (usually 5). */
object P3xEq {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var session = 0
    private val hz = intArrayOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)

    private fun prefs(c: Context) = c.getSharedPreferences("p3x_eq", 0)

    fun attach(c: Context, id: Int) {
        if (id == 0 || (id == session && eq != null)) return
        eq?.release(); bass?.release(); virt?.release(); loud?.release()
        session = id
        eq = runCatching { Equalizer(0, id) }.getOrNull()
        bass = runCatching { BassBoost(0, id) }.getOrNull()
        virt = runCatching { Virtualizer(0, id) }.getOrNull()
        loud = runCatching { LoudnessEnhancer(id) }.getOrNull()
        apply(c)
    }

    /** level (millibel) of the 10-slider curve at a frequency, interpolated on a log axis */
    private fun curveAt(p: android.content.SharedPreferences, f: Float): Int {
        val x = ln(f.coerceIn(hz[0].toFloat(), hz[9].toFloat()))
        for (i in 0 until 9) {
            val a = ln(hz[i].toFloat()); val b = ln(hz[i + 1].toFloat())
            if (x <= b) {
                val t = (x - a) / (b - a)
                return (p.getInt("u$i", 0) * (1 - t) + p.getInt("u${i + 1}", 0) * t).toInt()
            }
        }
        return p.getInt("u9", 0)
    }

    private fun apply(c: Context) {
        val p = prefs(c)
        val on = p.getBoolean("on", false)
        runCatching {
            eq?.let { e ->
                val lo = e.bandLevelRange[0].toInt(); val hi = e.bandLevelRange[1].toInt()
                for (i in 0 until e.numberOfBands)
                    e.setBandLevel(i.toShort(),
                        curveAt(p, e.getCenterFreq(i.toShort()) / 1000f).coerceIn(lo, hi).toShort())
                e.enabled = on
            }
        }
        runCatching { val v = p.getInt("bass", 0); bass?.setStrength(v.toShort()); bass?.enabled = on && v > 0 }
        runCatching { val v = p.getInt("virt", 0); virt?.setStrength(v.toShort()); virt?.enabled = on && v > 0 }
        runCatching { val v = p.getInt("loud", 0); loud?.setTargetGain(v); loud?.enabled = on && v > 0 }
    }

    private val presets = listOf(
        "Flat" to intArrayOf(0, 0, 0, 0, 0),
        "Bass" to intArrayOf(6, 4, 0, 0, 0),
        "Rock" to intArrayOf(4, 2, -1, 2, 4),
        "Vocal" to intArrayOf(-2, 0, 4, 3, 0),
        "Treble" to intArrayOf(0, 0, 0, 3, 6),
        "Night" to intArrayOf(-3, -1, 2, 2, -1)
    )

    fun show(a: MainActivity) {
        attach(a.applicationContext, a.getPlayer()?.audioSessionId ?: 0)
        val p = prefs(a)
        val d = a.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val dialog = Dialog(a, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.window?.setDimAmount(0.65f)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(16), dp(12), dp(16))
        }
        fun text(s: String, size: Float, color: Int = Color.WHITE) = TextView(a).apply {
            text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        }
        box.addView(text("This is a basic equalizer, so the result/difference isn't the best. RootlessJamesDSP is recommended.", 13f, 0xFFFF6B6B.toInt()))
        if (eq == null) {
            box.addView(text("Play a song first.", 15f).apply { setPadding(0, dp(24), 0, dp(24)) })
        } else {
            box.addView(Switch(a).apply {
                text = "Enabled"; setTextColor(Color.WHITE)
                setPadding(dp(8), dp(12), dp(8), dp(4))
                isChecked = p.getBoolean("on", false)
                setOnCheckedChangeListener { _, on -> p.edit().putBoolean("on", on).apply(); apply(a) }
            })
            fun slider(max: Int, value: Int, changed: (Int) -> Unit) = SeekBar(a).apply {
                this.max = max; progress = value
                setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) { changed(v); if (user) apply(a) }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) { apply(a) }
                })
            }
            val min = eq!!.bandLevelRange[0].toInt()
            val max = eq!!.bandLevelRange[1].toInt()
            val bars = ArrayList<SeekBar>()
            val row = LinearLayout(a)
            for (i in 0 until 10) {
                val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
                val db = text("", 10f)
                val bar = slider(max - min, p.getInt("u$i", 0).coerceIn(min, max) - min) {
                    db.text = "${(it + min) / 100}"; p.edit().putInt("u$i", it + min).apply()
                }
                db.text = "${p.getInt("u$i", 0) / 100}"
                bar.rotation = 270f
                bars.add(bar)
                val holder = FrameLayout(a).apply { clipChildren = false }
                holder.addView(bar, FrameLayout.LayoutParams(dp(190), dp(40), Gravity.CENTER))
                col.addView(db)
                col.addView(holder, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(190)))
                val f = hz[i]
                col.addView(text(if (f >= 1000) "${f / 1000}k" else "$f", 10f, Color.GRAY))
                row.addView(col, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
            box.addView(row)
            val chips = LinearLayout(a).apply { setPadding(0, dp(10), 0, dp(10)) }
            for ((label, curve) in presets) {
                chips.addView(text(label, 14f).apply {
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    setOnClickListener {
                        for (i in 0 until 10) {
                            val pos = i * 4f / 9f
                            val lo = pos.toInt().coerceAtMost(3); val t = pos - lo
                            val g = ((curve[lo] * (1 - t) + curve[lo + 1] * t) * 100).toInt()
                            bars[i].progress = g.coerceIn(min, max) - min
                        }
                        apply(a)
                    }
                })
            }
            box.addView(HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
            fun extra(label: String, key: String) {
                box.addView(text(label, 13f, Color.GRAY))
                box.addView(slider(1000, p.getInt(key, 0)) { p.edit().putInt(key, it).apply() })
            }
            if (bass != null) extra("Bass boost", "bass")
            if (virt != null) extra("Surround (headphones)", "virt")
            if (loud != null) extra("Loudness (can distort)", "loud")
        }
        val panel = ScrollView(a).apply {
            isClickable = true
            background = GradientDrawable().apply { setColor(0xF2000000.toInt()); cornerRadius = dp(24).toFloat() }
            clipToOutline = true
            addView(box)
        }
        val root = FrameLayout(a).apply { setOnClickListener { dialog.dismiss() } }
        root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply {
            setMargins(dp(14), dp(40), dp(14), dp(40))
        })
        dialog.setContentView(root)
        dialog.show()
    }
}
