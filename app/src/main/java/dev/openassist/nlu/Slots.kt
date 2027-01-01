package dev.openassist.nlu

/**
 * Slot value parsers.
 *
 * A slot type does two jobs: it contributes a regex fragment that constrains
 * what can be captured, and it converts the captured text into a typed value.
 * Returning null rejects the match outright, which is how the matcher tells
 * apart patterns that look alike: "set a timer for five minutes" parses as a
 * duration, "set a timer for the oven" does not, so the latter never reaches
 * the timer handler with nonsense in it.
 */
object Slots {

    private val NUMBER_WORDS: Map<String, Int> = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4,
        "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
        "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13,
        "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30,
        "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "eighty" to 80, "ninety" to 90, "hundred" to 100, "a" to 1, "an" to 1,
    )

    private val UNIT_SECONDS: Map<String, Int> = mapOf(
        "second" to 1, "seconds" to 1, "sec" to 1, "secs" to 1,
        "minute" to 60, "minutes" to 60, "min" to 60, "mins" to 60,
        "hour" to 3600, "hours" to 3600, "hr" to 3600, "hrs" to 3600,
        "day" to 86400, "days" to 86400,
    )

    private val ON_WORDS = setOf("on", "up", "open", "start", "enable", "activate", "unlock")
    private val OFF_WORDS = setOf("off", "down", "close", "stop", "disable", "deactivate", "lock")

    /** Longest first, so "twenty" cannot shadow a longer word starting with it. */
    private fun alternation(words: Collection<String>): String =
        words.distinct().sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

    private val numberWordRe = alternation(NUMBER_WORDS.keys)
    private val numberRe = """(?:\d+|(?:$numberWordRe)(?:[\s-](?:$numberWordRe))?)"""
    private val unitRe = alternation(UNIT_SECONDS.keys)

    /** Parse "7", "seven" or "twenty five" into an Int. */
    fun parseNumber(text: String): Int? {
        val cleaned = text.trim().lowercase()
        if (cleaned.isEmpty()) return null
        cleaned.toIntOrNull()?.let { return it }

        val words = cleaned.split(Regex("""[\s-]+"""))
        if (words.any { it !in NUMBER_WORDS }) return null

        var current = 0
        for (word in words) {
            val value = NUMBER_WORDS.getValue(word)
            if (value == 100) current = maxOf(current, 1) * 100 else current += value
        }
        return current
    }

    /** Parse "five minutes", "90 seconds" or "half an hour" into seconds. */
    fun parseDuration(text: String): Int? {
        val cleaned = text.trim().lowercase()
        if (cleaned.isEmpty()) return null

        if (Regex("""^(a |an )?half (an? )?hour$""").matches(cleaned)) return 1800
        if (Regex("""^(an? )?hour and a half$""").matches(cleaned)) return 5400

        var total = 0
        var found = false
        val pattern = Regex("""($numberRe)\s*($unitRe)\b""")
        for (match in pattern.findAll(cleaned)) {
            val amount = parseNumber(match.groupValues[1]) ?: continue
            total += amount * UNIT_SECONDS.getValue(match.groupValues[2])
            found = true
        }
        return if (!found || total <= 0) null else total
    }

    /** Normalise an on/off word to "on" or "off". */
    fun parseOnOff(text: String): String? = when (text.trim().lowercase()) {
        in ON_WORDS -> "on"
        in OFF_WORDS -> "off"
        else -> null
    }

    /** Parse "40", "40 percent" or "forty percent" into 0..100. */
    fun parsePercent(text: String): Int? {
        val cleaned = text.trim().lowercase().replace(Regex("""\s*(percent|%)\s*"""), "")
        val value = parseNumber(cleaned) ?: return null
        return if (value in 0..100) value else null
    }

    /** Any non-empty free text. */
    fun parseText(text: String): String? = text.trim().ifEmpty { null }

    /** Regex fragment per type. A bare ".+?" makes the engine pick the
     *  shortest capture, which the parser then rejects with no backtracking. */
    val patterns: Map<String, String> = mapOf(
        "number" to numberRe,
        "percent" to """$numberRe(?:\s*(?:percent|%))?""",
        "onoff" to alternation(ON_WORDS + OFF_WORDS),
        "duration" to "(?:(?:$numberRe\\s*(?:$unitRe)\\b[\\s,]*)+" +
            "|(?:an?\\s+)?half\\s+(?:an?\\s+)?hour" +
            "|(?:an?\\s+)?hour\\s+and\\s+a\\s+half)",
        "text" to ".+?",
    )

    val parsers: Map<String, (String) -> Any?> = mapOf(
        "number" to ::parseNumber,
        "percent" to ::parsePercent,
        "onoff" to ::parseOnOff,
        "duration" to ::parseDuration,
        "text" to ::parseText,
    )
}
