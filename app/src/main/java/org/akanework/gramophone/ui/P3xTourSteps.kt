package org.akanework.gramophone.ui

import androidx.annotation.StringRes
import org.akanework.gramophone.R
import org.akanework.gramophone.ui.fragments.settings.AboutSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.AppearanceSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.BehaviorSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.BlacklistSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.ExperimentalSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.LyricSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.MainSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.OptimizationSettingsActivity
import org.akanework.gramophone.ui.fragments.settings.ReplayGainSettingsActivity

/**
 * One step of the tutorial. [keys] are the preference keys of res/xml/settings_*.xml that this
 * step covers (tools/p3x_tour_check.py fails the build check when a key has no step).
 * A step whose single key is a switch, list or slider lets the user change it right there.
 */
internal class Step(
    val id: String,
    val keys: List<String>,
    val chapter: Int,
    @StringRes val title: Int,
    @StringRes val body: Int,
    val mock: Int,
    val arg: Int,
    val icon: Int,
    val open: Class<*>?,
    val pickBg: Boolean
)

internal object P3xTourSteps {
    val chapterNames = intArrayOf(
        R.string.p3x_tour_ch_1, R.string.p3x_tour_ch_2, R.string.p3x_tour_ch_3,
        R.string.p3x_tour_ch_4, R.string.p3x_tour_ch_5, R.string.p3x_tour_ch_6,
        R.string.p3x_tour_ch_7, R.string.p3x_tour_ch_8, R.string.p3x_tour_ch_9,
        R.string.p3x_tour_ch_10, R.string.p3x_tour_ch_11, R.string.p3x_tour_ch_12
    )

    /** Feature step (no preference), optionally covering [keys] that have nothing to change. */
    private fun f(
        id: String, ch: Int, @StringRes t: Int, @StringRes b: Int, mock: Int = 0, arg: Int = 0,
        icon: Int = 0, open: Class<*>? = null, keys: List<String> = emptyList(),
        pickBg: Boolean = false
    ) = Step(id, keys, ch, t, b, mock, arg, icon, open, pickBg)

    /** Setting step: title and the control come from the real preference XML. */
    private fun s(key: String, ch: Int, @StringRes body: Int = 0, keys: List<String> = listOf(key)) =
        Step(key, keys, ch, 0, body, 0, 0, 0, null, false)

    /** Setting that is an action (picker or screen): the button opens its real screen. */
    private fun a(key: String, ch: Int, open: Class<*>, @StringRes body: Int = 0) =
        Step(key, listOf(key), ch, 0, body, 0, 0, 0, open, false)

