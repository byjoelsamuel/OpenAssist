package dev.openassist.nlu

/**
 * A resolved user request.
 *
 * [name] is a dotted identifier such as `timer.set`. [slots] holds the
 * extracted values. [text] is the transcript, kept so the user can see what
 * was heard when something goes wrong.
 */
data class Intent(
    val name: String,
    val slots: Map<String, Any> = emptyMap(),
    val text: String = "",
) {
    fun int(key: String): Int? = slots[key] as? Int

    fun string(key: String): String? = slots[key] as? String

    /** A slot the handler cannot work without. */
    fun require(key: String): Any =
        slots[key] ?: error("Intent $name is missing required slot '$key'")
}

/** A candidate match and the score used to rank it. */
data class IntentMatch(
    val intent: Intent,
    val score: Double,
    val pattern: String,
)

/** Thrown when nothing matches an utterance. */
class NoMatchException(message: String) : Exception(message)
