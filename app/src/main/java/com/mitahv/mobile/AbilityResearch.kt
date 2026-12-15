package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.CharacterSectionLink
import com.mitahv.mobile.model.CharacterSectionRow
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.NativeAction
import java.io.IOException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl

internal data class CachedAbilityTree(val page: CharacterSectionsPage, val staleSlotForms: Boolean = false, val needsSkillRead: Boolean = false)

/** A targeted response contains the updated skill or the slot the player selected. */
internal fun CharacterSectionsPage.hasAbilityActionResult(action: NativeAction): Boolean {
    val fields = action.fields.toMap()
    val skill = fields["unlock_ability"] ?: fields["reset_ability"]
    val slot = fields["equip_slot"] ?: fields["unlock_slot"]
    return groups.any { group -> group.rows.any { row ->
        (skill != null && row.ability?.id == skill) || (slot != null && row.abilitySlot?.id == slot)
    } }
}

/** Keep category rows visible while applying the server's skill and slot changes. */
internal class AbilityCatalog(private val page: CharacterSectionsPage, private val cached: SnapshotStateMap<String, CachedAbilityTree>) {
    val links = page.navigation.ifEmpty {
        listOf(CharacterSectionLink("", null, selected = true))
    }
    val currentId = links.firstOrNull { it.selected }?.abilityTreeId.orEmpty()
    val failures = mutableStateMapOf<String, Boolean>()
    private val categoryReads = Semaphore(3)

    fun tree(id: String?): CharacterSectionsPage? = if (id == currentId) page else cached[id]?.page

    fun needsSlotRead(id: String) = id != currentId && cached[id]?.staleSlotForms == true

    fun needsSkillRead(id: String?) = tree(id) == null || id != currentId && cached[id]?.needsSkillRead == true

    fun retainCurrent() {
        if (cached[currentId]?.page == page) return
        val rows = page.groups.flatMap { it.rows }
        val skills = rows.filter { it.ability != null }.associateBy { it.ability!!.id }
        val slots = rows.mapNotNull { it.abilitySlot }.associateBy { it.id }
        val equipped = slots.values.filter { it.unlocked && it.equippedName.isNotBlank() }
            .groupBy({ it.family to it.equippedName }, { it.id })
        for ((id, snapshot) in cached.toMap()) {
            if (id == currentId) continue
            val other = snapshot.page
            val oldSlots = other.groups.flatMap { it.rows }.mapNotNull { it.abilitySlot }
            val slotsChanged = slots.isNotEmpty() && (oldSlots.size != slots.size || oldSlots.any {
                val latest = slots[it.id]
                latest == null || latest.unlocked != it.unlocked || latest.equippedName != it.equippedName
            })
            var staleForms = snapshot.staleSlotForms || slotsChanged
            var refreshSkills = snapshot.needsSkillRead
            val oldPoints = other.abilityPoints
            val newPoints = page.abilityPoints
            val groups = other.groups.map { group ->
                group.copy(rows = group.rows.map { row ->
                    val ability = row.ability
                    val shared = skills[ability?.id]
                    val required = ability?.upgradeRequirements
                    if (shared == null && oldPoints != null && newPoints != null && required != null &&
                        oldPoints < required.requiredAbilityPoints && required.requiredAbilityPoints <= newPoints &&
                        required.levelMet != false && row.actions.none { ("unlock_ability" to ability.id) in it.fields }) {
                        refreshSkills = true
                    }
                    when {
                        ability == null -> row
                        shared != null && shared.title == row.title -> {
                            if (shared.ability?.acquired != ability.acquired) staleForms = true
                            shared
                        }
                        slots.isNotEmpty() -> row.copy(ability = ability.copy(equippedSlotIds = equipped[ability.family to row.title].orEmpty()))
                        else -> row
                    }
                })
            }
            cached[id] = CachedAbilityTree(other.copy(groups = groups, summary = page.summary), staleForms, refreshSkills)
        }
        cached[currentId] = CachedAbilityTree(page)
    }