    // STEPS-BEGIN
    val all: List<Step> = listOf(
        // 1 Welcome
        f("f_welcome", 1, R.string.p3x_tour_f_welcome_t, R.string.p3x_tour_f_welcome_b, icon = R.drawable.ic_headphones),
        // 2 Library
        f("f_tab_rail", 2, R.string.p3x_tour_f_tab_rail_t, R.string.p3x_tour_f_tab_rail_b, P3xTourMocks.TAB_RAIL, 0),
        f("f_power", 2, R.string.p3x_tour_f_power_t, R.string.p3x_tour_f_power_b, P3xTourMocks.TAB_RAIL, 1),
        f("f_top_bar", 2, R.string.p3x_tour_f_top_bar_t, R.string.p3x_tour_f_top_bar_b, P3xTourMocks.TOP_BAR, -1),
        f("f_counter", 2, R.string.p3x_tour_f_counter_t, R.string.p3x_tour_f_counter_b, P3xTourMocks.TOP_BAR, 0),
        f("f_search", 2, R.string.p3x_tour_f_search_t, R.string.p3x_tour_f_search_b, P3xTourMocks.TOP_BAR, 1),
        f("f_sort", 2, R.string.p3x_tour_f_sort_t, R.string.p3x_tour_f_sort_b, P3xTourMocks.TOP_BAR, 2),
        f("f_list_menu", 2, R.string.p3x_tour_f_list_menu_t, R.string.p3x_tour_f_list_menu_b, P3xTourMocks.TOP_BAR, 3),
        f("f_display", 2, R.string.p3x_tour_f_display_t, R.string.p3x_tour_f_display_b, icon = R.drawable.ic_sort),
        f("f_pull", 2, R.string.p3x_tour_f_pull_t, R.string.p3x_tour_f_pull_b, P3xTourMocks.PULL),
        // 3 Songs
        f("f_multi", 3, R.string.p3x_tour_f_multi_t, R.string.p3x_tour_f_multi_b, P3xTourMocks.SELECT, 0),
        f("f_multi_bar", 3, R.string.p3x_tour_f_multi_bar_t, R.string.p3x_tour_f_multi_bar_b, P3xTourMocks.SELECT, 1),
        f("f_swipe_like", 3, R.string.p3x_tour_f_swipe_like_t, R.string.p3x_tour_f_swipe_like_b, P3xTourMocks.SWIPE, -1),
        f("f_swipe_next", 3, R.string.p3x_tour_f_swipe_next_t, R.string.p3x_tour_f_swipe_next_b, P3xTourMocks.SWIPE, 1),
        f("f_song_menu", 3, R.string.p3x_tour_f_song_menu_t, R.string.p3x_tour_f_song_menu_b, P3xTourMocks.SONG_ROW, 3),
        f("f_likes", 3, R.string.p3x_tour_f_likes_t, R.string.p3x_tour_f_likes_b, P3xTourMocks.SONG_ROW, 1),
        f("f_playing_row", 3, R.string.p3x_tour_f_playing_row_t, R.string.p3x_tour_f_playing_row_b, P3xTourMocks.SONG_ROW, 2),
        f("f_borrowed", 3, R.string.p3x_tour_f_borrowed_t, R.string.p3x_tour_f_borrowed_b, P3xTourMocks.COVERS),
        s("p3x_random_cover", 3),
        f("f_marquee", 3, R.string.p3x_tour_f_marquee_t, R.string.p3x_tour_f_marquee_b, P3xTourMocks.SONG_ROW, 4),
        s("p3x_scroll_titles", 3),
        // 4 Playlists and queue
        f("f_playlists", 4, R.string.p3x_tour_f_playlists_t, R.string.p3x_tour_f_playlists_b, P3xTourMocks.PLAYLISTS),
        f("f_plus", 4, R.string.p3x_tour_f_plus_t, R.string.p3x_tour_f_plus_b, P3xTourMocks.PLAYER, 1),
        f("f_queue", 4, R.string.p3x_tour_f_queue_t, R.string.p3x_tour_f_queue_b, P3xTourMocks.QUEUE),
        // 5 Player
        f("f_mini", 5, R.string.p3x_tour_f_mini_t, R.string.p3x_tour_f_mini_b, P3xTourMocks.MINI),
        f("f_cover_swipe", 5, R.string.p3x_tour_f_cover_swipe_t, R.string.p3x_tour_f_cover_swipe_b, P3xTourMocks.PLAYER, 0),
        f("f_player_menu", 5, R.string.p3x_tour_f_player_menu_t, R.string.p3x_tour_f_player_menu_b, P3xTourMocks.PLAYER, 2),
        f("f_lyrics", 5, R.string.p3x_tour_f_lyrics_t, R.string.p3x_tour_f_lyrics_b, P3xTourMocks.LYRICS),
        f("f_speed_timer", 5, R.string.p3x_tour_f_speed_timer_t, R.string.p3x_tour_f_speed_timer_b, P3xTourMocks.PLAYER, 3),
        // 6 Sound and volume
        f("f_vol_zero", 6, R.string.p3x_tour_f_vol_zero_t, R.string.p3x_tour_f_vol_zero_b, P3xTourMocks.VOLUME),
        s("p3x_pause_at_zero", 6),
        s("p3x_resume_on_volume", 6),
        f("f_ringtone", 6, R.string.p3x_tour_f_ringtone_t, R.string.p3x_tour_f_ringtone_b, icon = R.drawable.p3x_bell),
        a("p3x_ringtone", 6, BehaviorSettingsActivity::class.java),
        a("p3x_notification", 6, BehaviorSettingsActivity::class.java),
        // 7 Look
        f("f_hub", 7, R.string.p3x_tour_f_hub_t, R.string.p3x_tour_f_hub_b, icon = R.drawable.ic_info,
            open = MainSettingsActivity::class.java,
            keys = listOf("appearance", "player", "behavior", "library", "personalization", "audio", "experimental", "about", "p3x_tutorial")),
        f("f_accent", 7, R.string.p3x_tour_f_accent_t, R.string.p3x_tour_f_accent_b, P3xTourMocks.ACCENT),
        s("theme_mode", 7, R.string.p3x_tour_k_theme_mode),
        s("pureDark", 7),
        f("main_bg", 7, R.string.p3x_tour_f_main_bg_t, R.string.p3x_tour_f_main_bg_b, icon = R.drawable.p3x_image,
            keys = listOf("main_bg_pick", "main_bg_clear"), pickBg = true),
        a("tabs", 7, AppearanceSettingsActivity::class.java),
        s("show_file_names", 7),
        s("album_round_corner", 7, R.string.p3x_tour_k_album_round_corner),
        s("bold_title", 7),
        s("centered_title", 7),
        s("content_based_color", 7),
        s("p3x_seek_style", 7, R.string.p3x_tour_k_seek),
        s("haptic_tick", 7),
        s("audio_quality_info", 7),
        s("cookie_cover", 7),
        // 8 Lyrics
        a("lyrics", 8, LyricSettingsActivity::class.java, R.string.p3x_tour_k_lyrics),
        s("lyric_bold", 8),
        s("lyric_center", 8),
        s("lyric_text_size", 8, R.string.p3x_tour_k_lyric_text_size),
        s("status_bar_lyrics", 8),
        s("notification_lyrics", 8),
        s("trim_lyrics", 8),
        s("lyric_no_animation", 8),
        s("translation_auto_word", 8),
        // 9 Behavior
        s("mediastore_filter", 9, R.string.p3x_tour_k_mediastore_filter),
        a("blacklist", 9, BlacklistSettingsActivity::class.java),
        s("autoplay", 9),
        s("stopPlayingWhenDismissTask", 9),
        s("album_covers", 9),
        s("always_skip_previous", 9),
        // 10 Audio and ReplayGain
        a("replaygain", 10, ReplayGainSettingsActivity::class.java, R.string.p3x_tour_k_replaygain),
        s("rg_boost_gain", 10, R.string.p3x_tour_k_rg_boost_gain, listOf("rg_boost_gain_category", "rg_boost_gain")),
        s("rg_mode", 10),
        s("rg_drc", 10),
        s("rg_rg_gain", 10, R.string.p3x_tour_k_rg_rg_gain),
        s("rg_no_rg_gain", 10, R.string.p3x_tour_k_rg_no_rg_gain),
        // 11 Labs and About
        s("color_accuracy", 11),
        s("lyric_ui_v2", 11),
        s("offload", 11, R.string.p3x_tour_k_offload),
        s("mq_preview", 11, R.string.p3x_tour_k_mq_preview),
        f("f_logs", 11, R.string.p3x_tour_f_logs_t, R.string.p3x_tour_f_logs_b, icon = R.drawable.ic_article,
            open = ExperimentalSettingsActivity::class.java, keys = listOf("self_log", "crash")),
        f("f_about", 11, R.string.p3x_tour_f_about_t, R.string.p3x_tour_f_about_b, icon = R.drawable.ic_info,
            open = AboutSettingsActivity::class.java,
            keys = listOf("app_name", "app_version", "package_type", "contributors", "open_source_licenses")),
        // 12 Optimization
        s("opt_master", 12),
        s("opt_blur_light", 12),
        s("opt_blur_off", 12),
        s("opt_no_palette", 12),
        s("opt_snap_colors", 12),
        s("opt_fast_anim", 12),
        s("opt_no_bars", 12),
        s("opt_no_crossfade", 12),
        s("opt_wallpaper_light", 12),
        s("opt_preload", 12),
        s("opt_slow_progress", 12),
        s("opt_no_live_bg", 12),
        s("opt_still_seek", 12),
        s("opt_no_wave", 12),
        s("opt_no_lyric_popup", 12),
        f("f_opt_note", 12, R.string.p3x_tour_f_opt_note_t, R.string.p3x_tour_f_opt_note_b, icon = R.drawable.ic_speed,
            open = OptimizationSettingsActivity::class.java, keys = listOf("optimization"))
    )
    // STEPS-END
}
