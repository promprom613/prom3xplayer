package org.akanework.gramophone.logic

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Second page of History: totals, charts and top lists. */
object P3xStatsPage {
    private const val ACCENT = 0xFFFFFFFF.toInt()

    private class Bars(c: Context, val values: LongArray, val labels: List<String>) : View(c) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val step = width.toFloat() / values.size
            val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
            val base = height - 16 * d
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 10 * d
            values.forEachIndexed { i, v ->
                val x = step * i + step / 2
                val top = base - (base - 4 * d) * v / max
                paint.color = ACCENT
                if (v > 0) canvas.drawRoundRect(x - step * 0.32f, minOf(top, base - 2 * d),
                    x + step * 0.32f, base, 3 * d, 3 * d, paint)
                paint.color = Color.LTGRAY
                canvas.drawText(labels[i], x, height - 3 * d, paint)
            }
        }
    }

    private fun duration(ms: Long): String {
        val min = ms / 60_000
        return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
    }

    fun build(c: Context): View {
        val d = c.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(20))
        }
        fun line(s: String, size: Float = 14f, color: Int = Color.WHITE, top: Int = 3) =
            box.addView(TextView(c).apply {
                text = s; textSize = size; setTextColor(color)
                setPadding(0, dp(top), 0, dp(3))
            })
        fun header(s: String) = line(s, 13f, ACCENT, 18)

        fun fill() {
            box.removeAllViews()
            val root = P3xStats.read(c)
            val songs = root.optJSONObject("songs") ?: JSONObject()
            val days = root.optJSONObject("days") ?: JSONObject()
            val hours = root.optJSONObject("hours") ?: JSONObject()
            val list = songs.keys().asSequence().map { songs.getJSONObject(it) }.toList()
            val total = list.sumOf { it.optLong("ms") }
            line(duration(total), 30f, top = 8)
            line("listened since " + DateFormat.getDateInstance()
                .format(Date(root.optLong("since"))), 13f, Color.LTGRAY)
            line("${list.sumOf { it.optInt("p") }} plays  •  ${list.size} songs  •  " +
                    "${list.map { it.optString("a") }.distinct().size} artists")
            if (total == 0L) {
                line("Play something and come back.", color = Color.LTGRAY, top = 12)
                return
            }
            line("Today ${duration(days.optLong(P3xStats.day(System.currentTimeMillis())))}" +
                    "  •  daily average ${duration(total / days.length().coerceAtLeast(1))}")

            header("Last 7 days")
            val names = SimpleDateFormat("EEE", Locale.getDefault())
            val week = (6 downTo 0).map { back ->
                Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -back) }.timeInMillis
            }
            box.addView(Bars(c, LongArray(7) { days.optLong(P3xStats.day(week[it])) },
                week.map { names.format(Date(it)) }), LinearLayout.LayoutParams(-1, dp(110)))
            line(duration(week.sumOf { days.optLong(P3xStats.day(it)) }) + " this week", 13f, Color.LTGRAY)

            header("Time of day")
            box.addView(Bars(c, LongArray(24) { hours.optLong(it.toString()) },
                List(24) { if (it % 6 == 0) it.toString() else "" }),
                LinearLayout.LayoutParams(-1, dp(90)))

            header("Top songs")
            list.sortedByDescending { it.optLong("ms") }.take(10).forEachIndexed { i, s ->
                line("${i + 1}. ${s.optString("t")}")
                line("${s.optString("a")}  •  ${duration(s.optLong("ms"))}  •  ${s.optInt("p")} plays",
                    12f, Color.LTGRAY, 0)
            }
            header("Top artists")
            list.groupBy { it.optString("a").ifEmpty { "Unknown artist" } }
                .map { (name, g) -> Triple(name, g.sumOf { it.optLong("ms") }, g.sumOf { it.optInt("p") }) }
                .sortedByDescending { it.second }.take(5).forEachIndexed { i, a ->
                    line("${i + 1}. ${a.first}")
                    line("${duration(a.second)}  •  ${a.third} plays", 12f, Color.LTGRAY, 0)
                }
            box.addView(TextView(c).apply {
                text = "Reset stats"; textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
                setPadding(0, dp(20), 0, dp(8))
                setOnClickListener {
                    P3xUndo.confirm(c, "Erase all listening stats?", action = "Erase") {
                        P3xUndo.offer(box.rootView as android.view.ViewGroup, "Stats erased", {}) {
                            P3xStats.reset(c)
                            fill()
                        }
                    }
                }
            })
        }
        fill()
        return ScrollView(c).apply { addView(box) }
    }
}
