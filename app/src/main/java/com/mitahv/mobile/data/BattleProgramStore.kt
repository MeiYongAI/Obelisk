package com.mitahv.mobile.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.model.HvWorld

/** Encodes this BattleProgram's author tags and rules with stable keys. No arguments. Returns a JSONObject.
 * Callers: BattleProgramStore.persist, BattleProgramScreen's state saver and BattleProgramFile.encode.
 */
internal fun BattleProgram.record(): JSONObject = JSONObject().put("id", id).put("name", name)
    .put("worldTags", JSONArray(HvWorld.entries.filter { it in worldTags }.map { it.name }))
    .put("buildTags", JSONArray(BattleEquipment.builds.filter { it in buildTags }))
    .put("sceneTags", JSONArray(BattleScene.entries.filter { it in sceneTags }.map { it.name }))
    .put("variables", JSONObject().also { groups -> variables.forEach { (key, vars) ->
        groups.put(key, JSONObject().put("values", JSONArray(vars.values.map {
            JSONObject().put("scope", it.scope).put("name", it.name).put("value", it.expr.source())
        })).put("guards", JSONArray(vars.guards.map { it.source() })))
    } })
    .put("blocks", JSONArray().also { rows ->
        blocks.forEach { block ->
            val tests = JSONArray()
            block.conditions.forEach { tests.put(JSONArray().put(it.reading.name).put(it.comparison.name).put(it.value)) }
            val layout = if (block.layout.isEmpty()) null else JSONArray().also { entries ->
                block.layout.forEach { (index, shift) -> entries.put(JSONArray().put(index).put(shift.x.toDouble()).put(shift.y.toDouble())) }
            }
            rows.put(JSONObject().put("id", block.id).put("layout", layout).put("conditions", tests).put("enabled", block.enabled)
                .put("move", block.move.name).put("choice", block.choice).put("aim", block.aim.name)
                .put("group", block.group).put("when", block.fields.condition.source())
                .put("target", block.fields.target?.source()).put("scores", JSONArray(block.fields.scores.map { it.source() }))
                .put("reason", block.fields.reason).put("scope", block.fields.build).put("scene", block.fields.scene?.name))
        }
    })

/** Reads a complete [record] (JSONObject). Returns a BattleProgram with a name and all three tag groups.
 * Callers: BattleProgramStore initialization, BattleProgramFile.decode and catalog replay tests.
 */
internal fun readProgram(record: JSONObject): BattleProgram = readProgramDraft(record).also { require(it.canSave) }

/** Restores [record] (JSONObject) including unfinished fields. Returns the editable BattleProgram.
 * Callers: readProgram, BattleProgramScreen's state saver and BattleProgramTest.
 */
internal fun readProgramDraft(record: JSONObject): BattleProgram {
    val rows = record.getJSONArray("blocks")
    val variables = mutableMapOf<String, RuleVariables>()
    val groups = record.getJSONObject("variables")
    groups.keys().forEach { key ->
        val group = groups.getJSONObject(key)
        val entries = group.getJSONArray("values")
        val names = mutableSetOf<String>()
        val registers = mutableSetOf<String>()
        val values = List(entries.length()) { i ->
            val entry = entries.getJSONObject(i)
            val scope = entry.getString("scope")
            val name = entry.getString("name")
            require(scope in setOf("let","wave","fight","slotvar") && name.matches(variableNamePattern) &&
                name !in names && name !in TacticSyntax.fields && name !in setOf("and","or","not"))
            if (scope != "let") registers += name
            val expr = TacticFormula(entry.getString("value"),names,registers).parse()
            names += name
            TacticValue(scope,name,expr)
        }
        val guards = group.getJSONArray("guards")
        variables[key] = RuleVariables(values, List(guards.length()) { i -> TacticFormula(guards.getString(i),names,registers).parse() })
    }
    val blocks = mutableListOf<RuleBlock>()
    for (i in 0 until rows.length()) {
        val row = rows.getJSONObject(i)
        val enabled = if (row.has("enabled")) row.get("enabled") else true
        require(enabled is Boolean)
        val tests = row.getJSONArray("conditions")
        val group = row.getString("group")
        val vars = variables[group] ?: emptyVariables
        val scores = row.getJSONArray("scores")
        val fields = RuleFields(vars.parse(row.getString("when")),
            row.optString("target").takeIf { it.isNotEmpty() }?.let(vars::parse),
            List(scores.length()) { vars.parse(scores.getString(it)) },
            row.optString("scope").takeIf { it.isNotEmpty() },
            row.optString("scene").takeIf { it.isNotEmpty() }?.let(BattleScene::valueOf), row.getString("reason"))
        val layout = buildMap {
            if (row.has("layout")) {
                val entries = row.getJSONArray("layout")
                for (j in 0 until entries.length()) {
                    val entry = entries.getJSONArray(j)
                    val index = entry.getInt(0)
                    require(index >= 0 && !containsKey(index))
                    put(index, NodeShift(entry.getDouble(1).toFloat(), entry.getDouble(2).toFloat()))
                }
            }
        }
        val block = RuleBlock(row.getString("id"), List(tests.length()) { j ->
            val test = tests.getJSONArray(j)
            Predicate(Reading.valueOf(test.getString(0)), Comparison.valueOf(test.getString(1)), test.getInt(2))
        }, Move.valueOf(row.getString("move")), row.getString("choice"), Aim.valueOf(row.getString("aim")), fields, group, enabled, layout)
        blocks += block
    }
    return BattleProgram(record.getString("id"), record.getString("name"), blocks, variables,
        worldTags = record.tagKeys("worldTags").map(HvWorld::valueOf).toSet(), buildTags = record.tagKeys("buildTags"),
        sceneTags = record.tagKeys("sceneTags").map(BattleScene::valueOf).toSet())
}

