package dev.openassist.nlu

/**
 * Deterministic intent matching.
 *
 * A pattern is a phrase with typed slots and optional words:
 *
 *     "set a timer for {duration:duration}"
 *     "turn {state:onoff} (the) {device:text}"
 *
 * `{name:type}` captures a value. `(word)` or `(a|an)` is optional. Matching is
 * a regex over normalised text, so the same words always reach the same
 * handler. A neural classifier would handle more phrasings, but it cannot be
 * read, diffed or explained to someone whose light did not come on.
 */
class RuleMatcher {

    private val compiled = mutableListOf<CompiledPattern>()

    private data class CompiledPattern(
        val intentName: String,
        val source: String,
        val regex: Regex,
        val slotTypes: Map<String, String>,
        val specificity: Int,
    )

    fun register(intentName: String, patterns: List<String>) {
        for (pattern in patterns) {
            compiled += compile(intentName, pattern)
        }
    }

    val patternCount: Int get() = compiled.size

    /** Every pattern registered for an intent, for the help screen. */
    fun patternsFor(intentName: String): List<String> =
        compiled.filter { it.intentName == intentName }.map { it.source }

    /**
     * All matches, best first.
     *
     * Ranked by specificity: a pattern with more literal words wins over one
     * that is mostly wildcard, so "stop the timer" beats "stop {what:text}".
     */
    fun matchAll(text: String): List<IntentMatch> {
        val normalised = normalise(text)
        if (normalised.isEmpty()) return emptyList()

        val results = mutableListOf<IntentMatch>()
        for (candidate in compiled) {
            val match = candidate.regex.matchEntire(normalised) ?: continue

            val slots = mutableMapOf<String, Any>()
            var rejected = false
            for ((slotName, slotType) in candidate.slotTypes) {
                val raw = match.groups[slotName]?.value ?: run { rejected = true; null } ?: break
                val parse = Slots.parsers[slotType] ?: error("Unknown slot type '$slotType'")
                val value = parse(raw)
                if (value == null) {
                    // The text fit the shape but not the meaning, so this is
                    // not the intent the speaker wanted.
                    rejected = true
                    break
                }
                slots[slotName] = value
            }
            if (rejected) continue

            results += IntentMatch(
                intent = Intent(candidate.intentName, slots, text),
                score = candidate.specificity.toDouble(),
                pattern = candidate.source,
            )
        }
        return results.sortedByDescending { it.score }
    }

    fun match(text: String): Intent? = matchAll(text).firstOrNull()?.intent

    private fun compile(intentName: String, pattern: String): CompiledPattern {
        val slotTypes = mutableMapOf<String, String>()
        val parts = StringBuilder("^")
        var literalWords = 0

        // Whether the next token must prepend a separator. A leading
        // optional group supplies its own trailing one, so the token after it
        // must not add a second, or the shorter phrasing cannot match at all.
        var needsSeparator = false
        var index = 0

        while (index < pattern.length) {
            when (pattern[index]) {
                '{' -> {
                    val close = pattern.indexOf('}', index)
                    require(close != -1) { "Unclosed '{' in pattern: $pattern" }
                    val body = pattern.substring(index + 1, close)
                    val (slotName, slotType) = body.split(':').let {
                        require(it.size == 2) { "Slot must be {name:type} in pattern: $pattern" }
                        it[0].trim() to it[1].trim()
                    }
                    val fragment = Slots.patterns[slotType]
                        ?: error("Unknown slot type '$slotType' in pattern: $pattern")
                    slotTypes[slotName] = slotType

                    if (needsSeparator) parts.append("""\s+""")
                    parts.append("(?<").append(slotName).append(">").append(fragment).append(")")
                    needsSeparator = true
                    index = close + 1
                }

                '(' -> {
                    val close = pattern.indexOf(')', index)
                    require(close != -1) { "Unclosed '(' in pattern: $pattern" }
                    val alternatives = pattern.substring(index + 1, close)
                        .split('|')
                        .joinToString("|") { Regex.escape(it.trim()) }

                    // The separator goes inside the group. Outside it, an
                    // absent group leaves two separators back to back and the
                    // pattern cannot match the shorter phrasing at all.
                    if (needsSeparator) {
                        parts.append("""(?:\s+(?:""").append(alternatives).append("))?")
                        needsSeparator = true
                    } else {
                        parts.append("""(?:(?:""").append(alternatives).append(""")\s+)?""")
                        // The group carries its own trailing separator.
                        needsSeparator = false
                    }
                    index = close + 1
                }

                ' ' -> index++

                else -> {
                    val next = pattern.indexOfFirst(index) { it in "{( " }
                    val word = pattern.substring(index, next)
                    if (word.isNotEmpty()) {
                        if (needsSeparator) parts.append("""\s+""")
                        parts.append(Regex.escape(normalise(word)))
                        needsSeparator = true
                        literalWords++
                    }
                    index = next
                }
            }
        }
        parts.append("$")

        return CompiledPattern(
            intentName = intentName,
            source = pattern,
            regex = Regex(parts.toString(), RegexOption.IGNORE_CASE),
            slotTypes = slotTypes,
            // Literal words are what make a pattern specific; slots match
            // anything of their type and so tell the intents apart less well.
            specificity = literalWords * 10 - slotTypes.size,
        )
    }

    private fun String.indexOfFirst(from: Int, predicate: (Char) -> Boolean): Int {
        for (i in from until length) if (predicate(this[i])) return i
        return length
    }

    companion object {
        /**
         * Fold an utterance into the form patterns are matched against.
         *
         * Apostrophes are deleted rather than replaced with a space, so
         * "what's" becomes "whats" and not "what s". Recognisers emit
         * apostrophes constantly, so splitting there breaks ordinary speech.
         */
        fun normalise(text: String): String = text
            .lowercase()
            .replace(Regex("""['\u2019\u02bc`]"""), "")
            .replace(Regex("""[^\w\s%]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
