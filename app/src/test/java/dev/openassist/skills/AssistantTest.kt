package dev.openassist.skills

import dev.openassist.assistant.Assistant
import dev.openassist.skills.builtin.EasterEggSkill
import dev.openassist.skills.builtin.TimeSkill
import dev.openassist.skills.builtin.TimerSkill
import java.time.LocalDateTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssistantTest {

    private val fixedTime = LocalDateTime.of(2027, 1, 1, 13, 5)

    @Test fun `the clock answers in both forms`() {
        val skill = TimeSkill { fixedTime }
        val response = skill.handle(dev.openassist.nlu.Intent("time.now"))
        // Spoken and written differ on purpose: "13:05" reads well and
        // would be wrong to hear.
        assertEquals("1:05 PM", response.speech)
        assertEquals("13:05", response.display)
    }

    @Test fun `the date answers`() {
        val skill = TimeSkill { fixedTime }
        val response = skill.handle(dev.openassist.nlu.Intent("time.date"))
        assertTrue(response.success)
        assertEquals("2027-01-01", response.data["iso"])
    }

    @Test fun `a spoken request reaches the clock`() {
        val assistant = Assistant()
        assertTrue(assistant.handle("what time is it").success)
        assertTrue(assistant.handle("What's the time?").success)
    }

    @Test fun `an unknown request fails without throwing`() {
        val response = Assistant().handle("order me a sandwich")
        assertFalse(response.success)
        assertTrue(response.display.contains("order me a sandwich"))
    }

    @Test fun `timers parse their duration from speech`() {
        val assistant = Assistant()
        val response = assistant.handle("set a timer for five minutes")
        assertTrue(response.success)
        assertEquals(300, response.data["durationSeconds"])
        assertEquals(1, assistant.timers.active.size)
    }

    @Test fun `cancelling with no timer says so rather than pretending`() {
        val response = Assistant().handle("cancel the timer")
        assertFalse(response.success)
    }

    @Test fun `a timer can be set then cancelled`() {
        val assistant = Assistant()
        assistant.handle("set a timer for 2 minutes")
        assertTrue(assistant.handle("cancel the timer").success)
        assertTrue(assistant.timers.active.isEmpty())
    }

    @Test fun `durations read back as speech`() {
        assertEquals("30 seconds", TimerSkill.humanise(30))
        assertEquals("1 second", TimerSkill.humanise(1))
        assertEquals("5 minutes", TimerSkill.humanise(300))
        assertEquals("1 minute 30 seconds", TimerSkill.humanise(90))
        assertEquals("1 hour 1 minute 1 second", TimerSkill.humanise(3661))
    }

    @Test fun `the meaning of life is answered and attributed`() {
        val skill = EasterEggSkill(Random(7))
        val response = skill.handle(dev.openassist.nlu.Intent("fun.meaning_of_life"))
        assertTrue(response.success)
        assertTrue(response.display.contains("\u2014"), "the quote should be attributed")
    }

    @Test fun `both spellings of the question reach the easter egg`() {
        val assistant = Assistant()
        for (phrasing in listOf(
            "what is the meaning of life",
            "what's the making of life",
            // Small recognisers clip the leading words often enough to matter.
            "the meaning of life",
        )) {
            val matches = assistant.explain(phrasing)
            assertEquals(
                "fun.meaning_of_life",
                matches.firstOrNull()?.intent?.name,
                "phrasing did not reach the easter egg: $phrasing",
            )
        }
    }

    @Test fun `help lists the skills that describe themselves`() {
        val response = Assistant().handle("what can you do")
        assertTrue(response.success)
        // The easter egg has no summary, so it must not appear in help.
        assertFalse(response.display.contains("meaning of life"))
    }

    @Test fun `two skills cannot claim the same intent`() {
        val registry = SkillRegistry()
        registry.register(TimeSkill())
        val clash = object : Skill {
            override val name = "impostor"
            override val patterns = mapOf("time.now" to listOf("what time is it"))
            override fun handle(intent: dev.openassist.nlu.Intent) = Response.ok("no")
        }
        val error = runCatching { registry.register(clash) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException, "a clashing intent must be rejected")
    }

    @Test fun `a throwing skill does not take down the assistant`() {
        val registry = SkillRegistry()
        registry.register(object : Skill {
            override val name = "broken"
            override val patterns = mapOf("broken.go" to listOf("break yourself"))
            override fun handle(intent: dev.openassist.nlu.Intent): Response =
                throw IllegalStateException("boom")
        })
        val response = registry.dispatch("break yourself")
        assertFalse(response!!.success)
        assertTrue(response.display.contains("broken"))
    }

    @Test fun `explain shows which pattern won`() {
        val matches = Assistant().explain("set a timer for five minutes")
        assertEquals("timer.set", matches.first().intent.name)
        assertTrue(matches.first().pattern.contains("{duration:duration}"))
    }
}
