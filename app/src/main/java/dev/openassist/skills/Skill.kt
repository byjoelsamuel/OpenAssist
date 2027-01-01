package dev.openassist.skills

import dev.openassist.nlu.Intent

/**
 * What the assistant says and does in reply to one request.
 *
 * [speech] is read aloud; [display] is shown on screen. They differ when a
 * written form is clearer than a spoken one: "18:05" reads well but should be
 * spoken as "six oh five". [success] false means the request was understood but
 * could not be carried out.
 */
data class Response(
    val speech: String,
    val display: String = speech,
    val success: Boolean = true,
    val data: Map<String, Any> = emptyMap(),
) {
    companion object {
        fun ok(speech: String, display: String = speech, data: Map<String, Any> = emptyMap()) =
            Response(speech, display, true, data)

        fun failed(speech: String, display: String = speech) =
            Response(speech, display, false)
    }
}

/**
 * A unit of capability.
 *
 * A skill declares the intents it handles and the phrasings that reach them.
 * Nothing about Android appears here, so every skill is testable on the JVM.
 */
interface Skill {
    /** Stable identifier, also the key for its settings. */
    val name: String

    /** Intent name to the phrasings that should reach it. */
    val patterns: Map<String, List<String>>

    /** One line for the help screen. Empty hides the skill from help. */
    val summary: String get() = ""

    fun handle(intent: Intent): Response

    /** Called once before first use. */
    fun start() {}

    /** Release anything held; the assistant is shutting down. */
    fun stop() {}
}
