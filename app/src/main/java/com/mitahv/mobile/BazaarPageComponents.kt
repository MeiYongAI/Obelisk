package com.mitahv.mobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.i18n.LocalMessageTranslator
import com.mitahv.mobile.model.*

@Composable
internal fun MonsterStatusContent(name: String, facts: List<Pair<String, String>>,
    canRename: Boolean = false, onRename: (() -> Unit)? = null) {
    val values = facts.toMap()
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values["Slot"]?.let { Text("#$it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
                if (onRename != null) IconButton(onClick = onRename, enabled = canRename) {
                    Icon(Icons.Default.Edit, stringResource(R.string.game_ui_rename_monster), Modifier.size(18.dp))
                }
            }
            values["Level"]?.let { Text(stringResource(R.string.game_ui_level, it), style = MaterialTheme.typography.labelMedium) }
            values["Species"]?.let { Text(messageText(it), style = MaterialTheme.typography.labelMedium) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf("Hunger", "Morale").forEach { label ->
                val value = values[label] ?: return@forEach
                val percent = value.removeSuffix("%").toFloatOrNull() ?: return@forEach
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(messageText(label), style = MaterialTheme.typography.labelMedium)
                        Text(value, style = MaterialTheme.typography.labelMedium)
                    }
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth().height(3.dp))
                }
            }
        }
    }
}

/** Presents server-selected lab tabs between the monster navigation buttons.
 * @param links List<BazaarSectionsLink> destinations. @param access PageInteraction navigation permissions.
 * @param onAction (NativeAction) -> Unit opening the chosen destination. @return Unit. Callers: BazaarSectionsScreen.
 */
@Composable
internal fun MonsterNavigation(links: List<BazaarSectionsLink>, access: PageInteraction, onAction: (NativeAction) -> Unit) {
    val tabs = links.filter { it.label == "属性" || it.label == "技能" }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        links.firstOrNull { it.label == "怪物列表" }?.let { link ->
            IconButton(onClick = { onAction(link.action) }, enabled = access.allows(link.action)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, messageText(link.label))
            }
        }
        if (tabs.isNotEmpty()) MotionSegments(tabs.map { messageText(it.label) },
            tabs.indexOfFirst { it.selected }, Modifier.weight(1f), enabled = { access.allows(tabs[it].action) }) {
            if (!tabs[it].selected) onAction(tabs[it].action)
        } else Spacer(Modifier.weight(1f))
        links.filter { it.label == "上一只" || it.label == "下一只" }.forEach { link ->
            IconButton(onClick = { onAction(link.action) }, enabled = access.allows(link.action)) {
                Icon(if (link.label == "上一只") Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    messageText(link.label))
            }
        }
    }
}

