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
        f("f_welcome", 1, R.string.p3x_tour_f_welcome_t, R.string.p3x_tour_f_welcome_b, icon = R.drawable.ic_headphones),
        // Library
        f("f_tab_rail", 2, R.string.p3x_tour_f_tab_rail_t, R.string.p3x_tour_f_tab_rail_b, P3xTourMocks.TAB_RAIL, 0),
        f("f_power", 2, R.string.p3x_tour_f_power_t, R.string.p3x_tour_f_power_b, P3xTourMocks.TAB_RAIL, 1),
        f("f_action_rail", 2, R.string.p3x_tour_f_action_rail_t, R.string.p3x_tour_f_action_rail_b, icon = R.drawable.ic_sort),
        f("f_display", 2, R.string.p3x_tour_f_display_t, R.string.p3x_tour_f_display_b, icon = R.drawable.ic_sort),
        f("f_pull", 2, R.string.p3x_tour_f_pull_t, R.string.p3x_tour_f_pull_b, P3xTourMocks.PULL),
        // Songs
        f("f_multi", 3, R.string.p3x_tour_f_multi_t, R.string.p3x_tour_f_multi_b, P3xTourMocks.SELECT, 0),
        f("f_swipe_like", 3, R.string.p3x_tour_f_swipe_like_t, R.string.p3x_tour_f_swipe_like_b, P3xTourMocks.SWIPE, -1),
        f("f_swipe_next", 3, R.string.p3x_tour_f_swipe_next_t, R.string.p3x_tour_f_swipe_next_b, P3xTourMocks.SWIPE, 1),
        f("f_playing_row", 3, R.string.p3x_tour_f_playing_row_t, R.string.p3x_tour_f_playing_row_b, P3xTourMocks.SONG_ROW, 2),
        s("p3x_random_cover", 3),
        s("p3x_scroll_titles", 3),
        // Playlists and queue
        f("f_playlists", 4, R.string.p3x_tour_f_playlists_t, R.string.p3x_tour_f_playlists_b, P3xTourMocks.PLAYLISTS),
        f("f_queue", 4, R.string.p3x_tour_f_queue_t, R.string.p3x_tour_f_queue_b, P3xTourMocks.QUEUE),
        // Player
        f("f_mini", 5, R.string.p3x_tour_f_mini_t, R.string.p3x_tour_f_mini_b, P3xTourMocks.MINI),
        f("f_lyric_popup", 5, R.string.p3x_tour_f_lyric_popup_t, R.string.p3x_tour_f_lyric_popup_b, icon = R.drawable.ic_article),
        f("f_cover_swipe", 5, R.string.p3x_tour_f_cover_swipe_t, R.string.p3x_tour_f_cover_swipe_b, P3xTourMocks.PLAYER, 0),
        f("f_player_menu", 5, R.string.p3x_tour_f_player_menu_t, R.string.p3x_tour_f_player_menu_b, P3xTourMocks.PLAYER, 2),
        f("f_lyrics", 5, R.string.p3x_tour_f_lyrics_t, R.string.p3x_tour_f_lyrics_b, P3xTourMocks.LYRICS),
        f("f_gestures", 5, R.string.p3x_tour_f_gestures_t, R.string.p3x_tour_f_gestures_b,
            icon = R.drawable.ic_headphones, keys = listOf("p3x_dtap", "p3x_dtap_sec", "p3x_wave_full", "p3x_queue_warm")),
        f("f_history", 5, R.string.p3x_tour_f_history_t, R.string.p3x_tour_f_history_b,
            icon = R.drawable.ic_info),
        f("f_undo", 4, R.string.p3x_tour_f_undo_t, R.string.p3x_tour_f_undo_b,
            icon = R.drawable.ic_info),
        // Sound and volume
        f("f_xfade", 6, R.string.p3x_tour_f_xfade_t, R.string.p3x_tour_f_xfade_b,
            icon = R.drawable.ic_headphones, open = MainSettingsActivity::class.java,
            keys = listOf("p3x_xfade", "p3x_xfade_length")),
        f("f_vol_zero", 6, R.string.p3x_tour_f_vol_zero_t, R.string.p3x_tour_f_vol_zero_b, P3xTourMocks.VOLUME,
            keys = listOf("p3x_pause_at_zero", "p3x_resume_on_volume", "p3x_ringtone", "p3x_notification")),
        // Look
        f("f_hub", 7, R.string.p3x_tour_f_hub_t, R.string.p3x_tour_f_hub_b, icon = R.drawable.ic_info,
            open = MainSettingsActivity::class.java,
            keys = listOf("appearance", "player", "behavior", "library", "personalization", "audio", "experimental", "about", "p3x_tutorial",
                "color_accuracy", "offload", "mq_preview", "self_log", "crash",
                "app_name", "app_version", "package_type", "contributors", "open_source_licenses")),
        f("f_accent", 7, R.string.p3x_tour_f_accent_t, R.string.p3x_tour_f_accent_b, P3xTourMocks.ACCENT),
        s("theme_mode", 7, R.string.p3x_tour_k_theme_mode),
        s("p3x_seek_style", 7, R.string.p3x_tour_k_seek),
        f("main_bg", 7, R.string.p3x_tour_f_main_bg_t, R.string.p3x_tour_f_main_bg_b, icon = R.drawable.p3x_image,
            keys = listOf("main_bg_pick", "main_bg_clear"), pickBg = true),
        f("f_look_rest", 7, R.string.p3x_tour_f_look_rest_t, R.string.p3x_tour_f_look_rest_b, icon = R.drawable.ic_info,
            open = AppearanceSettingsActivity::class.java,
            keys = listOf("pureDark", "tabs", "show_file_names", "album_round_corner",
                "content_based_color", "haptic_tick", "audio_quality_info", "cookie_cover")),
        f("f_scale", 7, R.string.p3x_tour_f_scale_t, R.string.p3x_tour_f_scale_b,
            icon = R.drawable.ic_info, open = AppearanceSettingsActivity::class.java,
            keys = listOf("p3x_scale")),
        // Lyrics
        f("f_more", 8, R.string.p3x_tour_f_more_t, R.string.p3x_tour_f_more_b,
            icon = R.drawable.ic_article, open = MainSettingsActivity::class.java,
            keys = listOf("lyric_bold", "lyric_center", "lyric_no_animation", "lyric_text_size",
                "lyric_ui_v2", "status_bar_lyrics", "translation_auto_word", "opt_no_live_bg",
                "p3x_backup", "p3x_restore", "p3x_hidden", "p3x_bisect")),
        f("f_lyric_settings", 8, R.string.p3x_tour_f_lyric_settings_t, R.string.p3x_tour_f_lyric_settings_b, icon = R.drawable.ic_article,
            open = LyricSettingsActivity::class.java,
            keys = listOf("lyrics", "notification_lyrics", "trim_lyrics")),
        // Behavior and audio
        f("f_behavior", 9, R.string.p3x_tour_f_behavior_t, R.string.p3x_tour_f_behavior_b, icon = R.drawable.ic_info,
            open = BehaviorSettingsActivity::class.java,
            keys = listOf("mediastore_filter", "blacklist", "autoplay", "stopPlayingWhenDismissTask", "album_covers",
                "always_skip_previous", "replaygain", "rg_boost_gain_category", "rg_boost_gain", "rg_mode", "rg_drc",
                "rg_rg_gain", "rg_no_rg_gain")),
        // Optimization
        f("f_opt_note", 12, R.string.p3x_tour_f_opt_note_t, R.string.p3x_tour_f_opt_note_b, icon = R.drawable.ic_speed,
            open = OptimizationSettingsActivity::class.java,
            keys = listOf("optimization", "opt_master", "opt_blur_light", "opt_blur_off", "opt_no_palette", "opt_snap_colors",
                "opt_fast_anim", "opt_no_bars", "opt_no_crossfade", "opt_wallpaper_light", "opt_preload", "opt_slow_progress",
                "opt_still_seek", "opt_no_wave", "opt_no_lyric_popup",
                "opt_lite_ticks", "opt_no_shadow", "opt_no_item_anim", "p3x_perf_log", "p3x_auto_quality"))
    )
    // STEPS-END
}