    /** Reads a missing category when capacity is available, leaving failed categories open for retry.
     * @param link CharacterSectionLink for a readable skill category.
     * @param load Suspends to fetch a CharacterSectionsPage for the supplied HttpUrl.
     * @return Unit. Callers: AbilityResearchList.
     */
    suspend fun read(link: CharacterSectionLink, load: suspend (HttpUrl) -> CharacterSectionsPage) {
        val id = requireNotNull(link.abilityTreeId)
        categoryReads.withPermit {
            if (!needsSkillRead(id)) return@withPermit
            try {
                fetch(id, requireNotNull(link.action).url, load)
            } catch (_: IOException) {
                failures[id] = true
            } catch (_: IllegalArgumentException) {
                failures[id] = true
            }
        }
    }

    suspend fun refreshSlots(id: String, load: suspend (HttpUrl) -> CharacterSectionsPage) {
        val url = requireNotNull(links.firstOrNull { it.abilityTreeId == id }?.action?.takeIf { it.method == "GET" }?.url)
        fetch(id, url, load)
    }

    private suspend fun fetch(id: String, url: HttpUrl, load: suspend (HttpUrl) -> CharacterSectionsPage): CharacterSectionsPage {
        val response = load(url)
        require(response.navigation.any { it.abilityTreeId == id && it.selected })
        cached[id] = CachedAbilityTree(response)
        failures.remove(id)
        return response
    }
}

/** Displays skill categories in game order while independent reads complete in the background.
 * @param page CharacterSectionsPage containing the active category and notices.
 * @param catalog AbilityCatalog retaining the category snapshots for this screen.
 * @param canRead Boolean permitting category reads while no page update is pending.
 * @param load Suspends to fetch a CharacterSectionsPage for the supplied HttpUrl.
 * @param skill Composable rendering a category ID and its CharacterSectionRow.
 * @return Unit. Callers: AbilitiesScreen.kt:AbilitiesScreen.
 */
@Composable
internal fun AbilityResearchList(
    page: CharacterSectionsPage,
    catalog: AbilityCatalog,
    canRead: Boolean,
    load: suspend (HttpUrl) -> CharacterSectionsPage,
    skill: @Composable (String, CharacterSectionRow) -> Unit,
) {
    val pending = catalog.links.filter {
        it.action?.method == "GET" && catalog.needsSkillRead(it.abilityTreeId) && it.abilityTreeId !in catalog.failures
    }
    // Keep other reads alive when a category finishes and leaves the queue.
    if (canRead) pending.forEach { link ->
        key(link.abilityTreeId) {
            LaunchedEffect(catalog) { catalog.read(link, load) }
        }
    }
    val next = pending.firstOrNull()
    LazyColumn(Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp).withPageBottom()) {
        if (page.notices.isNotEmpty()) item(key = "notices") { AbilityNotices(page) }
        catalog.links.forEach { link ->
            val id = link.abilityTreeId.orEmpty()
            val tree = catalog.tree(id)
            val failed = id in catalog.failures
            if (tree == null && !failed && link != next && link.action != null) return@forEach
            item(key = "category:$id") {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (link.label.isNotBlank()) Text(messageText(link.label), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    if (failed) TextButton(onClick = { catalog.failures.remove(id) }, enabled = canRead) {
                        Text(stringResource(R.string.app_retry))
                    } else if (tree == null && next == link && canRead) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
            }
            val rows = tree?.groups?.flatMap { it.rows }?.filter { it.ability != null }.orEmpty()
            if (rows.isEmpty() && (tree != null || link.action == null)) item(key = "empty:$id") {
                Text(stringResource(R.string.ability_ui_empty), Modifier.padding(bottom = 8.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            items(rows, key = { "$id:${requireNotNull(it.ability).id}" }) { row -> skill(id, row) }
        }
    }
}
