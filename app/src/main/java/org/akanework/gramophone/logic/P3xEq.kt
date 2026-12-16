package org.akanework.gramophone.logic

import android.content.Context
import android.media.audiofx.Equalizer
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.akanework.gramophone.ui.MainActivity

/** Basic system equalizer on the player's audio session. */
object P3xEq {
    private var eq: Equalizer? = null
    private var session = 0

    private fun prefs(c: Context) = c.getSharedPreferences("p3x_eq", 0)

    fun attach(c: Context, id: Int) {
        if (id == 0 || (id == session && eq != null)) return
        eq?.release()
        session = id
        eq = runCatching { Equalizer(0, id) }.getOrNull()
        apply(c)
    }

    private fun apply(c: Context) {
        val e = eq ?: return
        val p = prefs(c)
        runCatching {
            for (i in 0 until e.numberOfBands)
                e.setBandLevel(i.toShort(), p.getInt("b$i", 0).toShort())
            e.enabled = p.getBoolean("on", false)
        }
    }

    fun show(a: MainActivity) {
        attach(a.applicationContext, a.getPlayer()?.audioSessionId ?: 0)
        val e = eq
        val p = prefs(a)
        val pad = (20 * a.resources.displayMetrics.density).toInt()
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
        }
        box.addView(TextView(a).apply {
            text = "USE A PROPER EQUALIZER INSTEAD.\nThis one is very basic. RootlessJamesDSP is recommended."
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, pad)
        })
        val bars = ArrayList<SeekBar>()
        var min = 0
        if (e == null) {
            box.addView(TextView(a).apply { text = "No equalizer available. Play a song and try again." })
        } else {
            box.addView(Switch(a).apply {
                text = "Enabled"
                isChecked = p.getBoolean("on", false)
                setOnCheckedChangeListener { _, on ->
                    p.edit().putBoolean("on", on).apply()
                    apply(a)
                }
            })
            min = e.bandLevelRange[0].toInt()
            val max = e.bandLevelRange[1].toInt()
            for (i in 0 until e.numberOfBands) {
                val hz = e.getCenterFreq(i.toShort()) / 1000
                val label = TextView(a)
                fun name(v: Int) {
                    val f = if (hz >= 1000) "${hz / 1000f} kHz" else "$hz Hz"
                    label.text = "$f   ${v / 100} dB"
                }
                name(p.getInt("b$i", 0))
                val bar = SeekBar(a)
                bar.max = max - min
                bar.progress = p.getInt("b$i", 0) - min
                bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, v: Int, user: Boolean) {
                        name(v + min)
                        p.edit().putInt("b$i", v + min).apply()
                        apply(a)
                    }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
                bars.add(bar)
                box.addView(label)
                box.addView(bar)
            }
        }
        val d = MaterialAlertDialogBuilder(a)
            .setTitle("Basic equalizer")
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton("Flat", null)
            .show()
        d.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
            for (b in bars) b.progress = -min
        }
    }
}
