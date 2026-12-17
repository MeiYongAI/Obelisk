package com.mitahv.mobile.data

import android.content.SharedPreferences
import com.google.gson.Gson
import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.EquippedHand
import com.mitahv.mobile.model.HvRoute

/** 同一账号、站点和世界的当前穿戴。配置匹配和战斗面板共用同一次确认结果。 */
internal data class BattleLoadout(val persona: Int?, val set: Int? = null, val equipment: BattleEquipment? = null) {
    val slot: BattleSlot? get() = if (persona != null && set != null) BattleSlot(persona, set) else null
}

/** 只保存角色概况和装备页确认的当前状态，战斗期间只读。 */
internal class BattleLoadoutStore(private val preferences: SharedPreferences) {
    private val json = Gson()
    var current = preferences.getString("active", null)?.let { json.fromJson(it, BattleLoadout::class.java) }
        ?: BattleLoadout(null)
        private set

    /** 确认人格发生切换时，解除上一人格的套装和装备关联。
     * @param id String，角色页返回的人格编号。
     * @return Unit。Callers: ObeliskApp.displayPage。
     */
    fun confirmPersona(id: String) {
        val persona = id.toIntOrNull()?.takeIf { it > 0 } ?: return
        if (persona != current.persona) save(BattleLoadout(persona))
    }

    /** 接收当前穿戴概览，忽略候选列表和缺少槽位的局部响应。
     * @param page CharacterSectionsPage，已确认的装备页面。
     * @return Unit。Callers: ObeliskApp 的角色概况、displayPage、装备字典补全及 updateCharacter。
     */
    fun confirmEquipment(page: CharacterSectionsPage) {
        if (page.route != HvRoute.Equipment || page.equipmentSelection) return
        val set = page.activeEquipmentSet?.takeIf { it > 0 } ?: current.set
        val previous = current.equipment.takeIf { set == current.set }
        val gear = page.battleEquipment?.takeIf { it.main != null && it.off != null }
        val confirmed = if (gear != null && previous != null) gear.copy(
            main = gear.main.withKnownName(previous.main), off = gear.off.withKnownName(previous.off)
        ) else gear ?: previous
        save(BattleLoadout(current.persona, set, confirmed))
    }

    /** 同一装备的简略页面可能只显示自定义名称，保留已确认的武器原名。
     * @param previous EquippedHand?，该槽位已保存的武器。
     * @return EquippedHand?，按照装备编号核对后的武器。Callers: confirmEquipment。
     */
    private fun EquippedHand?.withKnownName(previous: EquippedHand?): EquippedHand? {
        if (this == null || empty || id == null || id != previous?.id) return this
        return if (base == null && previous.base != null) previous else this
    }

    /** 一次写入有变化的穿戴记录。
     * @param next BattleLoadout，当前世界的新状态。
     * @return Unit。Callers: confirmPersona、confirmEquipment。
     */
    private fun save(next: BattleLoadout) {
        if (next == current) return
        current = next
        preferences.edit().putString("active", json.toJson(next)).apply()
    }
}
