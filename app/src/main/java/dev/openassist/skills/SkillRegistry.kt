package dev.openassist.skills

import dev.openassist.nlu.Intent
import dev.openassist.nlu.IntentMatch
import dev.openassist.nlu.RuleMatcher

/**
 * Holds the skills and routes an utterance to one of them.
 *
 * Two skills claiming the same intent is rejected at registration rather than
 * resolved silently, because whichever won would depend on load order and the
 * loser would fail in a way nobody could explain.
 */
class SkillRegistry {

    private val skills = LinkedHashMap<String, Skill>()
    private val owners = mutableMapOf<String, Skill>()
    private val matcher = RuleMatcher()

    val registered: List<Skill> get() = skills.values.toList()

    fun register(skill: Skill) {
        require(skill.name !in skills) { "A skill named '${skill.name}' is already registered" }

        for (intentName in skill.patterns.keys) {
            val existing = owners[intentName]
            require(existing == null) {
                "Intent '$intentName' is claimed by both '${existing?.name}' and '${skill.name}'"
            }
        }

        skills[skill.name] = skill
        for ((intentName, patterns) in skill.patterns) {
            owners[intentName] = skill
            matcher.register(intentName, patterns)
        }
        skill.start()
    }

    fun stopAll() {
        for (skill in skills.values) {
            runCatching { skill.stop() }
        }
    }

    /** Candidate interpretations, best first. For "why did it do that". */
    fun explain(text: String): List<IntentMatch> = matcher.matchAll(text)

    /**
     * Route an utterance.
     *
     * Returns null when nothing matched, so the caller can word its own reply;
     * a skill that throws yields a failure Response rather than taking down the
     * assistant, since one broken skill should not silence the rest.
     */
    fun dispatch(text: String): Response? {
        val match = matcher.matchAll(text).firstOrNull() ?: return null
        val skill = owners[match.intent.name] ?: return null
        return try {
            skill.handle(match.intent)
        } catch (error: Exception) {
            Response.failed(
                "Something went wrong in the ${skill.name} skill.",
                "The ${skill.name} skill failed: ${error.message ?: error::class.simpleName}",
            )
        }
    }

    fun handle(intent: Intent): Response? = owners[intent.name]?.handle(intent)
}
