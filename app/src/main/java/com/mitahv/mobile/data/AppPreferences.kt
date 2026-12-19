package com.mitahv.mobile.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.mitahv.mobile.model.AppAppearance
import com.mitahv.mobile.model.AppFont
import com.mitahv.mobile.model.AppThemeMode
import com.mitahv.mobile.model.ColorStyle
import com.mitahv.mobile.model.EquipmentView
import com.mitahv.mobile.model.HvSite
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Independently selected background controls for a battle session. */
internal data class BattleControls(val overlay: Boolean, val notifications: Boolean, val backgroundFace: Boolean = false)

internal class AppPreferences(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("obelisk_settings", Context.MODE_PRIVATE)

    var autoCheckUpdates: Boolean
        get() = preferences.getBoolean("auto_check_updates", false)
        set(value) { preferences.edit().putBoolean("auto_check_updates", value).apply() }

    var lastUpdateCheck: Long
        get() = preferences.getLong("last_update_check", 0L)
        set(value) { preferences.edit().putLong("last_update_check", value).apply() }

    var site: HvSite
        get() = HvSite.entries.firstOrNull { it.name == preferences.getString("site", null) } ?: HvSite.Main
        set(value) { preferences.edit().putString("site", value.name).apply() }

    /** Loads the entire palette and writes related choices in a single preferences transaction. */
    var appearance: AppAppearance
        get() = AppAppearance(
            mode = preferences.getString("theme", null)?.let(AppThemeMode::valueOf) ?: AppThemeMode.System,
            dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && preferences.getBoolean("dynamic_color", true),
            seed = preferences.getInt("theme_seed", AppAppearance.DefaultSeed),
            customColors = preferences.getString("theme_swatches", null)?.takeIf { it.isNotEmpty() }
                ?.split(',')?.map(String::toInt).orEmpty(),
            style = preferences.getString("theme_style", null)?.let(ColorStyle::valueOf) ?: ColorStyle.Standard,
            pureBlack = preferences.getBoolean("pure_black", false),
            floatingBar = preferences.getBoolean("floating_bar", false),
            iconsOnly = preferences.getBoolean("navigation_icons_only", false),
            fadeTabs = preferences.getBoolean("fade_tabs", false),
            font = preferences.getString("theme_font", null)?.let(AppFont::valueOf) ?: AppFont.System,
            textPercent = preferences.getInt("text_percent", 100),
        )
        set(value) {
            preferences.edit().putString("theme", value.mode.name).putBoolean("dynamic_color", value.dynamic)
                .putInt("theme_seed", value.seed).putString("theme_swatches", value.customColors.joinToString(","))
                .putString("theme_style", value.style.name).putBoolean("pure_black", value.pureBlack)
                .putBoolean("floating_bar", value.floatingBar).putBoolean("navigation_icons_only", value.iconsOnly)
                .putBoolean("fade_tabs", value.fadeTabs)
                .putString("theme_font", value.font.name).putInt("text_percent", value.textPercent).apply()
        }

    var faceAutoStart: Boolean
        get() = preferences.getBoolean(FACE_AUTO_START, false)
        set(value) {
            val changes = preferences.edit().putBoolean(FACE_AUTO_START, value)
            if (!value) changes.remove(BACKGROUND_FACE)
            changes.apply()
        }

    var backgroundFace: Boolean
        get() = faceAutoStart && preferences.getBoolean(BACKGROUND_FACE, false)
        set(value) { preferences.edit().putBoolean(BACKGROUND_FACE, value && faceAutoStart).apply() }

    var saveBattleLog: Boolean
        get() = preferences.getBoolean("save_battle_log", false)
        set(value) { preferences.edit().putBoolean("save_battle_log", value).apply() }

    var autoNextRound: Boolean
        get() = preferences.getBoolean("auto_next_round", false)
        set(value) { preferences.edit().putBoolean("auto_next_round", value).apply() }

    var battleOverlayEnabled: Boolean
        get() = preferences.getBoolean(BATTLE_OVERLAY, false)
        set(value) { preferences.edit().putBoolean(BATTLE_OVERLAY, value).apply() }

    var showBattleMonsterData: Boolean
        get() = preferences.getBoolean("show_battle_monster_data", false)
        set(value) { preferences.edit().putBoolean("show_battle_monster_data", value).apply() }

    // Android 通知授权属于整个应用，不随游戏账号、世界或通知类别重置。
    var notificationPromptHandled: Boolean
        get() = preferences.getBoolean("notification_prompt_handled", false)
        set(value) { preferences.edit().putBoolean("notification_prompt_handled", value).apply() }

    var trainingNotifications: Boolean
        get() = preferences.getBoolean("training_notifications", true)
        set(value) { preferences.edit().putBoolean("training_notifications", value).apply() }

    var battleNotificationsEnabled: Boolean
        get() = preferences.getBoolean(BATTLE_NOTIFICATIONS, false)
        set(value) { preferences.edit().putBoolean(BATTLE_NOTIFICATIONS, value).apply() }

    val battleControls get() = BattleControls(battleOverlayEnabled, battleNotificationsEnabled, backgroundFace)

    /** Observes both background controls, including changes made from the overlay.
     * No parameters.
     * @return Flow of the saved controls and subsequent changes.
     * Callers: ObeliskApp and FloatingBattleOverlayService.
     */
    fun observeBattleControls(): Flow<BattleControls> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == BATTLE_OVERLAY || key == BATTLE_NOTIFICATIONS || key == FACE_AUTO_START || key == BACKGROUND_FACE || key == null) trySend(battleControls)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        trySend(battleControls)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    var equipmentView: EquipmentView
        get() = preferences.getString("equipment_view", null)?.let(EquipmentView::valueOf) ?: EquipmentView.Percent
        set(value) { preferences.edit().putString("equipment_view", value.name).apply() }

    var lastInspectedClip: Long
        get() = preferences.getLong("last_inspected_clip", -1L)
        set(value) { preferences.edit().putLong("last_inspected_clip", value).apply() }

    var rollPrecision: Int
        get() = preferences.getInt("roll_precision", 1)
        set(value) {
            require(value in 0..3)
            preferences.edit().putInt("roll_precision", value).apply()
        }

    private companion object {
        const val BATTLE_OVERLAY = "battle_overlay"
        const val FACE_AUTO_START = "battle_face_auto_start"
        const val BACKGROUND_FACE = "battle_background_face_auto_start"
        const val BATTLE_NOTIFICATIONS = "battle_notifications"
    }
}
