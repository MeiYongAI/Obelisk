package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*

/** Shows a single donor, the permanent loss, all shortages and each roll beside its binding.
 * @param form BazaarSectionsForm containing the original hidden controls and safety confirmations.
 * @param fusion ArmoryStatFusionConfig with the target name and credit balance.
 * @param donor ArmoryStatFusionCandidate selected on the current equipment list.
 * @param busy Boolean preventing submission during a pending request.
 * @param onDismiss () -> Unit returning to the list. @param onSubmit (NativeAction) -> Unit opening the two safety checks.
 * @return Unit. Callers: ArmoryEquipmentList.
 */
@Composable
internal fun ArmoryFusionReview(form: BazaarSectionsForm, fusion: ArmoryStatFusionConfig,
    donor: ArmoryStatFusionCandidate, busy: Boolean, onDismiss: () -> Unit, onSubmit: (NativeAction) -> Unit) {
    val values = mapOf("eqids[]:${donor.id}" to donor.id)
    val action = form.actions.single()
    val error = form.validationError(action, values)
    val colors = MaterialTheme.colorScheme
    val balance = fusion.balance
    val missingCredits = balance != null && balance < donor.credits
    ArmorySheet(stringResource(R.string.armory_fusion_preview), onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(stringResource(R.string.armory_fusion_donor), style = MaterialTheme.typography.labelMedium, color = colors.error)
                        EquipmentNameText(donor.name, style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.armory_fusion_destroy), style = MaterialTheme.typography.bodySmall, color = colors.error)
                        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant)
                        Text(stringResource(R.string.armory_fusion_target), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                        EquipmentNameText(fusion.targetName, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.armory_fusion_boost, donor.totalBoost), Modifier.weight(1f),
                            color = colors.primary, style = MaterialTheme.typography.titleSmall)
                        Text("${gameNumber(donor.credits)} C", style = MaterialTheme.typography.titleSmall,
                            color = if (missingCredits) colors.error else colors.onSurface)
                    }
                    if (missingCredits) Text(stringResource(R.string.armory_fusion_missing,
                        "${gameNumber(donor.credits - requireNotNull(balance))} C"), color = colors.error,
                        style = MaterialTheme.typography.bodyMedium)
                    donor.shortages.forEach { material ->
                        Text(stringResource(R.string.armory_fusion_missing,
                            "${messageText(material.name)} × ${material.required - material.owned}"),
                            color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (error != null && !missingCredits && donor.shortages.isEmpty()) {
                        Text(messageText(error), color = colors.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            items(donor.stats) { stat ->
                Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(messageText(stat.label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text("${stat.value} → ${stat.value + stat.boost}", style = MaterialTheme.typography.bodyMedium)
                            Text("+${stat.boost}", color = colors.primary, style = MaterialTheme.typography.titleSmall)
                        }
                        donor.bindings[stat.bindingId]?.let { FusionMaterial(it) }
                    }
                }
            }
            items(donor.additionalCosts) { material ->
                Box(Modifier.fillMaxWidth().padding(12.dp)) { FusionMaterial(material) }
            }
        }
        Button(onClick = { onSubmit(form.submit(action, values)) }, enabled = !busy && error == null,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).heightIn(min = 48.dp)) {
            Text(messageText(action.label))
        }
    }
}

/** Compares required and owned amounts without including either number in the localized item name.
 * @param material ArmoryStatFusionMaterial for an attribute or additional cost.
 * @return Unit. Callers: ArmoryFusionReview.
 */
@Composable
private fun FusionMaterial(material: ArmoryStatFusionMaterial) {
    val colors = MaterialTheme.colorScheme
    val color = if (material.owned < material.required) colors.error else colors.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (material.name in itemSprites) ItemArtwork(material.name, "", Modifier.size(22.dp))
        Text(messageText(material.name), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = color)
        Text(stringResource(R.string.armory_fusion_cost, gameNumber(material.required), gameNumber(material.owned)),
            style = MaterialTheme.typography.labelMedium, color = color)
    }
}
