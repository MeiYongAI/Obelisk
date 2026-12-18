package com.mitahv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import com.mitahv.mobile.data.emptyVariables
import com.mitahv.mobile.i18n.equipmentTerm
import com.mitahv.mobile.i18n.gameActionText
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.WeaponBases

/** Returns the localized title (String) for [scene] (BattleScene?). Null selects all scenes.
 * Callers: namedLabel, BattleBindingsScreen and sceneTagLabel.
 */
@Composable
internal fun battleSceneLabel(scene: BattleScene?): String = when (scene) {
    BattleScene.Arena -> gameText(HvRoute.Battle.label)
    BattleScene.Colosseum -> gameText(HvRoute.RingOfBlood.label)
    BattleScene.Battle1000 -> gameText(HvRoute.GrindFest.label)
    BattleScene.Item -> gameText(HvRoute.ItemWorld.label)
    BattleScene.Tower -> gameText(HvRoute.Tower.label)
    BattleScene.Encounter -> stringResource(R.string.block_scene_encounter)
    BattleScene.General, null -> stringResource(R.string.rule_any_scene)
}

/** Presents a known action or elemental tier [key]. Returns its label. Callers: ActionDialog, ProgramWorkspace and namedLabel. */
@Composable
internal fun battleRuleActionLabel(key: String): String = when (key) {
    "Elemental tier 1", "Elemental tier 2", "Elemental tier 3" -> stringResource(R.string.rule_elemental_tier, key.last().digitToInt())
    "Spirit" -> stringResource(R.string.game_ui_spirit_stance)
    "Wait" -> stringResource(R.string.block_wait)
    else -> gameActionText(key)
}

/** Labels a built-in value [key] from observation [fn] while preserving user-entered names and patterns.
 * Returns display text. Callers: expression UI, binding settings, BattleHudBuild and battle monster details.
 */
@Composable
internal fun namedLabel(fn: String, key: String): String = when (fn) {
    "build", "style" -> when {
        fn == "style" && key == "Staff" -> equipmentTerm(key)
        key in BattleEquipment.builds -> stringArrayResource(R.array.tactic_builds)[BattleEquipment.builds.indexOf(key) + 1]
        else -> key
    }
    "scene" -> battleScenes.find { it.name == key }?.let { battleSceneLabel(it) } ?: key
    "mainHand", "offHand" -> when (key) {
        "Empty" -> stringResource(R.string.tactic_empty_hand)
        in WeaponBases.all -> equipmentTerm(key)
        else -> key
    }
    "damage", "element" -> equipmentTerm(key)
    "category", "family" -> when (key) {
        "Common" -> stringResource(R.string.rule_common)
        "Arena300", "Arena400", "Arena500" -> stringResource(R.string.rule_arena_boss, key.removePrefix("Arena"))
        else -> gameActionText(key)
    }
    "world", "difficulty" -> gameText(key)
    "attackType" -> gameActionText(key)
    "effect", "layers", "buff", "timer", "stacks", "icon" ->
        if (key in namedChoices(fn, emptyVariables)) battleRuleActionLabel(key) else key
    "listed", "ready", "cooldown", "uses", "totalUses", "recent", "lastTimed", "lastCombat", "seenAt" -> battleRuleActionLabel(key)
    else -> key
}
