package dev.openassist.skills.builtin

import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill
import dev.openassist.skills.SkillRegistry

/**
 * Says what the assistant can do.
 *
 * Reads the list from the registry, so a skill added later appears in help
 * without anyone remembering to update a hardcoded list here.
 */
class HelpSkill(private val registry: () -> SkillRegistry) : Skill {

    override val name = "help"
    override val summary = "Lists what this assistant can do"

    override val patterns = mapOf(
        "help.list" to listOf(
            "what can you do",
            "help",
            "what do you do",
            "list (your) skills",
            "what are your skills",
        ),
    )

    override fun handle(intent: Intent): Response {
        val described = registry().registered.filter { it.summary.isNotEmpty() }
        if (described.isEmpty()) {
            return Response.failed("No skills are loaded.")
        }

        val lines = described.joinToString("\n") { "\u2022 ${it.summary}" }
        return Response.ok(
            speech = described.joinToString(". ") { it.summary },
            display = lines,
            data = mapOf("count" to described.size),
        )
    }
}
