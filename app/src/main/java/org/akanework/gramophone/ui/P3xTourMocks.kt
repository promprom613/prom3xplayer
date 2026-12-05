package org.akanework.gramophone.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.p3xAnimate

/**
 * Small mock cards for the tutorial: a few light views and vector icons, no images and no
 * references to the real screens, so they cost almost no memory and can never crash on a
 * missing target.
 */
internal object P3xTourMocks {
    const val NONE = 0
    const val TAB_RAIL = 1
    const val TOP_BAR = 2
    const val PULL = 3
    const val SELECT = 4
    const val SWIPE = 5
    const val SONG_ROW = 6
    const val COVERS = 7
    const val PLAYLISTS = 8
    const val PLAYER = 9
    const val QUEUE = 10
    const val MINI = 11
    const val LYRICS = 12
    const val VOLUME = 13
    const val ACCENT = 14

    private val CARD = 0xFF0E0E0E.toInt()
    private val ROW = 0xFF050505.toInt()
    private val STROKE = 0xFF2A2A2A.toInt()
    private val WHITE = 0xFFFFFFFF.toInt()
    private val SUB = 0xFFB8B8B8.toInt()
    private val DIM = 0xFF6E6E6E.toInt()
    private val PINK = 0xFFFF00FF.toInt()
    private val BLUE = 0xFF1E88E5.toInt()
    private val ACC = 0xFFB388FF.toInt()
    private val COVER = 0xFF3A2F5B.toInt()

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    private fun shape(c: Context, fill: Int, radiusDp: Int, stroke: Int = 0, oval: Boolean = false) =
        GradientDrawable().apply {
            shape = if (oval) GradientDrawable.OVAL else GradientDrawable.RECTANGLE
            setColor(fill)
            if (!oval) cornerRadius = dp(c, radiusDp).toFloat()
            if (stroke != 0) setStroke(dp(c, 1), stroke)
        }

    private fun tv(c: Context, text: CharSequence, sp: Float, color: Int, bold: Boolean = false) =
        TextView(c).apply {
            this.text = text
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
        }

