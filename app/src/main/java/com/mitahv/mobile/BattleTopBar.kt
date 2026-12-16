package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import com.mitahv.mobile.data.BattleJournal
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Displays the battle title and its compact action controls.
 *
 * @param onRefresh Reloads the current battle page.
 * @param refreshEnabled Whether refreshing is currently safe.
 * @param onOpenEquipmentLink Opens equipment URL entry.
 * @param overlayEnabled Whether floating battle controls are enabled.
 * @param onToggleOverlay Starts or stops the floating battle service.
 * @param journal BattleJournal? providing the current world’s battle history.
 * @param titleRes Int localized title of the active battle or verification page.
 * @param onCancelFaceCheck (() -> Unit)? Cancels an active check shown in place of the title.
 * @return Unit. Renders the battle toolbar.
 * Callers: BattleScreens.kt:BattleSessionScreen, BattleProgramScreenTest.battleFieldKeepsCommandsAndUsesLocalizedGameArt.
 */
@Composable
internal fun BattleTopBar(onRefresh: () -> Unit, refreshEnabled: Boolean,
    overlayEnabled: Boolean, onToggleOverlay: () -> Unit,
    onOpenEquipmentLink: () -> Unit, journal: BattleJournal? = null, titleRes: Int = R.string.hv_settings_battle,
    onCancelFaceCheck: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onCancelFaceCheck == null) {
            Text(stringResource(titleRes), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Icon(Icons.Filled.Visibility, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.face_presence_waiting), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = onCancelFaceCheck, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(stringResource(R.string.app_cancel), maxLines = 1)
            }
        }
        IconToggleButton(checked = overlayEnabled, onCheckedChange = { onToggleOverlay() }, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.PictureInPictureAlt,
                stringResource(if (overlayEnabled) R.string.battle_overlay_disable else R.string.battle_overlay_enable))
        }
        GameActionMenu(journal, onOpenEquipmentLink, refreshEnabled, onRefresh)
    }
    HorizontalDivider()
}
