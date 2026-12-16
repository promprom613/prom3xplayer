package org.akanework.gramophone.logic

// p3x-eq-v2
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.view.Gravity
import android.view.ViewGroup.LayoutParams
import android.widget.*
import org.akanework.gramophone.ui.MainActivity

/** Basic system effects on the player's audio session. */
object P3xEq {
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var session = 0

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

    private fun apply(c: Context) {
        val p = prefs(c)
        val on = p.getBoolean("on", false)
        runCatching {
            eq?.let { e ->
                for (i in 0 until e.numberOfBands)
                    e.setBandLevel(i.toShort(), p.getInt("b$i", 0).toShort())
                e.enabled = on
            }
        }
        runCatching {
            val v = p.getInt("bass", 0)
            bass?.setStrength(v.toShort()); bass?.enabled = on && v > 0
        }
        runCatching {
            val v = p.getInt("virt", 0)
            virt?.setStrength(v.toShort()); virt?.enabled = on && v > 0
        }
        runCatching {
            val v = p.getInt("loud", 0)
            loud?.setTargetGain(v); loud?.enabled = on && v > 0
        }
    }

    // dB at low, low-mid, mid, high-mid, high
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
        val dialog = Dialog(a, android.R.style.Theme_Black_NoTitleBar)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(16), dp(40), dp(16), dp(40))
        }
        fun text(s: String, size: Float, color: Int = Color.WHITE) = TextView(a).apply {
            text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER
        }
        box.addView(text("USE A PROPER EQUALIZER INSTEAD", 20f, 0xFFFF6B6B.toInt()))
        box.addView(text("This one is very basic. RootlessJamesDSP is recommended.", 15f))
        val e = eq
        if (e == null) {
            box.addView(text("Play a song first.", 15f))
        } else {
            box.addView(Switch(a).apply {
                text = "Enabled"; setTextColor(Color.WHITE)
                setPadding(0, dp(16), 0, dp(8))
                isChecked = p.getBoolean("on", false)
                setOnCheckedChangeListener { _, on -> p.edit().putBoolean("on", on).apply(); apply(a) }
            })
            fun slider(max: Int, value: Int, changed: (Int) -> Unit) = SeekBar(a).apply {
                this.max = max
                progress = value
                setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) { changed(v); apply(a) }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }
            val min = e.bandLevelRange[0].toInt()
            val max = e.bandLevelRange[1].toInt()
            val bars = ArrayList<SeekBar>()
            val row = LinearLayout(a)
            for (i in 0 until e.numberOfBands) {
                val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
                val db = text("", 13f)
                fun name(v: Int) { db.text = "${v / 100}" }
                val bar = slider(max - min, p.getInt("b$i", 0) - min) {
                    name(it + min); p.edit().putInt("b$i", it + min).apply()
                }
                name(p.getInt("b$i", 0))
                bar.rotation = 270f
                bars.add(bar)
                val holder = FrameLayout(a)
                holder.addView(bar, FrameLayout.LayoutParams(dp(220), dp(48), Gravity.CENTER))
                holder.clipChildren = false
                val hz = e.getCenterFreq(i.toShort()) / 1000
                col.addView(db)
                col.addView(holder, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(230)))
                col.addView(text(if (hz >= 1000) "${hz / 1000f}k" else "$hz", 12f, Color.GRAY))
                row.addView(col, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
            box.addView(row)
            val chips = LinearLayout(a).apply { setPadding(0, dp(12), 0, dp(12)) }
            for ((label, curve) in presets) {
                chips.addView(text(label, 14f).apply {
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    setOnClickListener {
                        val n = bars.size
                        for (i in 0 until n) {
                            val g = curve[if (n > 1) i * 4 / (n - 1) else 0] * 100
                            bars[i].progress = g.coerceIn(min, max) - min
                        }
                    }
                })
            }
            box.addView(HorizontalScrollView(a).apply { addView(chips) })
            fun extra(label: String, key: String, top: Int) {
                box.addView(text(label, 14f, Color.GRAY))
                box.addView(slider(top, p.getInt(key, 0)) { p.edit().putInt(key, it).apply() })
            }
            if (bass != null) extra("Bass boost", "bass", 1000)
            if (virt != null) extra("Surround (headphones)", "virt", 1000)
            if (loud != null) extra("Loudness (can distort)", "loud", 1000)
        }
        dialog.setContentView(ScrollView(a).apply {
            setBackgroundColor(Color.BLACK); isFillViewport = true; addView(box)
        })
        dialog.show()
    }
}
