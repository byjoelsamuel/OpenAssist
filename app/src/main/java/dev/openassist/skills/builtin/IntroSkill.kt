package dev.openassist.skills.builtin

import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill

/**
 * What to say the first time, and when asked how this works.
 *
 * The first run needs to be short. A list of everything the assistant can do,
 * read aloud while someone waits to ask a question, is worse than nothing; the
 * full list is one request away.
 */
class IntroSkill : Skill {

    override val name = "intro"
    override val summary = "Explains how to use OpenAssist"

    override val patterns = mapOf(
        "intro.how" to listOf(
            "how do i use (this|you)",
            "how does this work",
            "how do you work",
            "whats this",
            "what is this",
            "introduce yourself",
            "who are you",
        ),
    )

    override fun handle(intent: Intent): Response = Response.ok(
        speech = HOW_IT_WORKS_SPOKEN,
        display = HOW_IT_WORKS_WRITTEN,
    )

    companion object {
        /** Spoken once, the first time the assistant is opened. */
        const val FIRST_RUN_SPOKEN =
            "I'm OpenAssist. Ask me the time, set a timer, or turn on the torch. " +
                "Say, what can you do, for the full list."

        const val FIRST_RUN_WRITTEN =
            "Hold the side button, then just speak.\n\n" +
                "\u2022 \u201CWhat time is it\u201D\n" +
                "\u2022 \u201CSet a timer for five minutes\u201D\n" +
                "\u2022 \u201CTurn on the torch\u201D\n\n" +
                "Say \u201Cwhat can you do\u201D for the full list."

        const val HOW_IT_WORKS_SPOKEN =
            "Hold the side button and speak. Everything runs on this phone, " +
                "so nothing you say is sent anywhere. Say, what can you do, for the list."

        const val HOW_IT_WORKS_WRITTEN =
            "Hold the side button and speak.\n\n" +
                "Everything runs on this phone. Nothing you say is sent anywhere, " +
                "and nothing is saved.\n\n" +
                "Say \u201Cwhat can you do\u201D for the list."
    }
}
