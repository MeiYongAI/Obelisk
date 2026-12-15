package com.mitahv.mobile

import android.content.res.Resources
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.i18n.ProvideLocalizedText
import com.mitahv.mobile.i18n.ProvideGameTextScope
import com.mitahv.mobile.model.*
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AbilitiesScreenTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val Resources.chinese get() = configuration.locales[0].language == "zh"
    private val url = HvRoute.Abilities.url(HvWorld.Persistent)
    private val unlock = NativeAction(url, fields = listOf("unlock_ability" to "1"), label = "解锁")
    private val upgrade = unlock.copy(label = "升级")
    private val trees = listOf("general", "onehanded", "dualwield", "niten", "staff", "cloth")
    private val categories = trees.mapIndexed { index, id ->
        CharacterSectionLink("Cat $index", NativeAction(url.newBuilder().addQueryParameter("tree", id).build(), "GET", label = id),
            selected = false, abilityTreeId = id)
    }
    private fun row(id: String, learned: Int, action: NativeAction? = null, req: CharacterAbilityUpgradeRequirements? = null): CharacterSectionRow {
        val tiers = (1..2).map { CharacterAbilityTier(it, if (it <= learned) CharacterAbilityTierState.Acquired else CharacterAbilityTierState.Locked) }
        return CharacterSectionRow("Ability $id", actions = listOfNotNull(action), ability = CharacterAbilityInfo(id, "r", learned > 0,
            upgradeCost = if (action != null) "1 AP" else "", tiers = tiers, description = "Inspect only", upgradeRequirements = req))
    }
    private fun page(index: Int = 0, learned: Int = 0) = CharacterSectionsPage(HvRoute.Abilities,
        summary = listOf("ABILITY POINTS: 3", "MASTERY POINTS: 1"),
        navigation = categories.mapIndexed { i, link -> if (index == i) link.copy(selected = true, action = null) else link },
        groups = listOf(CharacterSectionGroup("", listOf(row("1", learned, if (learned == 0) unlock else upgrade), row("2", 2),
            row("3", 0, req = CharacterAbilityUpgradeRequirements(10, 5, 4, 3)), row("4", 1)))))

    /**
     * Mounts a skill fixture and supplies the resources used by this activity's language configuration.
     * @receiver [ActivityScenario] hosting the skill screen in [MainActivity].
     * @param content Composable skill screen for the test.
     * @return [Resources] used by the activity to render the fixture's labels.
     * Callers: AbilitiesScreenTest.
     */
    private fun ActivityScenario<MainActivity>.showSkills(content: @Composable () -> Unit): Resources {
        lateinit var resources: Resources
        onActivity { activity ->
            resources = activity.resources
            activity.setContent { ProvideLocalizedText { MaterialTheme { Box(Modifier.safeDrawingPadding()) { content() } } } }
        }
        return resources
    }

    /**
     * Checks that inspecting a skill preserves points and an explicit tap submits the current server action.
     * Parameters: None.
     * @return [Unit]. Fails on an unexpected action, missing cost or enabled action during a pending request.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun inspectWithoutSpendingAndAdvanceFromTheListOnlyOnServerAction() {
        val page = mutableStateOf(page())
        val busy = mutableStateOf(false)
        val calls = CopyOnWriteArrayList<NativeAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(page.value, busy.value, { calls += it; busy.value = true }, loadTree = { page.value })
            }
            find(resources.getString(R.string.ability_ui_rank, 2, 2))
            val blocked = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            assertFalse(nodes(blocked).any { it.text?.lines()?.any { text -> text in listOf("0/2", "1/2", "2/2") } == true })
            assertFalse(nodes(blocked).any { it.text?.contains(resources.getString(R.string.ability_ui_need_level, 10)) == true ||
                it.text?.contains(resources.getString(R.string.ability_ui_need_points, 2)) == true })
            click("Ability 3")
            find(resources.getString(R.string.ability_ui_player_level, 10), exact = false)
            find(resources.getString(R.string.ability_ui_point_cost, "5"), exact = false)
            click(resources.getString(R.string.game_ui_close))
            click("Ability 1")
            find("Inspect only"); click(resources.getString(R.string.game_ui_close)); assertTrue(calls.isEmpty())
            val cost = resources.getString(R.string.ability_ui_point_cost, "1")
            val first = "Ability 1, ${if (resources.chinese) "解锁" else "Unlock"} · $cost"
            val next = if (resources.chinese) "升级" else "Upgrade"
            click(first)
            await("disabled action while awaiting response") { !control(first).isEnabled }
            assertEquals(listOf(unlock), calls.toList())
            scenario.onActivity {
                val skill = row("1", 1, upgrade, CharacterAbilityUpgradeRequirements(10, 1, 10, 3))
                page.value = page(learned = 1).copy(groups = listOf(CharacterSectionGroup("", listOf(skill))))
                busy.value = false
            }
            find(resources.getString(R.string.ability_ui_rank, 1, 2))
            click("Ability 1")
            find(cost, exact = false)
            find(next)
            val dialog = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            assertEquals(1, nodes(dialog).count { node -> node.isVisibleToUser &&
                listOfNotNull(node.text, node.contentDescription).any { cost in it.toString() } })
            click(next)
            await("upgrade") { calls.toList() == listOf(unlock, upgrade) }
        }
    }

    @Test fun showsCategoriesTogetherAndReturnsFromTheSimulatorWithoutReloading() {
        val reads = CopyOnWriteArrayList<String>()
        val initial = page().let { it.copy(navigation = it.navigation.take(2)) }
        val other = page(1).copy(groups = listOf(CharacterSectionGroup("", listOf(row("5", 1)))))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(initial, false, { fail("Browsing must not submit actions") }, loadTree = { url ->
                    reads += requireNotNull(url.queryParameter("tree"))
                    other
                })
            }
            find("Ability 1")
            find("Cat 1")
            find("Ability 5")
            find(resources.getString(R.string.ability_ui_balance_ap, "3"))
            val root = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            find(resources.getString(R.string.ability_ui_balance_mp, "1"))
            assertFalse(control(resources.getString(R.string.ability_ui_slots)).isEnabled)
            assertFalse(control(resources.getString(R.string.ability_ui_reset_all)).isEnabled)
            val removedTabs = listOf(R.string.ability_ui_learn, R.string.ability_ui_upgrades)
                .map { resources.getString(it) }
            assertFalse(nodes(root).any { it.text?.toString() in removedTabs })
            click(resources.getString(R.string.ability_sim_title))
            find(resources.getString(R.string.ability_sim_back))
            instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            find("Ability 1")
            find("Ability 5")
            assertEquals(listOf("onehanded"), reads.toList())
        }
    }

    @Test fun simulatorUsesSkillPageNamesInCategoriesPresetsAndRanks() {
        val skill = row("1101", 1).copy(title = "HP Tank")
        val initial = page().copy(navigation = listOf(categories.first().copy(
            label = abilityTreeName("general"), selected = true, action = null)),
            groups = listOf(CharacterSectionGroup("", listOf(skill))))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                ProvideGameTextScope(url.toString()) {
                    AbilitiesScreen(initial, false, { fail("Simulation must not submit actions") },
                        loadTree = { error("Unexpected category read") })
                }
            }
            val general = if (resources.chinese) "常规" else "General"
            val hp = if (resources.chinese) "生命值增幅" else "HP Tank"
            val oneHanded = if (resources.chinese) "单手" else "One-handed"
            find(general)
            find(hp)
            click(resources.getString(R.string.ability_sim_title))
            find(general)
            find(hp)
            click(if (resources.chinese) "当前流派" else "Current Set")
            click(oneHanded)
            click(resources.getString(R.string.ability_sim_table))
            click("0")
            find(resources.getString(R.string.ability_sim_rank, hp, 1))
        }
    }

    @Test fun advanceUpdatesTheReturnedCategoryAndUsesItsBalanceAcrossLoadedSkills() {
        val calls = CopyOnWriteArrayList<NativeAction>()
        val reads = CopyOnWriteArrayList<String>()
        val first = row("1", 0, unlock)
        fun tree(index: Int, skill: CharacterSectionRow, points: Int) = page(index).let {
            it.copy(summary = listOf("Ability Points: $points"), navigation = it.navigation.take(2),
                groups = listOf(CharacterSectionGroup("", listOf(skill))))
        }
        val secondUnlock = unlock.copy(url = requireNotNull(categories[1].action).url, fields = listOf("unlock_ability" to "5"))
        val before = tree(1, row("5", 0, secondUnlock), 1)
        val after = tree(1, row("5", 1, secondUnlock.copy(label = "升级")), 0)
        val state = mutableStateOf(tree(0, first, 1))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(state.value, false, { action -> calls += action; state.value = after },
                    responseRevision = 7, loadTree = { url -> reads += requireNotNull(url.queryParameter("tree")); before })
            }
            val cost = resources.getString(R.string.ability_ui_point_cost, "1")
            val unlockLabel = if (resources.chinese) "解锁" else "Unlock"
            val upgradeLabel = if (resources.chinese) "升级" else "Upgrade"
            click("Ability 5, $unlockLabel · $cost")
            find(resources.getString(R.string.ability_ui_balance_ap, "0"))
            click("Ability 5")
            find(cost)
            assertFalse(control(upgradeLabel).isEnabled)
            click(resources.getString(R.string.game_ui_close))
            val blockedLabel = "Ability 1, $unlockLabel · $cost"
            assertFalse(control(blockedLabel).isEnabled)
            val bounds = android.graphics.Rect().also(control(blockedLabel)::getBoundsInScreen)
            instrument.uiAutomation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}").use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
            }
            click("Ability 1")
            find("Inspect only")
            assertFalse(control(unlockLabel).isEnabled)
            assertEquals(listOf(secondUnlock), calls.toList())
            assertEquals(listOf("onehanded"), reads.toList())
        }
    }

    /** Checks overlapping reads, ordered display and reuse of completed categories when the first read is slow.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun slowCategoryDoesNotBlockOtherReadsOrRestartThem() {
        val reads = CopyOnWriteArrayList<String>()
        val gates = trees.associateWith { CompletableDeferred<Unit>() }
        val initial = page().copy(groups = listOf(CharacterSectionGroup("", listOf(row("1", 0, unlock)))))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.showSkills {
                AbilitiesScreen(initial, false, { fail("Browsing must not submit actions") }, loadTree = { url ->
                    val id = requireNotNull(url.queryParameter("tree"))
                    reads += id
                    gates.getValue(id).await()
                    val index = trees.indexOf(id)
                    page(index).copy(groups = listOf(CharacterSectionGroup("", listOf(row((index + 1).toString(), 0)))))
                })
            }
            find("Ability 1")
            await("three concurrent category reads") { reads.size >= 3 }
            assertEquals(trees.slice(1..3), reads.toList())
            gates.getValue("dualwield").complete(Unit)
            find("Ability 3")
            await("next queued category") { reads.size >= 4 }
            assertEquals(trees.slice(1..4), reads.toList())
            gates.values.forEach { it.complete(Unit) }
            await("all categories started") { reads.size >= trees.size - 1 }
            val first = android.graphics.Rect().also { find("Ability 2").getBoundsInScreen(it) }
            val second = android.graphics.Rect().also { find("Ability 3").getBoundsInScreen(it) }
            assertTrue(first.top < second.top)
            assertEquals(trees.drop(1), reads.toList())
        }
    }

    /** Verifies that submitting a change cancels both active and queued reads for the old page.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun submittingStopsCategoryReadsUntilTheNewPageIsReady() {
        val busy = mutableStateOf(false)
        val current = mutableStateOf(page())
        val reads = CopyOnWriteArrayList<String>()
        val stopped = CopyOnWriteArrayList<String>()
        val gate = CompletableDeferred<Unit>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(current.value, busy.value, { busy.value = true }, loadTree = { url ->
                    val id = requireNotNull(url.queryParameter("tree"))
                    reads += id
                    try { gate.await() } finally { stopped += id }
                    page(trees.indexOf(id)).copy(groups = listOf(CharacterSectionGroup("", listOf(row("5", 0)))))
                })
            }
            await("initial category reads") { reads.size >= 3 }
            val cost = resources.getString(R.string.ability_ui_point_cost, "1")
            click("Ability 1, ${if (resources.chinese) "解锁" else "Unlock"} · $cost")
            await("cancellation of active reads") { stopped.size >= 3 }
            assertEquals(trees.slice(1..3), reads.toList())
            scenario.onActivity {
                current.value = page(learned = 1).let { it.copy(navigation = it.navigation.take(2)) }
                gate.complete(Unit)
                busy.value = false
            }
            find("Ability 5")
            assertEquals(trees.slice(1..3) + "onehanded", reads.toList())
        }
    }

    @Test fun failedCategoryCanRetryWhileOtherSkillsStayAvailable() {
        val reads = CopyOnWriteArrayList<String>()
        val busy = mutableStateOf(false)
        val calls = CopyOnWriteArrayList<NativeAction>()
        val initial = page().let { it.copy(navigation = it.navigation.take(3),
            groups = listOf(CharacterSectionGroup("", listOf(row("1", 0, unlock))))) }
        val otherAction = upgrade.copy(url = requireNotNull(categories[1].action).url, fields = listOf("unlock_ability" to "5"))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(initial, busy.value, { calls += it; busy.value = true }, loadTree = { url ->
                    val id = requireNotNull(url.queryParameter("tree"))
                    reads += id
                    if (id == "onehanded" && reads.count { it == id } == 1) throw java.io.IOException()
                    val skill = if (id == "onehanded") row("5", 1, otherAction).let {
                        it.copy(ability = it.ability!!.copy(equippedSlotIds = listOf("101")))
                    } else row("6", 2)
                    page(trees.indexOf(id)).copy(groups = listOf(CharacterSectionGroup("", listOf(skill))))
                })
            }
            find("Ability 6")
            click(resources.getString(R.string.app_retry))
            find("Ability 5")
            click("Ability 5")
            find("Inspect only")
            click(resources.getString(R.string.game_ui_close))
            assertTrue(calls.isEmpty())
            val cost = resources.getString(R.string.ability_ui_point_cost, "1")
            val label = "Ability 5, ${if (resources.chinese) "升级" else "Upgrade"} · $cost"
            click(label)
            await("cross-category action is disabled during submission") { !control(label).isEnabled }
            assertEquals(listOf(otherAction), calls.toList())
            assertEquals(listOf("onehanded", "dualwield", "onehanded"), reads.toList())
        }
    }

    /**
     * Verifies that the list offers only compatible slots and submits the chosen slot's form once.
     * Parameters: None.
     * @return [Unit]. Fails if browsing submits an action or the chosen slot and skill differ.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun assignLearnedSkillFromListOnlyAfterSelectingAnotherCompatibleSlot() {
        val learned = row("1", 1, upgrade)
        val equipped = row("7", 2).let {
            it.copy(ability = requireNotNull(it.ability).copy(equippedSlotIds = listOf("101")))
        }
        /**
         * Constructs an unlocked slot with the equip option offered by its server form.
         * @param id String identifying the submitted slot.
         * @param name String displayed in the slot tile.
         * @param choice String identifying the skill selectable in this slot.
         * @param occupant String naming the equipped skill, or empty for an open slot.
         * @param family String identifying the slot group shown in the slots tab.
         * @return [CharacterSectionRow] containing the slot and its form.
         * Callers: AbilitiesScreenTest.assignLearnedSkillFromListOnlyAfterSelectingAnotherCompatibleSlot.
         */
        fun slot(id: String, name: String, choice: String, occupant: String = "", family: String = "r"): CharacterSectionRow {
            val action = NativeAction(url, fields = listOf("equip_slot" to id), label = "装入")
            val option = CharacterFieldOption(choice, "Ability $choice")
            val field = CharacterSectionField("equip_ability", "Ability", if (occupant.isEmpty()) "" else choice,
                CharacterFieldKind.Choice, listOf(option))
            return CharacterSectionRow("Slot $name", form = CharacterSectionForm(name, action, listOf(field)),
                abilitySlot = CharacterAbilitySlotInfo(id, family, true, occupant))
        }
        val fixture = page().let { it.copy(navigation = it.navigation.take(2),
            groups = listOf(CharacterSectionGroup("", listOf(slot("101", "I", "9"), slot("103", "III", "2", family = "g"))))) }
        val locked = CharacterSectionRow("Slot IV", detail = "Unlock Cost: 2 Mastery Points",
            actions = listOf(NativeAction(url, fields = listOf("unlock_slot" to "104"), label = "解锁")),
            abilitySlot = CharacterAbilitySlotInfo("104", "r", false, ""))
        val other = page(1).copy(groups = listOf(CharacterSectionGroup("", listOf(
            learned, equipped, slot("101", "I", "1", equipped.title), slot("102", "II", "1"), slot("103", "III", "2", family = "g"),
            locked,
        ))))
        val calls = CopyOnWriteArrayList<NativeAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(fixture, false, { calls += it }, loadTree = { other })
            }
            val assign = resources.getString(R.string.ability_ui_assign_named, learned.title)
            click(equipped.title)
            find("Inspect only")
            val detail = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            assertEquals(1, nodes(detail).count { it.isVisibleToUser && it.isClickable && it.isEnabled })
            click(resources.getString(R.string.game_ui_close))
            click(assign)
            find(resources.getString(R.string.ability_ui_choose_slot))
            assertTrue(control("I").isEnabled)
            assertTrue(control("II").isEnabled)
            val dialog = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            val visibleText = nodes(dialog).filter { it.isVisibleToUser }.mapNotNull { it.text?.toString() }.toList()
            assertFalse(visibleText.any { equipped.title in it || learned.title in it || "III" in it.lines() })
            click("IV")
            find(resources.getString(R.string.ability_ui_slot_price, "2"))
            assertFalse(control(if (resources.chinese) "解锁" else "Unlock").isEnabled)
            click(resources.getString(R.string.game_ui_close))
            find(resources.getString(R.string.ability_ui_choose_slot))
            click(resources.getString(R.string.game_ui_close))
            find(assign)
            assertTrue(calls.isEmpty())
            click(assign)
            click("II")
            val expected = NativeAction(url, fields = listOf("equip_slot" to "102", "equip_ability" to "1"), label = "装入")
            await("selected equip action") { calls.toList() == listOf(expected) }
        }
    }

    /**
     * Checks an equipped skill can be upgraded directly in its category and updates after the response.
     * Parameters: None.
     * @return [Unit]. Fails on an unexpected read, write, or stale upgrade.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun equippedUpgradeFromAnotherTreeSpendsOnlyOnTapAndRefreshesAfterTheResponse() {
        val key = "Other ability"
        val slot = CharacterSectionRow("Major 1", abilitySlot = CharacterAbilitySlotInfo("101", "r", true, key, mayUpgrade = true))
        val initial = page().let { it.copy(navigation = it.navigation.take(2), groups = it.groups + CharacterSectionGroup("Slots", listOf(slot))) }
        val equipped = row("1", 1, upgrade).let { it.copy(title = key, ability = it.ability!!.copy(equippedSlotIds = listOf("101"))) }
        val other = page(1).copy(groups = listOf(CharacterSectionGroup("Other", listOf(equipped))))
        val state = mutableStateOf(initial); val busy = mutableStateOf(false); val calls = CopyOnWriteArrayList<NativeAction>()
        val reads = CopyOnWriteArrayList<okhttp3.HttpUrl>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(state.value, busy.value, { calls += it; busy.value = true }, loadTree = { url ->
                    reads += url
                    other
                })
            }
            find("Ability 1")
            find(key)
            find(resources.getString(R.string.inventory_ui_equipped))
            assertEquals(listOf(requireNotNull(categories[1].action).url), reads.toList())
            assertTrue(calls.isEmpty())
            val cost = resources.getString(R.string.ability_ui_point_cost, "1")
            click("$key, ${if (resources.chinese) "升级" else "Upgrade"} · $cost"); await("exact upgrade") { calls.toList() == listOf(upgrade) }
            val maxed = row("1", 2).let { it.copy(title = key, ability = it.ability!!.copy(equippedSlotIds = listOf("101"))) }
            scenario.onActivity {
                state.value = other.copy(groups = listOf(CharacterSectionGroup("Other", listOf(maxed))), navigation = other.navigation.take(2))
                busy.value = false
            }
            find(key)
            await("equipped skill no longer offers an upgrade") {
                val root = instrument.uiAutomation.rootInActiveWindow ?: return@await false
                nodes(root).none { it.contentDescription?.startsWith("$key,") == true }
            }
            assertEquals(1, calls.size)
        }
    }

    @Test fun unequipFromSkillDetailsAndUnlockFromTheToolbar() {
        val calls = CopyOnWriteArrayList<NativeAction>()
        val remove = NativeAction(url, fields = listOf("equip_slot" to "101", "equip_ability" to "0"), label = "清空")
        val unlockSlot = NativeAction(url, fields = listOf("unlock_slot" to "103"), label = "解锁")
        fun slot(id: String, numeral: String, unlocked: Boolean, skill: String, actions: List<NativeAction>) =
            CharacterSectionRow("Slot $numeral", actions = actions, abilitySlot = CharacterAbilitySlotInfo(id, "r", unlocked, skill))
        val occupied = slot("101", "I", true, "HP Tank", listOf(remove))
        val empty = slot("102", "II", true, "", emptyList())
        val locked = slot("103", "III", false, "", listOf(unlockSlot)).copy(detail = "Unlock Cost: 1 Mastery Point")
        val skill = row("1", 2).let { it.copy(ability = it.ability!!.copy(equippedSlotIds = listOf("101"))) }
        val fixture = page().let { it.copy(navigation = it.navigation.take(1),
            groups = listOf(CharacterSectionGroup("", listOf(skill, occupied.copy(abilitySlot = occupied.abilitySlot!!.copy(equippedName = skill.title)), empty, locked)))) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(fixture, false, { calls += it }, loadTree = { error("Unexpected category read") })
            }
            click(skill.title)
            val unequip = resources.getString(R.string.equipment_ui_unequip)
            find(unequip)
            val dialog = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            assertEquals(2, nodes(dialog).count { it.isVisibleToUser && it.isEnabled && it.isClickable })
            click(resources.getString(R.string.game_ui_close))
            assertTrue(calls.isEmpty())
            click(skill.title)
            click(unequip)
            await("unequip slot 101") { calls.toList() == listOf(remove) }
            click(resources.getString(R.string.ability_ui_slots))
            find(resources.getString(R.string.ability_ui_major))
            val balance = resources.getString(R.string.ability_ui_balance_mp, "1")
            val grid = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            assertFalse(nodes(grid).any { it.text?.toString() == balance })
            assertTrue(control("I").isEnabled)
            assertFalse(control("II").isEnabled)
            click("III")
            find(resources.getString(R.string.ability_ui_slot_price, "1"))
            click(if (resources.chinese) "解锁" else "Unlock")
            await("unlock slot 103") { calls.toList() == listOf(remove, unlockSlot) }
        }
    }

    @Test fun slotOverviewRemovesTheSelectedSkillAndStaysOpenWithAllSlotsUnlocked() {
        val remove = NativeAction(url, fields = listOf("equip_slot" to "201", "equip_ability" to "0"), label = "清空")
        val occupied = CharacterSectionRow("Slot II", actions = listOf(remove),
            abilitySlot = CharacterAbilitySlotInfo("201", "g", true, "Ability 5"))
        val empty = CharacterSectionRow("Slot I", abilitySlot = CharacterAbilitySlotInfo("101", "r", true, ""))
        val cleared = occupied.copy(actions = emptyList(), abilitySlot = occupied.abilitySlot!!.copy(equippedName = ""))
        fun fixture(slot: CharacterSectionRow) = page().let {
            it.copy(navigation = it.navigation.take(1), groups = listOf(CharacterSectionGroup("", listOf(empty, slot))))
        }
        val state = mutableStateOf(fixture(occupied))
        val calls = CopyOnWriteArrayList<NativeAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(state.value, false, { calls += it; state.value = fixture(cleared) },
                    loadTree = { error("Opening slots should not reload categories") })
            }
            val slots = resources.getString(R.string.ability_ui_slots)
            click(slots)
            find(resources.getString(R.string.ability_ui_major))
            find(resources.getString(R.string.ability_ui_supportive))
            assertFalse(control("I").isEnabled)
            click("II")
            find("Ability 5")
            assertTrue(calls.isEmpty())
            click(resources.getString(R.string.equipment_ui_unequip))
            await("cleared slot in the same grid") { calls.toList() == listOf(remove) && !control("II").isEnabled }
            click(resources.getString(R.string.game_ui_close))
            click(slots)
            assertFalse(control("II").isEnabled)
        }
    }

    @Test fun replacingAnEquippedSkillKeepsOtherCategoriesAndOnlyReadsSlotFormsOnDemand() {
        val reads = CopyOnWriteArrayList<String>()
        val calls = CopyOnWriteArrayList<NativeAction>()
        val skillIds = listOf("1", "5", "7")
        fun tree(index: Int, occupant: String): CharacterSectionsPage {
            val id = skillIds[index]
            val skill = row(id, 2).let {
                it.copy(ability = it.ability!!.copy(equippedSlotIds = if (id == occupant) listOf("101") else emptyList()))
            }
            val link = requireNotNull(categories[index].action)
            val equip = NativeAction(link.url, fields = listOf("equip_slot" to "101"), label = "装入")
            val field = CharacterSectionField("equip_ability", "Ability", "", CharacterFieldKind.Choice,
                listOf(CharacterFieldOption(id, skill.title)))
            val slot = CharacterSectionRow("Slot I", abilitySlot = CharacterAbilitySlotInfo("101", "r", true, "Ability $occupant"),
                form = CharacterSectionForm("Slot I", equip, listOf(field)))
            return page(index).let { it.copy(navigation = it.navigation.take(3), groups = listOf(CharacterSectionGroup("", listOf(skill, slot)))) }
        }
        val current = mutableStateOf(tree(0, "1"))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val resources = scenario.showSkills {
                AbilitiesScreen(current.value, false, { action ->
                    val response = tree(1, "5")
                    assertTrue(response.hasAbilityActionResult(action))
                    calls += action
                    current.value = response
                }, loadTree = { url ->
                    val id = requireNotNull(url.queryParameter("tree"))
                    reads += id
                    tree(trees.indexOf(id), if (calls.isEmpty()) "1" else "5")
                }, responseRevision = 9)
            }
            find("Ability 7")
            click(resources.getString(R.string.ability_ui_assign_named, "Ability 5"))
            click("I")
            val assignPrevious = resources.getString(R.string.ability_ui_assign_named, "Ability 1")
            find(assignPrevious)
            find("Ability 7")
            assertEquals(listOf("onehanded", "dualwield"), reads.toList())
            assertEquals(listOf("equip_slot" to "101", "equip_ability" to "5"), calls.single().fields)
            click(assignPrevious)
            find("I")
            find("Ability 5", exact = false)
            assertEquals(listOf("onehanded", "dualwield", "general"), reads.toList())
            click(resources.getString(R.string.game_ui_close))
            assertEquals(1, calls.size)
        }
    }

    private fun nodes(n: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(n); for (i in 0 until n.childCount) n.getChild(i)?.let { yieldAll(nodes(it)) }
    }
    private fun await(label: String, check: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + 6000
        do { if (check()) return; SystemClock.sleep(60) } while (SystemClock.elapsedRealtime() < until)
        fail("Missing $label among " + instrument.uiAutomation.rootInActiveWindow?.let { root -> nodes(root).mapNotNull { it.text ?: it.contentDescription }.toList() })
    }
    private fun find(label: String, exact: Boolean = true, clickable: Boolean = false): AccessibilityNodeInfo {
        var result: AccessibilityNodeInfo? = null
        await(label) {
            // The server response can update both text and its clickable parent in place under the same virtual IDs.
            if (android.os.Build.VERSION.SDK_INT >= 34) instrument.uiAutomation.clearCache()
            result = instrument.uiAutomation.rootInActiveWindow?.let { root -> nodes(root).filter { node ->
                node.isVisibleToUser && listOfNotNull(node.text, node.contentDescription).any { value ->
                    if (exact) value.toString().lines().contains(label) else label in value.toString()
                }
            }.mapNotNull { node ->
                if (clickable) generateSequence(node) { it.parent }.firstOrNull { it.isClickable } else node
            }.firstOrNull() }
            result != null
        }
        return requireNotNull(result)
    }
    private fun control(label: String): AccessibilityNodeInfo = find(label, clickable = true)
    private fun click(label: String) = await("click $label") {
        val node = control(label)
        node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }
}
