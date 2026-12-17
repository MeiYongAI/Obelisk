package com.mitahv.mobile.data

/** 数量保留千分位；未写明数量的单件不额外显示 ×1。 */
internal data class BattleStack(val name: String, val quantity: String?)

private const val STACK = """(?:an? |(five|\d[\d,]*)[x×]? )?\[\s*(?:(\d[\d,]*)[x×]\s*)?([^\[\]]+)]"""
private val stackPattern = Regex(STACK, RegexOption.IGNORE_CASE)
private val dropPattern = Regex("""\b(?:dropped|received|obtain(?:ed)?|gain|found|Bonus!|gives(?: you)?|salvages it into) $STACK""")

/** 统一读取括号内外的数量，保留物品原名用于统计、翻译与选图。
 * @receiver 匹配到的物品栈。@return 物品名和可选数量。Callers: battleStack、battleDrops。
 */
private fun MatchResult.stack(): BattleStack {
    val count = groups[1]?.value ?: groups[2]?.value
    return BattleStack(groupValues[3].trim(), if (count.equals("five", ignoreCase = true)) "5" else count)
}

/** 解析译文规则圈定的单个奖励。
 * @param text 含方括号的原始片段。@return 非道具片段返回 null。Callers: HvTextTranslator.ScopedTranslator.render。
 */
internal fun battleStack(text: String): BattleStack? = stackPattern.matchEntire(text)?.stack()

/** 只从掉落或奖励动词之后提取物品，避免把角色名中的方括号当成掉落。
 * @param line 原始战斗日志。@return 按原文排列的物品。Callers: BattleTotals.record、battleLogItem。
 */
internal fun battleDrops(line: String): Sequence<BattleStack> = dropPattern.findAll(line).map { it.stack() }
