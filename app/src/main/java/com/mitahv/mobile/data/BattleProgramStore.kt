package com.mitahv.mobile.data

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.util.UUID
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
 * Callers: BattleProgramLibrary.write, BattleProgramScreen's state saver and BattleProgramFile.encode.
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
 * Callers: readPrograms, BattleProgramFile.decode and catalog replay tests.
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

/** 从独立配置库或待迁移文件读取完整配置。损坏项不参与选择。
 * @param prefs SharedPreferences 配置来源。@return List<BattleProgram> 可编辑的配置。
 * Callers: BattleProgramLibrary、migratePrograms。
 */
private fun readPrograms(prefs: SharedPreferences): List<BattleProgram> {
    val rows = JSONArray(prefs.getString("programs", "[]"))
    return (0 until rows.length()).mapNotNull { index ->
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
}

/** 每个账号在各世界分别保存匹配表和手动选择，不持有配置副本。 */
internal data class ProgramSelection(val bindings: Map<BindingScope, String> = emptyMap(), val manual: String? = null) {
    /** 剔除已删除或没有规则的配置引用。
     * @param usable Set<String> 可应用的编号。@return ProgramSelection 有效选择。Callers: BattleProgramLibrary。
     */
    fun retain(usable: Set<String>) = ProgramSelection(bindings.filterValues { it in usable }, manual?.takeIf { it in usable })
}

/** 同一份文件多次导入会产生不同的本地编号。比较时保留规则顺序、标签和画布布局，名称由合并时单独核对。
 * @receiver BattleProgram 待比较配置。无参数。@return JsonObject 配置内容。Callers: mergePrograms。
 */
private fun BattleProgram.contentKey() = record().let { row ->
    row.remove("id")
    row.remove("name")
    val blocks = row.getJSONArray("blocks")
    for (index in 0 until blocks.length()) blocks.getJSONObject(index).remove("id")
    com.google.gson.JsonParser.parseString(row.toString()).asJsonObject
}

/** 为共享库生成不重名的显示名称。
 * @receiver Set<String> 已占用的名称。@param base String 原名。@return String 可用名称。
 * Callers: mergePrograms、BattleProgramStore.availableName。
 */
private fun Set<String>.uniqueName(base: String): String {
    return generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base ($it)" }.first { it !in this }
}

/** 合并来源配置并重映射该来源的全部选择。只在不同来源之间合并相同配置。
 * @receiver MutableList<BattleProgram> 共享库工作副本。@param source ProgramBackup 一份独立的配置和选择。
 * @return ProgramSelection 使用共享编号的选择。Callers: migratePrograms、BattleProgramLibrary.restore。
 */
private fun MutableList<BattleProgram>.mergePrograms(source: ProgramBackup): ProgramSelection {
    val byContent = groupBy { it.contentKey() }
    val names = mapTo(mutableSetOf()) { it.name }
    val existingIds = mapTo(mutableSetOf()) { it.id }
    val used = mutableSetOf<String>()
    val ids = mutableMapOf<String, String>()
    for (program in source.programs) {
        val candidates = byContent[program.contentKey()].orEmpty().filterNot { it.id in used }
        // 仅识别名称冲突时由本库生成的编号，重复恢复不会继续追加副本。
        val same = candidates.firstOrNull { it.id == program.id && it.name == program.name }
            ?: candidates.firstOrNull { it.name == program.name }
            ?: candidates.firstOrNull { candidate ->
                val suffix = candidate.name.removePrefix("${program.name} (").removeSuffix(")").toIntOrNull()
                program.name in names && suffix != null && suffix >= 2 && candidate.name == "${program.name} ($suffix)"
            }
        val id = if (same != null) same.id else {
            val fresh = if (program.id in existingIds) UUID.randomUUID().toString() else program.id
            val name = names.uniqueName(program.name)
            add(program.copy(id = fresh, name = name))
            existingIds += fresh
            names += name
            fresh
        }
        used += id
        ids[program.id] = id
    }
    return ProgramSelection(source.bindings.mapValues { ids.getValue(it.value) }, source.manual?.let(ids::getValue))
}

/** 人格与套装编号只在所属账号、世界内有意义。 */
internal data class ProgramScope(val member: String, val world: HvWorld) {
    init { require(member.isNotBlank()) }
    val key get() = "selection.${world.name}.$member"
}

/** 共享规则内容，按账号和世界保存独立选择。 */
internal class BattleProgramLibrary(private val prefs: SharedPreferences) {
    var programs by mutableStateOf(readPrograms(prefs))
        private set
    private var selections by mutableStateOf(readSelections())
    private val views = mutableMapOf<ProgramScope, BattleProgramStore>()

    /** 读取所有已保存的选择，以便删除配置时一并清理其他账号的引用。无参数。
     * @return Map<ProgramScope, ProgramSelection> 有效选择。Callers: 初始化。
     */
    private fun readSelections(): Map<ProgramScope, ProgramSelection> {
        val usable = usableIds(programs)
        return buildMap {
            for ((key, value) in prefs.all) {
                if (!key.startsWith("selection.")) continue
                val (_, world, member) = key.split('.', limit = 3)
                val row = JSONObject(value as String)
                val bindings = row.getJSONArray("bindings").sceneAssignments()
                val manual = if (row.has("manual")) row.getString("manual") else null
                put(ProgramScope(member, HvWorld.valueOf(world)), ProgramSelection(bindings, manual).retain(usable))
            }
        }
    }

    /** 返回共享库的账号与世界视图。@param member String 账号。@param world HvWorld 目标世界。
     * @return BattleProgramStore 当前作用域的配置入口。Callers: ObeliskApp、BattleProgramScreenTest、GiftStatisticsTest。
     */
    operator fun get(member: String, world: HvWorld): BattleProgramStore {
        val scope = ProgramScope(member, world)
        return views.getOrPut(scope) { BattleProgramStore(this, scope) }
    }

    /** 获取应用状态。@param scope ProgramScope 账号和世界。@return ProgramSelection 选择快照。
     * Callers: BattleProgramStore、write。
     */
    fun selection(scope: ProgramScope) = selections[scope] ?: ProgramSelection()

    /** 收集可应用配置。@param items List<BattleProgram> 配置。@return Set<String> 编号。Callers: readSelections、write、select。 */
    private fun usableIds(items: List<BattleProgram>) = items.filter { it.canApply }.mapTo(mutableSetOf()) { it.id }

    /** 仅更新指定账号和世界的选择。@param scope ProgramScope 账号和世界。@param value ProgramSelection 已确认的选择。
     * @return Unit。Callers: BattleProgramStore.saveBindings、BattleProgramStore.applyManually。
     */
    fun select(scope: ProgramScope, value: ProgramSelection) {
        require(value.retain(usableIds(programs)) == value)
        write(programs, selections + (scope to value))
    }

    /** 合并备份，仅替换目标账号勾选世界的选择。@param member String 备份所属账号。
     * @param sources Map<HvWorld, ProgramBackup> 已校验的备份。@return Unit。Callers: BackupStore.restore。
     */
    fun restore(member: String, sources: Map<HvWorld, ProgramBackup>) {
        val next = programs.toMutableList()
        val restored = sources.mapKeys { ProgramScope(member, it.key) }.mapValues { next.mergePrograms(it.value) }
        write(next, selections + restored)
    }

    /** 将规则与所有账号的有效引用作为一次编辑写入。配置集合键同时标识迁移已完成。
     * @param next List<BattleProgram> 新配置。@param choices Map<ProgramScope, ProgramSelection> 各账号与世界的选择。
     * @return Unit。Callers: select、restore、migratePrograms、BattleProgramStore.save、BattleProgramStore.remove。
     */
    fun write(next: List<BattleProgram>, choices: Map<ProgramScope, ProgramSelection> = selections) {
        val usable = usableIds(next)
        val retained = choices.mapValues { it.value.retain(usable) }
        val edit = prefs.edit()
        if (next !== programs || !prefs.contains("programs")) edit.putString("programs", JSONArray(next.map { it.record() }).toString())
        for ((scope, value) in retained) {
            if (value == selection(scope)) continue
            if (value.manual == null && value.bindings.isEmpty()) edit.remove(scope.key)
            else edit.putString(scope.key, JSONObject().put("bindings", value.bindings.bindingRecords())
                .put("manual", value.manual).toString())
        }
        edit.apply()
        programs = next
        selections = retained
    }
}

/** 发现本应用私有目录中按账号和世界分开的配置文件。只在共享库首次创建时执行。
 * @param context Context 应用上下文。@param member String 首次升级时的当前账号。
 * @return BattleProgramLibrary 本机配置库。Callers: ObeliskApp。
 */
internal fun openBattlePrograms(context: Context, member: String): BattleProgramLibrary {
    val prefs = context.getSharedPreferences("battle-program-library", Context.MODE_PRIVATE)
    val library = BattleProgramLibrary(prefs)
    if (!prefs.contains("programs")) {
        val directory = File(context.dataDir, "shared_prefs")
        val files = if (directory.exists()) checkNotNull(directory.listFiles()) else emptyArray()
        migratePrograms(context, library, files.toList(), member)
    }
    return library
}

/** 合并配置时优先保留当前账号的配置名称，所有选择均按来源账号与世界重映射。
 * @param context Context 本机私有存储。@param library BattleProgramLibrary 新建配置库。
 * @param files List<File> 待识别的偏好文件。@param member String 当前账号。
 * @return Unit。Callers: openBattlePrograms、BattleProgramScreenTest。
 */
internal fun migratePrograms(context: Context, library: BattleProgramLibrary, files: List<File>, member: String) {
    val pattern = Regex("""battle-blocks-(.+)-(Persistent|Isekai)\.xml(?:\.bak)?""")
    val sources = files.mapNotNull { file -> pattern.matchEntire(file.name)?.let { file to it.groupValues } }
        .sortedWith(compareByDescending<Pair<File, List<String>>> { it.second[1] == member }
            .thenByDescending { it.first.lastModified() }.thenBy { it.first.name })
        .distinctBy { it.second[1] to it.second[2] }
    val programs = mutableListOf<BattleProgram>()
    val selections = mutableMapOf<ProgramScope, ProgramSelection>()
    for ((_, parts) in sources) {
        val world = HvWorld.valueOf(parts[2])
        val prefs = context.getSharedPreferences("battle-blocks-${parts[1]}-${world.name}", Context.MODE_PRIVATE)
        val items = readPrograms(prefs)
        val cells = if (prefs.contains("sceneBindings")) "sceneBindings" else "bindings"
        val state = ProgramSelection(JSONArray(prefs.getString(cells, "[]")).sceneAssignments(), prefs.getString("manual", null))
            .retain(items.filter { it.canApply }.mapTo(mutableSetOf()) { it.id })
        val mapped = programs.mergePrograms(ProgramBackup(items, state.bindings, state.manual))
        selections[ProgramScope(parts[1], world)] = mapped
    }
    library.write(programs, selections)
}

/** 共享配置库在指定账号和世界的操作入口。 */
internal class BattleProgramStore(val shared: BattleProgramLibrary, val scope: ProgramScope) {
    val programs: List<BattleProgram> get() = shared.programs
    private val selection get() = shared.selection(scope)
    val bindings get() = selection.bindings
    val manualId get() = selection.manual
    val manualProgram: BattleProgram? get() = programs.find { it.id == manualId }
    val needsEquipmentDetails get() = programs.any { it.readsEquipment && (it.id == manualId || it.id in bindings.values) }

    /** 手动优先，否则只匹配当前世界的准确场景。@param slot BattleSlot? 人格与套装。@param scene BattleScene? 场景。
     * @return BattleProgram? 本次应用的配置。Callers: ObeliskApp、BattleProgramScreenTest。
     */
    fun forBattle(slot: BattleSlot?, scene: BattleScene?): BattleProgram? {
        if (manualId != null) return manualProgram
        if (slot == null || scene == null || scene == BattleScene.General) return null
        val id = bindings[BindingScope(slot, scene)] ?: return null
        return programs.first { it.id == id }
    }

    /** 保存当前账号在此世界的匹配表。@param assignments Map<BindingScope, String> 场景与编号。
     * @return Unit。Callers: BattleBindingsScreen、OverviewHeader。
     */
    fun saveBindings(assignments: Map<BindingScope, String>) = shared.select(scope, selection.copy(bindings = assignments.toMap()))

    /** 设置当前账号在此世界的手动选择。@param id String? 为空时恢复自动匹配。@return Unit。Callers: BattleProgramScreen。 */
    fun applyManually(id: String?) = shared.select(scope, selection.copy(manual = id))

    /** 获取可用名称。@param base String 请求名称。@return String 本机唯一名称。Callers: BattleProgramScreen。 */
    fun availableName(base: String) = programs.mapTo(mutableSetOf()) { it.name }.uniqueName(base)

    /** 保存共享配置。@param program BattleProgram 编辑结果。@return Unit。Callers: BattleProgramScreen。 */
    fun save(program: BattleProgram) {
        require(program.canSave && program.id.isNotBlank())
        val next = if (programs.any { it.id == program.id }) programs.map { if (it.id == program.id) program else it }
            else programs + program
        shared.write(next)
    }

    /** 删除共享配置及所有账号和世界中的引用。@param id String 配置编号。@return Unit。Callers: BattleProgramScreen。 */
    fun remove(id: String) = shared.write(programs.filterNot { it.id == id })
}
