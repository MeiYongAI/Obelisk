package com.mitahv.mobile.data

/** Decodes only literal arguments of known HV tooltip calls; never evaluates JavaScript. */
internal object BattleTooltipParser {
    private fun callPattern(function: String) = Regex("(?:^|;)\\s*battle\\.${Regex.escape(function)}\\s*\\(")
    private val tooltipCalls = listOf("set_infopane_spell", "set_infopane_effect", "set_infopane_item")
        .associateWith(::callPattern)
    private val numericLiteral = Regex("-?\\d+(?:\\.\\d+)?")

    /** Reads literal arguments, allocating a decoding buffer only for quoted strings with escapes.
     * @param source String containing the inline event handler.
     * @param function String identifying the expected game tooltip call.
     * @return List<String>? decoded literals, or null for an absent or unsupported call.
     * Callers: BattlePageParser.items, actionOption, effects and BattleTooltipParserTest.
     */
    fun arguments(source: String, function: String): List<String>? {
        val start = (tooltipCalls[function] ?: callPattern(function)).find(source)?.range?.last?.plus(1)
            ?: return null
        val result = mutableListOf<String>()
        var index = start
        while (index < source.length) {
            while (index < source.length && source[index].isWhitespace()) index++
            if (index >= source.length) return null
            val quote = source[index]
            if (quote == '\'' || quote == '"') {
                var begin = ++index
                var decoded: StringBuilder? = null
                while (index < source.length && source[index] != quote) {
                    if (source[index++] != '\\') continue
                    if (index >= source.length) return null
                    val buffer = decoded ?: StringBuilder().also { decoded = it }
                    buffer.append(source, begin, index - 1)
                    when (val escaped = source[index++]) {
                        'n' -> buffer.append('\n')
                        'r' -> buffer.append('\r')
                        't' -> buffer.append('\t')
                        '\\', '\'', '"' -> buffer.append(escaped)
                        else -> return null
                    }
                    begin = index
                }
                if (index >= source.length) return null
                result += decoded?.append(source, begin, index)?.toString() ?: source.substring(begin, index)
                index++
            } else {
                val begin = index
                while (index < source.length && source[index] != ',' && source[index] != ')') index++
                val literal = source.substring(begin, index).trim()
                if (!numericLiteral.matches(literal)) return null
                result += literal
            }
            while (index < source.length && source[index].isWhitespace()) index++
            if (index >= source.length) return null
            when (source[index++]) {
                ')' -> return result
                ',' -> Unit
                else -> return null
            }
        }
        return null
    }
}