/** Reads author labels from the [key] (String) array in a draft or saved record.
 * Returns a Set<String> of distinct keys, rejecting duplicate entries. Callers: readProgramDraft.
 */
private fun JSONObject.tagKeys(key: String): Set<String> {
    val tags = getJSONArray(key)
    return buildSet {
        for (index in 0 until tags.length()) require(add(tags.getString(index)))
    }
}

internal val variableNamePattern = Regex("""[\p{L}_][\p{L}\p{N}_]*""")

/** Local programs for one signed-in [account] in [world], stored in [context]'s private preferences. */
internal class BattleProgramStore(context: Context, account: String, world: String) {
    private val preferences = context.getSharedPreferences("battle-blocks-${account}-${world}", Context.MODE_PRIVATE)
    var programs by mutableStateOf(JSONArray(preferences.getString("programs", "[]")).let { rows ->
        (0 until rows.length()).mapNotNull { index ->
            try {
                readProgram(rows.getJSONObject(index))
            } catch (error: JSONException) {
                android.util.Log.w("BattleProgramStore", "Rejected malformed configuration at index $index", error)
                null
            } catch (error: IllegalArgumentException) {
                android.util.Log.w("BattleProgramStore", "Rejected invalid configuration at index $index", error)
                null
            }
        }
    })
        private set
    var bindings by mutableStateOf(JSONArray(preferences.getString("sceneBindings", null)
        ?: preferences.getString("bindings", "[]")).sceneAssignments().filterValues(::canSelect))
        private set
    var manualId by mutableStateOf(preferences.getString("manual", null)?.takeIf(::canSelect))
        private set
    val manualProgram: BattleProgram? get() = programs.find { it.id == manualId }
    val needsEquipmentDetails get() = programs.any { it.readsEquipment && (it.id == manualId || it.id in bindings.values) }

    /** Checks a local program [id] (String). Returns true for a saved program with actions.
     * Callers: BattleProgramStore initialization, saveBindings and applyManually.
     */
    private fun canSelect(id: String): Boolean = programs.any { it.id == id && it.canApply }

    /** Resolves the manual override or the exact [slot] (BattleSlot?) and [scene] (BattleScene?) cell.
     * Returns a BattleProgram or null for an unknown or unassigned cell. Callers: ObeliskApp.
     */
    fun forBattle(slot: BattleSlot?, scene: BattleScene?): BattleProgram? {
        if (manualId != null) return manualProgram
        if (slot == null || scene == null || scene == BattleScene.General) return null
        val id = bindings[BindingScope(slot, scene)] ?: return null
        return programs.first { it.id == id }
    }

    /** Saves the complete [assignments] map from scene cells to usable program IDs in one edit.
     * Returns Unit. Callers: BattleBindingsScreen and OverviewHeader.
     */
    fun saveBindings(assignments: Map<BindingScope, String>) {
        require(assignments.values.all(::canSelect))
        persist(programs, assignments = assignments)
    }

    /** Applies a usable program by [id] (String?) or resumes automatic selection with null.
     * Returns Unit. Callers: BattleProgramScreen and BattleBindingsScreen.
     */
    fun applyManually(id: String?) {
        require(id == null || canSelect(id))
        persist(programs, manual = id)
    }

    /** Returns the first unused display name derived from [base]. Callers: BattleProgramScreen creation and import. */
    fun availableName(base: String): String {
        val names = programs.mapTo(mutableSetOf()) { it.name }
        return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base ($it)" }.first { it !in names }
    }

    /** Saves a named and tagged [program] (BattleProgram), clearing its selection if the final rule was removed.
     * Returns Unit. Callers: BattleProgramScreen.
     */
    fun save(program: BattleProgram) {
        require(program.canSave)
        val next = if (programs.any { it.id == program.id }) programs.map { if (it.id == program.id) program else it }
            else programs + program
        persist(next)
    }

    /** Removes [id] and its local selections. Returns Unit. Callers: BattleProgramScreen. */
    fun remove(id: String) = persist(programs.filterNot { it.id == id })

    /** Saves [next], [assignments], and the [manual] selection together. References to removed
     * or empty configurations are pruned. Returns Unit. Callers: save, remove, saveBindings, applyManually.
     */
    /** Replaces the library and its selections in a single preferences edit.
     * @param library ProgramBackup checked during preview.
     * @return Unit. Callers: BackupStore.restore.
     */
    fun replace(library: ProgramBackup) = persist(library.programs, library.bindings, library.manual)

    private fun persist(next: List<BattleProgram>, assignments: Map<BindingScope, String> = bindings,
        manual: String? = manualId) {
        val usable = next.filter { it.canApply }.mapTo(mutableSetOf()) { it.id }
        val override = manual?.takeIf(usable::contains)
        val retained = assignments.filterValues { it in usable }
        val records = JSONArray()
        next.forEach { records.put(it.record()) }
        preferences.edit().putString("programs", records.toString())
            .putString("sceneBindings", retained.bindingRecords().toString())
            .putString("manual", override).apply()
        programs = next
        bindings = retained
        manualId = override
    }
}
