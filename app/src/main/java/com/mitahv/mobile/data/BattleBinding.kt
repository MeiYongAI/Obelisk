package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattleScene
import org.json.JSONArray
import org.json.JSONObject
import java.io.Serializable

/** An active persona and its numbered equipment set in a single account and world. */
internal data class BattleSlot(val personaId: Int, val equipmentSet: Int) : Serializable {
    init { require(personaId > 0 && equipmentSet > 0) }
}

/** A single cell in the local scene assignment table. General is an author tag, not an entry scene. */
internal data class BindingScope(val slot: BattleSlot, val scene: BattleScene) {
    init { require(scene != BattleScene.General) }
}

/** Encodes the receiver's exact scene assignments as a JSONArray. No arguments. Callers: BattleProgramLibrary.write and assignmentSaver. */
internal fun Map<BindingScope, String>.bindingRecords(): JSONArray = JSONArray().also { rows ->
    for ((key, program) in this) {
        rows.put(JSONObject().put("persona", key.slot.personaId).put("set", key.slot.equipmentSet)
            .put("scene", key.scene.name).put("program", program))
    }
}

/** Reads only complete, unconditional scene assignments from this JSONArray. Dropping extra constraints
 * would broaden a selection. No arguments. Returns program IDs keyed by cell. Callers: BattleProgramLibrary, migratePrograms, readWorld and assignmentSaver.
 */
internal fun JSONArray.sceneAssignments(): Map<BindingScope, String> = buildMap {
    for (index in 0 until length()) {
        val row = getJSONObject(index)
        if (row.optString("build").isNotEmpty() || row.optString("main").isNotEmpty() ||
            row.optString("off").isNotEmpty() || row.optString("school").isNotEmpty()) continue
        val persona = row.optInt("persona")
        val set = row.optInt("set")
        if (persona <= 0 || set <= 0) continue
        val scene = BattleScene.entries.find { it.name == row.optString("scene") && it != BattleScene.General } ?: continue
        put(BindingScope(BattleSlot(persona, set), scene), row.getString("program"))
    }
}