@Composable
internal fun MonsterSkillEditor(skill: MonsterSkillRow, values: Map<String, String>, enabled: Boolean,
    onChange: (BazaarSectionsField, String) -> Unit) {
    val name = skill.name
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(values[name.key].orEmpty(), { if (name.maxLength == null || it.length <= name.maxLength) onChange(name, it) },
            Modifier.fillMaxWidth(), enabled = enabled, singleLine = true, label = { Text(messageText("Skill name")) },
            placeholder = { Text(LocalMessageTranslator.current.monsterSkillName(skill.defaultName)) })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MonsterSkillProperty("攻击类型", skill.attackType, skill.attackChoice, values, enabled, onChange)
            MonsterSkillProperty("伤害类型", skill.damageType, skill.damageChoice, values, enabled, onChange)
        }
        val metrics = listOfNotNull(
            skill.power.takeIf(String::isNotBlank)?.let { stringResource(R.string.monster_skill_power, it) },
            skill.cost.takeIf(String::isNotBlank)?.let { stringResource(R.string.monster_skill_cost, it) },
            skill.special.takeUnless { it.isBlank() || it.equals("None", true) || it == "无" }?.let { messageText(it) },
        )
        if (metrics.isNotEmpty()) Text(metrics.joinToString("    "), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun MonsterSkillProperty(label: String, current: String, field: BazaarSectionsField?, values: Map<String, String>,
    enabled: Boolean, onChange: (BazaarSectionsField, String) -> Unit) {
    if (field == null) {
        Text(messageText(current), style = MaterialTheme.typography.bodyMedium)
        return
    }
    var open by remember(field) { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, enabled = enabled, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(messageText(field.options.firstOrNull { it.first == values[field.key] }?.second ?: current))
            Icon(Icons.Default.ExpandMore, messageText(label), Modifier.size(16.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            field.options.forEach { (option, text) ->
                DropdownMenuItem(text = { Text(messageText(text)) }, onClick = { open = false; onChange(field, option) })
            }
        }
    }
}

@Composable
internal fun MonsterActionRow(entry: BazaarSectionsEntry, access: PageInteraction, onAction: (NativeAction) -> Unit) {
    var expanded by remember(entry) { mutableStateOf(false) }
    var details by remember(entry) { mutableStateOf(false) }
    val enabled = entry.enabled && (access.allows(entry.action) || entry.choices.any(access::allows))
    val feeding = entry.key.startsWith("feed-")
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val primary = entry.details.firstOrNull { it.first == "属性" || it.first == "等级" }
            if (!feeding) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(messageText(entry.title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                primary?.let { Text(it.second, style = MaterialTheme.typography.labelLarge) }
            }
            val secondary = entry.details.filterNot { it == primary }
            if (secondary.isNotEmpty()) {
                val facts = secondary.map { (label, value) ->
                    if (label.isBlank() || label == "水晶") messageText(value)
                    else messageText(label) + " " + messageText(value)
                }
                Text(facts.joinToString("   "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (entry.moreDetails.isNotEmpty()) IconButton(onClick = { details = true }) {
            Icon(Icons.Default.Info, stringResource(R.string.game_ui_show_details))
        }
        Box {
            if (entry.choices.isNotEmpty() || entry.key.startsWith("crystal-") || entry.key.startsWith("chaos-")) {
                TextButton(onClick = { expanded = true }, enabled = enabled) {
                    Text(stringResource(R.string.armory_detail_upgrade))
                    Icon(Icons.Default.ExpandMore, null, Modifier.size(16.dp))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    entry.choices.forEach { action ->
                        DropdownMenuItem(text = { Text(messageText(action.label)) }, enabled = access.allows(action),
                            onClick = { expanded = false; onAction(action) })
                    }
                }
            } else if (feeding) {
                TextButton(onClick = { entry.action?.let(onAction) }, enabled = enabled) {
                    Text(messageText(entry.title))
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    if (details) BazaarDetailsDialog(entry.title, entry.moreDetails) { details = false }
}

@Composable
internal fun BazaarPageNavigation(page: BazaarSectionsPage, access: PageInteraction, onAction: (NativeAction) -> Unit) {
    var menuOpen by remember(page.links) { mutableStateOf(false) }
    if (page.links.size > 6) {
        OutlinedButton(onClick = { menuOpen = true }, enabled = page.links.any { access.allows(it.action) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(messageText(page.links.firstOrNull { it.selected }?.label ?: page.links.first().label),
                Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ExpandMore, null)
        }
    } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            page.links.forEach { link ->
                FilterChip(selected = link.selected, enabled = access.allows(link.action),
                    onClick = { if (!link.selected) onAction(link.action) }, label = { Text(messageText(link.label)) })
            }
        }
    }
    if (menuOpen) {
        val links = page.links
        MobileChoiceSheet(
            title = page.route.label,
            choices = links.mapIndexed { i, link -> MobileChoice(i.toString(), link.label, access.allows(link.action)) },
            selectedValue = links.indexOfFirst { it.selected }.takeIf { it >= 0 }?.toString(),
            onSelect = { value -> links[value.toInt()].takeUnless { it.selected }?.let { onAction(it.action) } },
            onDismiss = { menuOpen = false },
        )
    }
}

/** Gives marketplace and laboratory dialogs consistent margins on phones and a bounded width on tablets.
 * @param onDismissRequest () -> Unit handling back and outside taps.
 * @param title Composable heading for the operation or item.
 * @param text Composable content with the relevant fields or details.
 * @param confirmButton Composable primary actions.
 * @param dismissButton Optional composable close or cancel action.
 * @return Unit. Callers: BazaarSectionsScreen, BazaarDetailsDialog, BazaarQuantityDialog, BazaarOperationDialog,
 * MarketPage, MarketFilterDialog, MarketFormDialog, ArmoryEquipmentList, MonsterGiftReceipt and PowerBuildEditor.
 */
@Composable
internal fun BazaarDialog(onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)? = null) {
    AlertDialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = navigationMargin).widthIn(max = 420.dp).fillMaxWidth(),
        title = title, text = text, confirmButton = confirmButton, dismissButton = dismissButton)
}

/** Edits the monster name while retaining the laboratory screen.
 * @param form BazaarSectionsForm holding operation fields and validators.
 * @param busy Boolean disabling changes during a pending request.
 * @param responseRevision Int identifying the response that supplied this draft.
 * @param onDismiss () -> Unit cancelling the edit.
 * @param onSubmit (NativeAction) -> Unit receiving a validated operation.
 * @return Unit. Callers: BazaarSectionsScreen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BazaarOperationDialog(
    form: BazaarSectionsForm,
    busy: Boolean,
    responseRevision: Int,
    onDismiss: () -> Unit,
    onSubmit: (NativeAction) -> Unit,
) {
    val initialValues = form.fields.associate { it.key to if (it.kind == "checkbox" && !it.checked) "" else it.value }
    val draft = rememberSaveable(form.key, responseRevision, saver = BazaarDraftSaver) {
        BazaarDraft(form.key, "", initialValues)
    }
    val entered = draft.values.toMap()
    BazaarDialog(
        onDismissRequest = onDismiss,
        title = { Text(messageText(form.title)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BazaarFacts(form.facts)
                form.fields.forEach { field ->
                    BazaarField(field, entered[field.key].orEmpty(), !busy) { draft.values[field.key] = it }
                }
                val errors = form.actions.map { form.validationError(it, entered) }
                if (entered != initialValues && errors.isNotEmpty() && errors.all { it != null }) Text(messageText(errors.first().orEmpty()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                form.actions.forEach { action ->
                    Button(onClick = { onSubmit(form.submit(action, entered)) },
                        enabled = !busy && form.validationError(action, entered) == null) {
                        Text(messageText(action.label))
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.game_ui_cancel)) } },
    )
}
