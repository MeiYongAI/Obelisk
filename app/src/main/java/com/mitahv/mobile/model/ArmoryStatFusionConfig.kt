package com.mitahv.mobile.model

/** Server-provided fusion rolls and costs; no stat or price formula is inferred locally. */
data class ArmoryStatFusionConfig(
    val targetName: String,
    val balance: Long?,
    val candidates: List<ArmoryStatFusionCandidate>,
) {
    private fun selected(values: Map<String, String>) = candidates.filter {
        values["eqids[]:${it.id}"] == it.id
    }

    /** Checks the chosen donor, the binding for each roll, and all additional costs.
     * @param values Map of equipment keys to selected IDs. @return String? blocking reason.
     * Callers: BazaarSectionsForm.validationError and ArmoryAdvancedActionsParserTest.
     */
    fun validationError(values: Map<String, String>): String? {
        val chosen = selected(values)
        if (chosen.isEmpty()) return "请选择要牺牲的装备"
        if (chosen.size != 1) return "每次只能牺牲一件装备"
        val candidate = chosen.single()
        if (balance == null) return "未取得 Credits 余额，请重新加载"
        if (candidate.credits > balance) return "Credits 不足（需要 ${candidate.credits} C，持有 $balance C）"
        for (stat in candidate.stats) {
            if (stat.bindingId !in candidate.bindings) return "未取得 ${stat.label} 的融合材料，请重新加载"
        }
        candidate.shortages.firstOrNull()?.let { return "${it.name} 不足（需要 ${it.required}，持有 ${it.owned}）" }
        return null
    }

    /** Summarizes the irreversible operation after reviewing all stat and material rows.
     * @param values Map of equipment keys to selected IDs. @return String identifying the exact source and target.
     * Callers: BazaarSectionsForm.submit.
     */
    fun confirmation(values: Map<String, String>): String {
        val candidate = selected(values).singleOrNull() ?: return ""
        return listOf("牺牲装备：${candidate.name}", "该装备将永久销毁，无法恢复。", "融合至：$targetName",
            "Base Stat Rolls：+${candidate.totalBoost}", "Credits：%,d".format(java.util.Locale.US, candidate.credits)).joinToString("\n")
    }
}

data class ArmoryStatFusionCandidate(
    val id: String,
    val name: String,
    val credits: Long,
    val stats: List<ArmoryStatFusionStat>,
    val materials: List<ArmoryStatFusionMaterial>,
) {
    val totalBoost: Int = stats.sumOf { it.boost }
    val bindings = materials.associateBy { it.id }
    val additionalCosts = materials.filter { material -> stats.none { it.bindingId == material.id } }
    val shortages = (stats.mapNotNull { bindings[it.bindingId] } + additionalCosts).distinctBy { it.id }
        .filter { it.owned < it.required }
}

data class ArmoryStatFusionStat(val label: String, val value: Int, val boost: Int, val bindingId: String)
data class ArmoryStatFusionMaterial(val id: String, val name: String, val required: Long, val owned: Long)
