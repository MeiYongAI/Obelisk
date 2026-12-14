package com.mitahv.mobile.model

internal data class ShrineOrder(val item: String, val type: String, val slot: String, val count: Long)

internal fun NativeAction.shrineField(name: String) = fields.firstOrNull { it.first == name }?.second

internal suspend fun runShrineBatch(initial: BazaarSectionsPage, order: ShrineOrder,
    shouldStop: () -> Boolean, onCompleted: (Long) -> Unit,
    submit: suspend (NativeAction) -> BazaarSectionsPage?) {
    fun BazaarSectionsPage.entry() = sections.firstOrNull { it.title == HvRoute.Shrine.label }
        ?.entries?.firstOrNull { it.key == order.item }
    var page = initial
    val cost = initial.entry()?.offering?.perOffering ?: return
    var completed = 0L
    while (page.route == HvRoute.Shrine && completed < order.count && !shouldStop()) {
        val entry = page.entry() ?: return
        val stock = entry.offering ?: return
        if (!entry.enabled || stock.perOffering != cost || order.count - completed > stock.maximum) return
        val action = (entry.choices + listOfNotNull(entry.action)).singleOrNull {
            it.method == "POST" && it.shrineField("select_item") == order.item &&
                it.shrineField("select_reward_type") == order.type && it.shrineField("select_reward_slot") == order.slot
        } ?: return
        // Resolve each POST from the returned form, including its current hidden fields.
        page = submit(action) ?: return
        if (page.route != HvRoute.Shrine || page.sections.none { it.title == HvRoute.Shrine.label }) return
        val remaining = page.entry()?.offering?.owned ?: 0L
        if (remaining != stock.owned - cost) return
        onCompleted(++completed)
    }
}
