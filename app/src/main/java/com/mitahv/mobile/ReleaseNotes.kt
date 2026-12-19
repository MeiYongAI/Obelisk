package com.mitahv.mobile

internal data class ReleaseLine(val text: String, val heading: Boolean, val bullet: Boolean)

/** Select only the requested version from the localized changelog, excluding download links.
 * @param markdown Versioned document. @param tag Validated GitHub tag.
 * @return Display lines in source order. Callers: AppUpdates.loadNotes, UpdateTest.
 */
internal fun releaseNotes(markdown: String, tag: String): List<ReleaseLine> {
    val version = tag.removePrefix("v")
    val link = Regex("""\[([^\]]+)]\(https?://[^)]+\)""")
    return markdown.lineSequence().map { it.trim() }
        .dropWhile { !it.startsWith("## ") || it.removePrefix("## ").substringBefore(' ') != version }
        .drop(1).takeWhile { !it.startsWith("## ") }
        .filterNot { it.isBlank() || it.startsWith('[') || it.startsWith('<') || it.startsWith('|') || it == "---" }
        .mapNotNull { line ->
            val heading = line.startsWith('#')
            val bullet = line.startsWith("- ") || line.startsWith("* ")
            val content = when {
                heading -> line.trimStart('#').trim()
                bullet -> line.drop(2)
                else -> line
            }
            val text = link.replace(content, "$1").replace("**", "").replace("`", "").trim()
            if (text.isEmpty()) null else ReleaseLine(text, heading, bullet)
        }.toList()
}