    private fun ic(c: Context, res: Int, sizeDp: Int, tint: Int = WHITE) = ImageView(c).apply {
        setImageResource(res)
        setColorFilter(tint)
        layoutParams = LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp))
    }

    private fun ring(c: Context, v: View, on: Boolean) {
        if (on) v.background = shape(c, 0x00000000, 0, WHITE, oval = true).also {
            it.setStroke(dp(c, 2), WHITE)
        }
    }

    private fun card(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14))
        background = shape(c, CARD, 20, STROKE)
    }

    private fun spacer(c: Context, h: Int) = View(c).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(c, h))
    }

    private fun space(c: Context) = View(c).apply {
        layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
    }

    private fun songRow(
        c: Context, title: Int, artist: Int, titleColor: Int = WHITE, playing: Boolean = false,
        lBadge: Boolean = false, selected: Boolean = false, ringMenu: Boolean = false,
        coverColor: Int = COVER
    ): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(c, 10), dp(c, 8), dp(c, 6), dp(c, 8))
        background = shape(c, if (selected) 0xFF1C1C1C.toInt() else ROW, 12)
        addView(View(c).apply {
            background = shape(c, coverColor, 8)
            layoutParams = LinearLayout.LayoutParams(dp(c, 40), dp(c, 40))
        })
        addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(c, 12), 0, dp(c, 8), 0)
            addView(tv(c, c.getString(title), 15f, titleColor, true))
            addView(tv(c, c.getString(artist), 12f, SUB))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (lBadge) addView(ic(c, R.drawable.p3x_l_badge, 18, SUB).also {
            (it.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(c, 6)
        })
        if (selected) addView(ic(c, R.drawable.ic_check, 22))
        if (playing) addView(LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            for (h in intArrayOf(10, 18, 13)) {
                addView(View(c).apply {
                    background = shape(c, ACC, 2)
                    layoutParams = LinearLayout.LayoutParams(dp(c, 4), dp(c, h)).also {
                        it.marginEnd = dp(c, 3)
                    }
                })
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 20)
            ).also { it.marginEnd = dp(c, 6) }
        })
        val menu = ic(c, R.drawable.ic_more_vert_alt, 24, SUB)
        ring(c, menu, ringMenu)
        addView(menu)
    }

    private fun swipeRow(c: Context, dir: Int): View {
        val pink = dir < 0
        val frame = FrameLayout(c)
        val panel = FrameLayout(c).apply {
            background = shape(c, if (pink) PINK else BLUE, 12)
            addView(ic(c, if (pink) R.drawable.p3x_heart else R.drawable.ic_playlist_play, 24).also {
                it.layoutParams = FrameLayout.LayoutParams(dp(c, 24), dp(c, 24)).also { lp ->
                    lp.gravity = (if (pink) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
                    lp.marginStart = dp(c, 20)
                    lp.marginEnd = dp(c, 20)
                }
            })
        }
        val row = songRow(
            c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a,
            if (pink) PINK else BLUE
        )
        frame.addView(panel, FrameLayout.LayoutParams(-1, -1))
        frame.addView(row, FrameLayout.LayoutParams(-1, -2))
        panel.minimumHeight = dp(c, 56)
        // let the panel follow the row's height
        row.addOnLayoutChangeListener { _, _, t, _, b, _, _, _, _ ->
            val lp = panel.layoutParams
            if (lp.height != b - t) {
                lp.height = b - t
                panel.layoutParams = lp
            }
        }
        val sign = if (pink) -1f else 1f
        fun go() {
            if (!row.isAttachedToWindow) return
            val w = row.width.toFloat().coerceAtLeast(1f)
            row.p3xAnimate().translationX(sign * w * 0.45f).setDuration(600).withEndAction {
                row.postDelayed({
                    if (!row.isAttachedToWindow) return@postDelayed
                    row.p3xAnimate().translationX(0f).setDuration(500)
                        .setInterpolator(OvershootInterpolator(1.2f)).withEndAction {
                            row.postDelayed({ go() }, 700)
                        }.start()
                }, 500)
            }.start()
        }
        row.postDelayed({ go() }, 700)
        return frame
    }

    private fun rail(c: Context, hiPower: Boolean): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(c, 6), dp(c, 8), dp(c, 6), dp(c, 8))
        background = shape(c, 0xFF1A1A1A.toInt(), 28, STROKE)
        val icons = intArrayOf(
            R.drawable.p3x_tab_songs, R.drawable.ic_album, R.drawable.p3x_tab_artists,
            R.drawable.ic_genres, R.drawable.p3x_tab_dates, R.drawable.ic_folder,
            R.drawable.ic_playlist_play
        )
        for ((i, r) in icons.withIndex()) {
            addView(FrameLayout(c).apply {
                if (i == 0) background = shape(c, WHITE, 0, oval = true)
                layoutParams = LinearLayout.LayoutParams(dp(c, 36), dp(c, 36)).also {
                    it.topMargin = dp(c, 2)
                }
                addView(ImageView(c).apply {
                    setImageResource(r)
                    setColorFilter(if (i == 0) 0xFF000000.toInt() else SUB)
                    layoutParams = FrameLayout.LayoutParams(dp(c, 22), dp(c, 22), Gravity.CENTER)
                })
            })
        }
        addView(spacer(c, 6))
        addView(FrameLayout(c).apply {
            ring(c, this, hiPower)
            layoutParams = LinearLayout.LayoutParams(dp(c, 36), dp(c, 36))
            addView(ImageView(c).apply {
                setImageResource(R.drawable.p3x_power)
                setColorFilter(if (hiPower) WHITE else SUB)
                layoutParams = FrameLayout.LayoutParams(dp(c, 22), dp(c, 22), Gravity.CENTER)
            })
        })
    }

    private fun fakeLines(c: Context) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        for (w in intArrayOf(150, 110, 170, 90, 130)) {
            addView(View(c).apply {
                background = shape(c, 0xFF1C1C1C.toInt(), 6)
                layoutParams = LinearLayout.LayoutParams(dp(c, w), dp(c, 12)).also {
                    it.bottomMargin = dp(c, 14)
                }
            })
        }
    }

    fun build(c: Context, kind: Int, arg: Int): View? {
        val card = card(c)
        when (kind) {
            TAB_RAIL -> card.addView(LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(fakeLines(c))
                addView(rail(c, arg == 1))
            })

            TOP_BAR -> {
                card.addView(LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(LinearLayout(c).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(c, 6), dp(c, 4), dp(c, 6), dp(c, 4))
                        if (arg == 0) background = shape(c, 0x00000000, 10, WHITE)
                        addView(tv(c, c.getString(R.string.p3x_tour_m_count), 17f, WHITE, true))
                        addView(tv(c, c.getString(R.string.p3x_tour_m_count_sub), 12f, SUB))
                    })
                    addView(space(c))
                    val ids = intArrayOf(R.drawable.ic_search, R.drawable.ic_sort, R.drawable.ic_more_vert_alt)
                    for ((i, r) in ids.withIndex()) {
                        addView(FrameLayout(c).apply {
                            ring(c, this, arg == i + 1)
                            layoutParams = LinearLayout.LayoutParams(dp(c, 40), dp(c, 40))
                            addView(ImageView(c).apply {
                                setImageResource(r)
                                setColorFilter(WHITE)
                                layoutParams = FrameLayout.LayoutParams(dp(c, 24), dp(c, 24), Gravity.CENTER)
                            })
                        })
                    }
                })
                card.addView(spacer(c, 12))
                card.addView(songRow(c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a))
                card.addView(spacer(c, 6))
                card.addView(songRow(c, R.string.p3x_tour_m_song_b, R.string.p3x_tour_m_artist_b))
            }

            PULL -> {
                card.gravity = Gravity.CENTER_HORIZONTAL
                card.addView(FrameLayout(c).apply {
                    background = shape(c, 0xFF1A1A1A.toInt(), 0, STROKE, oval = true)
                    layoutParams = LinearLayout.LayoutParams(dp(c, 44), dp(c, 44))
                    addView(ImageView(c).apply {
                        setImageResource(R.drawable.ic_refresh)
                        setColorFilter(WHITE)
                        layoutParams = FrameLayout.LayoutParams(dp(c, 24), dp(c, 24), Gravity.CENTER)
                    })
                })
                card.addView(spacer(c, 8))
                card.addView(songRow(c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a))
                card.addView(spacer(c, 6))
                card.addView(songRow(c, R.string.p3x_tour_m_song_b, R.string.p3x_tour_m_artist_b))
            }

            SELECT -> {
                if (arg == 1) {
                    card.addView(LinearLayout(c).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(ic(c, R.drawable.ic_close, 24))
                        addView(tv(c, c.getString(R.string.p3x_tour_m_selected), 16f, WHITE, true).also {
                            it.setPadding(dp(c, 12), 0, 0, 0)
                        })
                        addView(space(c))
                        for (r in intArrayOf(
                            R.drawable.ic_play_arrow, R.drawable.ic_playlist_play,
                            R.drawable.outline_library_add_24, R.drawable.ic_more_vert_alt
                        )) addView(ic(c, r, 24).also {
                            (it.layoutParams as LinearLayout.LayoutParams).marginStart = dp(c, 14)
                        })
                    })
                    card.addView(spacer(c, 12))
                }
                card.addView(songRow(c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a, selected = true))
                card.addView(spacer(c, 6))
                card.addView(songRow(c, R.string.p3x_tour_m_song_b, R.string.p3x_tour_m_artist_b))
                card.addView(spacer(c, 6))
                card.addView(songRow(c, R.string.p3x_tour_m_song_c, R.string.p3x_tour_m_artist_a, selected = true))
            }

            SWIPE -> {
                card.addView(songRow(c, R.string.p3x_tour_m_song_b, R.string.p3x_tour_m_artist_b))
                card.addView(spacer(c, 6))
                card.addView(swipeRow(c, if (arg < 0) -1 else 1))
                card.addView(spacer(c, 6))
                card.addView(songRow(c, R.string.p3x_tour_m_song_c, R.string.p3x_tour_m_artist_a))
            }

            SONG_ROW -> {
                val color = when (arg) {
                    1 -> PINK
                    4 -> WHITE
                    else -> WHITE
                }
                card.addView(songRow(c, R.string.p3x_tour_m_song_b, R.string.p3x_tour_m_artist_b))
                card.addView(spacer(c, 6))
                card.addView(
                    songRow(
                        c, if (arg == 4) R.string.p3x_tour_m_song_long else R.string.p3x_tour_m_song_a,
                        R.string.p3x_tour_m_artist_a, color, playing = arg == 2,
                        ringMenu = arg == 3
                    )
                )
                card.addView(spacer(c, 6))
                card.addView(
                    songRow(
                        c, R.string.p3x_tour_m_song_c, R.string.p3x_tour_m_artist_b,
                        if (arg == 1) BLUE else WHITE
                    )
                )
            }

            COVERS -> {
                card.addView(songRow(c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a))
                card.addView(spacer(c, 6))
                card.addView(
                    songRow(c, R.string.p3x_tour_m_song_b, R.string.p3x_tour_m_artist_b, coverColor = COVER)
                )
                card.addView(spacer(c, 8))
                card.addView(tv(c, c.getString(R.string.p3x_tour_m_borrow), 12f, DIM))
            }

            PLAYLISTS -> {
                card.addView(LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = shape(c, ROW, 12)
                    setPadding(dp(c, 12), dp(c, 10), dp(c, 10), dp(c, 10))
                    addView(tv(c, c.getString(R.string.p3x_tour_m_playlist), 16f, WHITE, true))
                    addView(space(c))
                    addView(ic(c, R.drawable.ic_play_arrow, 26))
                    addView(ic(c, R.drawable.ic_shuffle, 26).also {
                        (it.layoutParams as LinearLayout.LayoutParams).marginStart = dp(c, 12)
                    })
                    addView(ic(c, R.drawable.ic_more_vert_alt, 24, SUB).also {
                        (it.layoutParams as LinearLayout.LayoutParams).marginStart = dp(c, 12)
                    })
                })
                card.addView(spacer(c, 12))
                card.addView(FrameLayout(c).apply {
                    background = shape(c, 0x00000000, 0, WHITE, oval = true)
                    layoutParams = LinearLayout.LayoutParams(dp(c, 52), dp(c, 52)).also {
                        it.gravity = Gravity.CENTER_HORIZONTAL
                    }
                    addView(ic(c, R.drawable.p3x_add, 28).also {
                        it.layoutParams = FrameLayout.LayoutParams(dp(c, 28), dp(c, 28), Gravity.CENTER)
                    })
                })
            }

            PLAYER -> {
                card.gravity = Gravity.CENTER_HORIZONTAL
                val cover = View(c).apply {
                    background = shape(c, COVER, 24)
                    layoutParams = LinearLayout.LayoutParams(dp(c, 140), dp(c, 140))
                }
                if (arg == 0) cover.background = shape(c, COVER, 24, WHITE)
                card.addView(cover)
                card.addView(spacer(c, 12))
                card.addView(LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    val plus = ic(c, R.drawable.p3x_add, 26)
                    ring(c, plus, arg == 1)
                    addView(plus)
                    addView(LinearLayout(c).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER_HORIZONTAL
                        addView(tv(c, c.getString(R.string.p3x_tour_m_song_a), 17f, WHITE, true))
                        addView(tv(c, c.getString(R.string.p3x_tour_m_artist_a), 13f, SUB))
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    val heart = ic(c, R.drawable.p3x_heart, 26, if (arg == 1) PINK else WHITE)
                    addView(heart)
                })
                card.addView(spacer(c, 12))
                card.addView(View(c).apply {
                    background = shape(c, 0xFF2A2A2A.toInt(), 3)
                    layoutParams = LinearLayout.LayoutParams(-1, dp(c, 4))
                })
                card.addView(spacer(c, 12))
                card.addView(LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    val rs = intArrayOf(
                        R.drawable.ic_shuffle, R.drawable.ic_skip_previous, R.drawable.ic_play_arrow,
                        R.drawable.ic_skip_next, R.drawable.ic_repeat
                    )
                    for (r in rs) addView(ic(c, r, 30).also {
                        (it.layoutParams as LinearLayout.LayoutParams).marginStart = dp(c, 10)
                        (it.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(c, 10)
                    })
                })
                if (arg == 2 || arg == 3) {
                    card.addView(spacer(c, 10))
                    card.addView(LinearLayout(c).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER
                        val rs = if (arg == 2) intArrayOf(R.drawable.ic_more_vert_alt)
                        else intArrayOf(R.drawable.ic_speed, R.drawable.sl_check_timer)
                        for (r in rs) {
                            val v = ic(c, r, 28)
                            ring(c, v, true)
                            (v.layoutParams as LinearLayout.LayoutParams).marginStart = dp(c, 10)
                            (v.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(c, 10)
                            addView(v)
                        }
                    })
                }
            }

            QUEUE -> {
                card.addView(songRow(c, R.string.p3x_tour_m_song_b, R.string.p3x_tour_m_artist_b))
                card.addView(spacer(c, 6))
                card.addView(
                    songRow(c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a, playing = true)
                )
                card.addView(spacer(c, 6))
                card.addView(songRow(c, R.string.p3x_tour_m_song_c, R.string.p3x_tour_m_artist_a))
            }

            MINI -> card.addView(LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = shape(c, 0xFF000000.toInt(), 22, STROKE)
                setPadding(dp(c, 10), dp(c, 8), dp(c, 14), dp(c, 8))
                addView(View(c).apply {
                    background = shape(c, COVER, 12)
                    layoutParams = LinearLayout.LayoutParams(dp(c, 44), dp(c, 44))
                })
                addView(LinearLayout(c).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(c, 12), 0, 0, 0)
                    addView(tv(c, c.getString(R.string.p3x_tour_m_song_a), 15f, WHITE, true))
                    addView(tv(c, c.getString(R.string.p3x_tour_m_artist_a), 12f, SUB))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(ic(c, R.drawable.ic_pause_filled, 30))
            })

            LYRICS -> {
                card.addView(
                    songRow(c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a, lBadge = true)
                )
                card.addView(spacer(c, 10))
                card.addView(tv(c, c.getString(R.string.p3x_tour_m_lyric_line), 15f, ACC).also {
                    it.gravity = Gravity.CENTER
                    it.setTypeface(it.typeface, Typeface.ITALIC)
                    it.layoutParams = LinearLayout.LayoutParams(-1, -2)
                })
                card.addView(spacer(c, 4))
                card.addView(tv(c, c.getString(R.string.p3x_tour_m_song_a), 17f, WHITE, true).also {
                    it.gravity = Gravity.CENTER
                    it.layoutParams = LinearLayout.LayoutParams(-1, -2)
                })
            }

            VOLUME -> card.addView(LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                addView(ic(c, R.drawable.outline_volume_up_24, 34))
                addView(tv(c, "  \u2192  ", 20f, DIM))
                addView(ic(c, R.drawable.outline_volume_down_24, 34))
                addView(tv(c, "  \u2192  ", 20f, DIM))
                addView(ic(c, R.drawable.ic_pause_filled, 34, ACC))
            })

            ACCENT -> {
                card.addView(LinearLayout(c).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    for (col in intArrayOf(0xFFB388FF.toInt(), 0xFFFF8A65.toInt(), 0xFF4DD0E1.toInt(), 0xFFAED581.toInt(), 0xFFF06292.toInt())) {
                        addView(View(c).apply {
                            background = shape(c, col, 0, oval = true)
                            layoutParams = LinearLayout.LayoutParams(dp(c, 34), dp(c, 34)).also {
                                it.marginStart = dp(c, 6)
                                it.marginEnd = dp(c, 6)
                            }
                        })
                    }
                })
                card.addView(spacer(c, 12))
                card.addView(songRow(c, R.string.p3x_tour_m_song_a, R.string.p3x_tour_m_artist_a, playing = true))
            }

            else -> return null
        }
        return card
    }
}
