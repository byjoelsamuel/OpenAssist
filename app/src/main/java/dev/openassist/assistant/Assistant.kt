package dev.openassist.assistant

import dev.openassist.device.DeviceActions
import dev.openassist.nlu.IntentMatch
import dev.openassist.skills.Response
import dev.openassist.skills.SkillRegistry
import dev.openassist.skills.builtin.AlarmSkill
import dev.openassist.skills.builtin.AppsSkill
import dev.openassist.skills.builtin.ChanceSkill
import dev.openassist.skills.builtin.DeviceSkill
import dev.openassist.skills.builtin.EasterEggSkill
import dev.openassist.skills.builtin.HandoffSkill
import dev.openassist.skills.builtin.HelpSkill
import dev.openassist.skills.builtin.IntroSkill
import dev.openassist.skills.builtin.MathSkill
import dev.openassist.skills.builtin.MediaSkill
import dev.openassist.skills.builtin.PeopleSkill
import dev.openassist.skills.builtin.RingerSkill
import dev.openassist.skills.builtin.TimeSkill
import dev.openassist.skills.builtin.TimerSkill

/**
 * The assistant's brain, with no Android in it.
 *
 * Holds the registry and turns a transcript into a [Response]. Kept separate
 * from the session so the whole decision path can be tested on the JVM; only
 * the microphone, the speaker and the window need a device.
 */
class Assistant(
    device: DeviceActions? = null,
    private val registry: SkillRegistry = SkillRegistry(),
) {

    val timers = TimerSkill()

    init {
        registry.register(IntroSkill())
        registry.register(TimeSkill())
        registry.register(timers)
        registry.register(MathSkill())
        registry.register(ChanceSkill())

        // Skills that need the phone are registered only when there is a phone,
        // so the assistant still answers everything else in a test or on the
        // setup screen rather than failing to build at all.
        if (device != null) {
            registry.register(DeviceSkill(device))
            registry.register(AppsSkill(device))
            registry.register(AlarmSkill(device))
            registry.register(PeopleSkill(device))
            registry.register(MediaSkill(device))
            registry.register(RingerSkill(device))
            registry.register(HandoffSkill(device))
        }

        registry.register(EasterEggSkill())
        registry.register(HelpSkill { registry })
    }

    /** What this assistant can do, for the setup screen. */
    fun capabilities(): List<String> =
        registry.registered.filter { it.summary.isNotEmpty() }.map { it.summary }

    /** Candidate readings of an utterance, best first. */
    fun explain(text: String): List<IntentMatch> = registry.explain(text)

    fun handle(text: String): Response =
        registry.dispatch(text) ?: Response.failed(
            speech = "I did not understand that.",
            display = "I did not understand \u201C$text\u201D. " +
                "Say \u201Cwhat can you do\u201D to hear the list.",
        )

    fun shutdown() = registry.stopAll()
}
