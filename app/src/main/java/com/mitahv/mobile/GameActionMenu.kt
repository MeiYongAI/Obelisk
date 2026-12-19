package com.mitahv.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

/** Common toolbar menu. Dialogs remain mounted independently of the dropdown window.
 * @param onHistory 打开当前世界的统计页面。 @param onLink () -> Unit opening an equipment link.
 * @param refreshEnabled Boolean indicating safe navigation. @param onRefresh () -> Unit reloading the page.
 * @param encounters EncounterControls? for a non-combat page. @param hasDraft Boolean indicating unsaved edits.
 * @param onWallet (() -> Unit)? opening balances. @param walletEnabled Boolean indicating available wallet routes.
 * @param onMail (() -> Unit)? open inbox. @param unread String? visible count or lower bound.
 * @return Unit. Callers: MainActivity.kt:GameShell, BattleTopBar.kt:BattleTopBar.
 */
@Composable
internal fun GameActionMenu(onHistory: (() -> Unit)?, onLink: () -> Unit, refreshEnabled: Boolean, onRefresh: () -> Unit,
    encounters: EncounterControls? = null, hasDraft: Boolean = false, onWallet: (() -> Unit)? = null, walletEnabled: Boolean = false,
    onMail: (() -> Unit)? = null, unread: String? = null) {
    var expanded by remember { mutableStateOf(false) }
    var showEncounter by rememberSaveable { mutableStateOf(false) }
    val pending = encounters?.store?.history?.pending != null
    val available = stringResource(R.string.encounter_ready)
    val mailState = unread?.let { stringResource(R.string.notice_unread, it) }
    val status = listOfNotNull(available.takeIf { pending }, mailState).joinToString(", ")
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.semantics { if (status.isNotEmpty()) stateDescription = status }) {
            BadgedBox(badge = { if (status.isNotEmpty()) Badge(containerColor = MaterialTheme.colorScheme.primary) }) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.stats_menu))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (encounters != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.block_scene_encounter)) },
                leadingIcon = { Icon(Icons.Outlined.Radar, null) },
                trailingIcon = { if (pending) Badge(Modifier.semantics { stateDescription = available }) },
                onClick = { expanded = false; showEncounter = true },
            )
            if (onMail != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.notice_inbox)) },
                leadingIcon = { Icon(Icons.Filled.Email, null) },
                trailingIcon = { if (unread != null) Badge { Text(unread) } },
                onClick = { expanded = false; onMail() },
            )
            if (onWallet != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.game_ui_wallet)) }, enabled = walletEnabled,
                leadingIcon = { Icon(Icons.Filled.AccountBalanceWallet, null) }, onClick = { expanded = false; onWallet() },
            )
            if (onHistory != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.stats_title)) }, leadingIcon = { Icon(Icons.Default.BarChart, null) },
                onClick = { expanded = false; onHistory() },
            )
            DropdownMenuItem(text = { Text(stringResource(R.string.equipment_link_open)) },
                leadingIcon = { Icon(Icons.Default.Link, null) }, onClick = { expanded = false; onLink() })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(R.string.app_refresh_page)) }, enabled = refreshEnabled,
                leadingIcon = { Icon(Icons.Default.Refresh, null) }, onClick = { expanded = false; onRefresh() })
        }
    }
    if (showEncounter && encounters != null) EncounterDialog(encounters, hasDraft) { showEncounter = false }
}
