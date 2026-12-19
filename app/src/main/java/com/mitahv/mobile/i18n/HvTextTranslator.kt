package com.mitahv.mobile.i18n

import com.mitahv.mobile.data.battleStack
import java.net.URI
import java.util.Locale
import com.google.gson.stream.JsonReader
import java.io.Reader
import java.util.concurrent.ConcurrentHashMap

/** Read the bundled catalog once. The caller owns the reader. */
class HvTextTranslator internal constructor(input: Reader, private val gameTerm: (String) -> String = { it },
    private val region: Map<String, String> = emptyMap()) {
    constructor(json: String, gameTerm: (String) -> String = { it }, region: Map<String, String> = emptyMap()) :
        this(json.reader(), gameTerm, region)

    private class Rule(
        val value: String,
        source: String,
        flags: String,
        val translatedGroups: Set<Int>,
        val actorGroups: Set<Int>,
        val compoundGroups: Set<Int>,
    ) {
        val whole = source.startsWith('^') && source.endsWith('$')
        val pattern by lazy { regex(source, flags) }
    }
    private class Term(val text: String, val value: String) {
        val normalized = key(text)
        val token = firstToken(text)
    }
    private class Group {
        var priority = 1
        val conditions = mutableListOf<Regex>()
        val routes = mutableListOf<String>()
        var battleOnly = false
        val sentences = mutableListOf<Rule>()
        private val labels = mutableListOf<Pair<String, String>>()
        val terms by lazy {
            val indexed = labels.map { (text, value) -> Term(text, value) }
            labels.clear()
            indexed
        }

        fun readRule(reader: JsonReader, region: Map<String, String>) {
            var text = ""
            var pattern = ""
            var flags = ""
            var value: String? = null
            var translated = emptySet<Int>()
            var actors = emptySet<Int>()
            var compounds = emptySet<Int>()
            reader.beginObject()
            while (reader.hasNext()) when (reader.nextName()) {
                "text" -> text = reader.nextString()
                "pattern" -> pattern = reader.nextString()
                "flags" -> flags = reader.nextString()
                "value" -> value = reader.nextString()
                "translateGroups" -> translated = reader.indices()
                "actorGroups" -> actors = reader.indices()
                "compoundGroups" -> compounds = reader.indices()
                else -> reader.skipValue()
            }
            reader.endObject()
            val raw = requireNotNull(value)
            val localized = region[raw] ?: raw
            if (text.isNotEmpty()) labels.add(text to localized)
            if (pattern.isNotEmpty()) sentences.add(Rule(localized, pattern, flags, translated, actors, compounds))
        }
    }
    private data class Span(val text: String, val translated: Boolean = false)
    private data class Translations(val text: (String) -> String, val battleLog: (String) -> String)

    private fun readGroup(reader: JsonReader): Group {
        val group = Group()
        reader.beginObject()
        while (reader.hasNext()) when (reader.nextName()) {
            "priority" -> group.priority = reader.nextInt()
            "battleOnly" -> group.battleOnly = reader.nextBoolean()
            "routes" -> reader.array { group.routes.add(reader.nextString()) }
            "rules" -> reader.array { group.readRule(reader, region) }
            "conditions" -> reader.array {
                var pattern: String? = null
                var flags = ""
                reader.beginObject()
                while (reader.hasNext()) when (reader.nextName()) {
                    "pattern" -> pattern = reader.nextString()
                    "flags" -> flags = reader.nextString()
                    else -> reader.skipValue()
                }
                reader.endObject()
                group.conditions.add(regex(requireNotNull(pattern), flags))
            }
            else -> reader.skipValue()
        }
        reader.endObject()
        return group
    }

    private val groups = buildList<Group> {
        val reader = JsonReader(input)
        reader.beginObject()
        while (reader.hasNext()) when (reader.nextName()) {
            "groups" -> reader.array { add(readGroup(reader)) }
            else -> reader.skipValue()
        }
        reader.endObject()
        sortByDescending(Group::priority) // Source order breaks equal-priority ties.
    }
    private data class Scope(val groups: List<Int>, val battle: Boolean)
    private val pageTranslations = ConcurrentHashMap<Scope, Translations>()
    private val defaultTranslation by lazy { translatorFor() }

    fun translate(text: String): String = defaultTranslation(text)

    /** Build once when the rendered page changes; never compile the dictionary per label. */
    fun translatorFor(pageUrl: String? = null, battle: Boolean = false): (String) -> String = translationsFor(pageUrl, battle).text

    fun battleLogTranslatorFor(pageUrl: String? = null): (String) -> String = translationsFor(pageUrl, true).battleLog

    private fun translationsFor(pageUrl: String?, battle: Boolean): Translations {
        val url = pageUrl ?: "https://hentaiverse.org/"
        val query = URI(url).rawQuery.orEmpty().split('&').associate {
            it.substringBefore('=') to it.substringAfter('=', "")
        }
        val route = "${query["s"].orEmpty()}/${query["ss"].orEmpty()}"
        val matching = groups.indices.filter { index ->
            val group = groups[index]
            (!group.battleOnly || battle) && when {
                group.routes.isNotEmpty() -> group.routes.any { it == route || it.endsWith("/*") && route.startsWith(it.dropLast(1)) }
                group.conditions.isNotEmpty() -> group.conditions.any { it.containsMatchIn(url) }
                else -> true
            }
        }
        return pageTranslations.computeIfAbsent(Scope(matching, battle)) {
            val scoped = ScopedTranslator(matching.map { groups[it] }, battle, gameTerm, region)
            Translations(scoped::translate, scoped::translateBattleLog)
        }
    }

    private class ScopedTranslator(groups: List<Group>, private val battle: Boolean, private val gameTerm: (String) -> String,
        private val region: Map<String, String>) {
        private val words: Map<String, String>
        private val singleLetterLabels: Map<String, String>
        private val phrases: Map<String, Lazy<Regex>>
        private val sentences = groups.flatMap { it.sentences }
        private val wholeSentences = sentences.filter(Rule::whole)

        init {
            val byText = HashMap<String, String>()
            val byLetter = HashMap<String, String>()
            val byToken = HashMap<String, MutableList<String>>()
            for (group in groups) for (term in group.terms) {
                val text = term.text
                // Attribute initials are complete, case-sensitive field labels.
                // They must not rewrite English a/I, units, or the A in N/A.
                if (text.length == 1 && text[0] in 'A'..'Z') byLetter.putIfAbsent(text, term.value)
                else if (byText.putIfAbsent(term.normalized, term.value) == null) {
                    byToken.getOrPut(term.token) { mutableListOf() }.add(text)
                }
            }
            singleLetterLabels = byLetter
            words = byText
            // Only phrases starting with the current token can match. Exact labels use words directly.
            // Compile each small set on first use, preserving the original longest-first alternatives.
            phrases = byToken.mapValues { (_, terms) ->
                lazy {
                    Regex(terms.sortedByDescending(String::length).joinToString("|") { text ->
                        val start = if (text.first().isAsciiWord()) "(?<![A-Za-z0-9_-])" else ""
                        val end = if (text.last().isAsciiWord()) "(?![A-Za-z0-9_-])" else ""
                        start + text.split(WHITESPACE).joinToString("\\s+") { Regex.escape(it) } + end
                    }, RegexOption.IGNORE_CASE)
                }
            }
        }

        /** 匹配完整句式或固定词条，避免卷轴前缀导致整句失配。
         * @param source 去除来源标记后的原文。@return 完整译文，未命中时返回 null。Callers: translate。
         */
        private fun translateWhole(source: String): String? = wholeSentences.firstNotNullOfOrNull { rule ->
            rule.pattern.matchEntire(source)?.let { render(it, rule) }
        } ?: singleLetterLabels[source.trim()] ?: words[key(source)]

        fun translate(text: String): String {
            if (text.isBlank()) return text
            val source = text.replace('\u00a0', ' ')
            if (battle) RESISTED_SUFFIX.matchEntire(source)?.let { suffix ->
                val line = suffix.groupValues[1]
                val translated = wholeSentences.firstNotNullOfOrNull { rule ->
                    rule.pattern.matchEntire(line)?.let { render(it, rule) }
                }
                if (translated != null) return translated.trimEnd('。', '.') + "（抵抗 ${suffix.groupValues[2]}%）。"
            }
            // A scroll changes the source of an effect, not its description. Only label known effects.
            if (battle && source.startsWith("(Scroll) ")) {
                val label = words["(scroll)"] ?: return text
                val description = source.substringAfter(' ').trimStart()
                return translateWhole(description)?.let { label + it } ?: text
            }
            translateWhole(source)?.let { return it }
            if ('\n' in source) return source.split('\n').joinToString("\n") { translate(it) }
            var spans = listOf(Span(source))
            for (rule in sentences) {
                spans = spans.flatMap { span ->
                    if (span.translated) listOf(span) else replaceSentence(span.text, rule)
                }
                if (spans.all { it.translated }) break
            }
            return buildString {
                for (span in spans) {
                    // Template captures (including player names) are already rendered.
                    // If a remaining phrase contains unknown prose, keep the whole line readable.
                    append(if (span.translated) span.text else translateWords(span.text) ?: return text)
                }
            }
        }

        /** Unknown log sentences may contain player names; never do fragment translation. */
        fun translateBattleLog(text: String): String {
            val source = text.replace('\u00a0', ' ').trim()
            val suffix = RESISTED_SUFFIX.matchEntire(source)
            val line = suffix?.groupValues?.get(1) ?: source
            val translated = wholeSentences.firstNotNullOfOrNull { rule ->
                rule.pattern.matchEntire(line)?.let { render(it, rule) }
            } ?: words[key(line)] ?: return text
            return if (suffix == null) translated
                else translated.trimEnd('。', '.') + "（抵抗 ${suffix.groupValues[2]}%）。"
        }

        private fun render(match: MatchResult, rule: Rule): String = CAPTURE.replace(rule.value) { reference ->
            val index = reference.groupValues[1].toInt()
            val captured = match.groups[index]?.value.orEmpty()
            // Name captures remain sealed; only explicitly typed game terms recurse.
            when {
                // Only the attack source can be a fixed game action; targets are always names.
                index == 1 && index in rule.actorGroups && captured in attackSources &&
                    match.value.contains(" damage") -> words[key(captured)] ?: captured
                index in rule.actorGroups -> when (captured.lowercase(Locale.ROOT)) {
                    "you" -> "你"
                    "your" -> "你的"
                    "your offhand attack" -> region["你的副手攻击"] ?: "你的副手攻击"
                    else -> captured
                }
                index in rule.compoundGroups -> {
                    val stack = if ('[' in captured) battleStack(captured) else null
                    val name = stack?.name ?: captured
                    val label = translateWords(name)?.trim() ?: name
                    stack?.quantity?.let { "$label ×$it" } ?: label
                }
                index in rule.translatedGroups -> words[key(captured)]?.trim() ?: gameTerm(captured)
                else -> captured
            }
        }

        private fun replaceSentence(text: String, rule: Rule): List<Span> {
            val matches = rule.pattern.findAll(text).iterator()
            if (!matches.hasNext()) return listOf(Span(text))
            val spans = mutableListOf<Span>()
            var offset = 0
            while (matches.hasNext()) {
                val match = matches.next()
                if (match.range.first > offset) spans += Span(text.substring(offset, match.range.first))
                spans += Span(render(match, rule), translated = true)
                offset = match.range.last + 1
            }
            if (offset < text.length) spans += Span(text.substring(offset))
            return spans
        }

        private fun translateWords(text: String): String? {
            words[key(text)]?.let { return it }
            var copied = 0
            val result = StringBuilder()
            for (token in TOKENS.findAll(text)) {
                if (token.range.first < copied) continue
                val match = phrases[tokenKey(token.value)]?.value?.matchAt(text, token.range.first)
                if (match == null) {
                    if (token.value.any { it in 'a'..'z' || it in 'A'..'Z' } &&
                        token.value !in literalUnits) return null
                    continue
                }
                result.append(text, copied, token.range.first).append(words[key(match.value)] ?: match.value)
                copied = match.range.last + 1
            }
            return if (copied == 0) text else result.append(text, copied, text.length).toString()
        }
    }

    private companion object {
        inline fun JsonReader.array(readElement: () -> Unit) {
            beginArray()
            while (hasNext()) readElement()
            endArray()
        }
        fun JsonReader.indices(): Set<Int> = buildSet { array { add(nextInt()) } }

        val attackSources = setOf("Arcane Blow", "Fire Strike", "Cold Strike", "Elec Strike", "Wind Strike", "Holy Strike", "Dark Strike")
        val literalUnits = setOf("HP", "MP", "SP", "EXP", "AP", "GP", "C", "Credits", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")
        val WHITESPACE = Regex("\\s+")
        val TOKENS = Regex("[A-Za-z0-9_]+|\\s+|(?s:.)", RegexOption.IGNORE_CASE)
        fun tokenKey(token: String) = if (token.first().isWhitespace()) " " else token.uppercase(Locale.ROOT).lowercase(Locale.ROOT)
        fun firstToken(text: String) = tokenKey(TOKENS.find(text)!!.value)
        val CAPTURE = Regex("\\$(\\d+)")
        val RESISTED_SUFFIX = Regex("^(.*?) \\(([\\d.]+)% resisted\\)[.!]?$")
        fun key(text: String) = text.trim().replace(WHITESPACE, " ").lowercase(Locale.ROOT)
        fun Char.isAsciiWord() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'
        fun regex(pattern: String, flags: String) = Regex(pattern, buildSet {
            if ('i' in flags) add(RegexOption.IGNORE_CASE)
            if ('m' in flags) add(RegexOption.MULTILINE)
            if ('s' in flags) add(RegexOption.DOT_MATCHES_ALL)
        })
    }
}
