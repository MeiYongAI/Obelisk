package com.mitahv.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mitahv.mobile.data.BattleProgram
import com.mitahv.mobile.data.ProgramField
import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.HvWorld

private val buildPalettes = mapOf(
    "OneHanded" to ArtPalette.Steel, "OneHandedMage" to ArtPalette.Spirit,
    "TwoHanded" to ArtPalette.Ember, "TwoHandedMage" to ArtPalette.Shadow,
    "DualWield" to ArtPalette.Gale, "DualWieldMage" to ArtPalette.Frost,
    "Niten" to ArtPalette.Light, "NitenMage" to ArtPalette.Life,
    "Staff" to ArtPalette.Arcane, "Unarmed" to ArtPalette.Earth,
)

/** Displays the selected tags of [program] (BattleProgram) in a wrapping [modifier] (Modifier) row.
 * Returns Unit. Callers: BattleProgramScreen and ProgramWorkspace.
 */
@Composable
internal fun ProgramTags(program: BattleProgram, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (world in HvWorld.entries) if (world in program.worldTags) {
            val persistent = world == HvWorld.Persistent
            ProgramTag(namedLabel("world", world.name), if (persistent) ArtPalette.Frost else ArtPalette.Storm,
                if (persistent) Icons.Default.Public else Icons.Default.AutoAwesome)
        }
        for (build in BattleEquipment.builds) if (build in program.buildTags) {
            ProgramTag(namedLabel("build", build), buildPalettes.getValue(build))
        }
        for (scene in BattleScene.entries) if (scene in program.sceneTags) {
            ProgramTag(sceneTagLabel(scene), ArtPalette.Light, Icons.Default.Place)
        }
    }
}

/** Edits [field] (ProgramField) of [program] (BattleProgram) through [change] (UpdateProgramDraft).
 * [missing] (Boolean) marks a group left empty on submission. Returns Unit. Callers: ProgramWorkspace.
 */
@Composable
internal fun ProgramFieldEditor(program: BattleProgram, field: ProgramField, missing: Boolean, change: UpdateProgramDraft) {
    when (field) {
        ProgramField.Name -> ProgramNameField(program.name, missing) { name -> change { it.copy(name = name) } }
        ProgramField.World -> TagGroup(ruleTerm("world"), missing) {
            for (world in HvWorld.entries) {
                TagChoice(namedLabel("world", world.name), world in program.worldTags) {
                    change { it.copy(worldTags = it.worldTags.toggle(world)) }
                }
            }
        }
        ProgramField.Build -> TagGroup(stringResource(R.string.tactic_build), missing) {
            for (build in BattleEquipment.builds) {
                TagChoice(namedLabel("build", build), build in program.buildTags) {
                    change { it.copy(buildTags = it.buildTags.toggle(build)) }
                }
            }
        }
        ProgramField.Scene -> TagGroup(stringResource(R.string.block_scene_tags), missing) {
            for (scene in BattleScene.entries) {
                TagChoice(sceneTagLabel(scene), scene in program.sceneTags) {
                    change { it.toggleSceneTag(scene) }
                }
            }
        }
    }
}

/** Edits [name] (String) via [change] ((String) -> Unit). [missing] (Boolean) shows the submission error.
 * Returns Unit. Callers: ProgramFieldEditor and BattleProgramScreen's rename dialog.
 */
@Composable
internal fun ProgramNameField(name: String, missing: Boolean, change: (String) -> Unit) {
    OutlinedTextField(name, change, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.block_name)) },
        singleLine = true, isError = missing, supportingText = if (missing) {
            { Text(stringResource(R.string.block_enter_name), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        } else null)
}

/** Groups [choices] (composable controls) under [title] (String) with a prompt if [missing] (Boolean).
 * Returns Unit. Callers: ProgramFieldEditor.
 */
@Composable
private fun TagGroup(title: String, missing: Boolean, choices: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(if (missing) stringResource(R.string.block_tag_required, title) else title,
            Modifier.semantics { if (missing) liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleSmall,
            color = if (missing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { choices() }
    }
}

/** Returns the author-facing String for [scene] (BattleScene). Callers: ProgramTags and ProgramFieldEditor. */
@Composable
private fun sceneTagLabel(scene: BattleScene): String =
    if (scene == BattleScene.General) stringResource(R.string.block_scene_general) else battleSceneLabel(scene)

/** Shows [label] (String) with [selected] (Boolean) state and calls [toggle] (() -> Unit) on tap.
 * Returns Unit. Callers: ProgramFieldEditor.
 */
@Composable
private fun TagChoice(label: String, selected: Boolean, toggle: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = toggle,
        shape = MaterialTheme.shapes.large,
        horizontalArrangement = Arrangement.Center,
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Animate the gap with the check. Matching timings keep mutually exclusive tags in sync.
                AnimatedVisibility(
                    visible = selected,
                    enter = expandHorizontally(tween(240), Alignment.Start) + fadeIn(tween(180)),
                    exit = shrinkHorizontally(tween(240), Alignment.Start) + fadeOut(tween(150)),
                    label = "Program tag check",
                ) {
                    Icon(Icons.Default.Check, null, Modifier.padding(end = 6.dp).size(18.dp))
                }
                // CJK glyphs sit slightly below the centre of the chip's text line.
                val cjk = label.any { it in '\u3040'..'\u30ff' || it in '\u4e00'..'\u9fff' || it in '\uac00'..'\ud7a3' }
                Text(label, if (cjk) Modifier.offset { IntOffset(0, -0.8.sp.roundToPx()) } else Modifier)
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

/** Toggles [value] in this selection. Returns an updated set. Callers: ProgramFieldEditor. */
private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

/** Shows [label] (String) in [palette] (ArtPalette) with an optional [icon] (ImageVector?).
 * Returns Unit. Callers: ProgramTags.
 */
@Composable
private fun ProgramTag(label: String, palette: ArtPalette, icon: ImageVector? = null) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    Surface(shape = MaterialTheme.shapes.small, color = if (dark) palette.ground else palette.glint,
        contentColor = if (dark) palette.glint else palette.ground) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}
