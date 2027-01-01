package dev.openassist.nlu

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuleMatcherTest {

    private fun matcherWith(vararg patterns: Pair<String, List<String>>) =
        RuleMatcher().apply { patterns.forEach { register(it.first, it.second) } }

    @Test fun `literal pattern matches`() {
        val matcher = matcherWith("time.now" to listOf("what time is it"))
        assertEquals("time.now", matcher.match("what time is it")?.name)
    }

    @Test fun `punctuation and case are ignored`() {
        val matcher = matcherWith("time.now" to listOf("what time is it"))
        assertNotNull(matcher.match("What time is it?"))
        assertNotNull(matcher.match("  WHAT   TIME  IS IT  "))
    }

    @Test fun `contractions survive normalisation`() {
        // Recognisers emit apostrophes constantly. Splitting a contraction
        // into two words stops ordinary speech matching anything at all.
        val matcher = matcherWith("time.now" to listOf("whats the time"))
        assertNotNull(matcher.match("What's the time"))
        assertNotNull(matcher.match("What\u2019s the time"))
    }

    @Test fun `optional words may be present or absent`() {
        val matcher = matcherWith("timer.cancel" to listOf("stop (the) timer"))
        assertNotNull(matcher.match("stop the timer"))
        assertNotNull(matcher.match("stop timer"))
    }

    @Test fun `a trailing optional group may be absent`() {
        val matcher = matcherWith("music.what" to listOf("what is (this|playing)"))
        assertNotNull(matcher.match("what is"))
        assertNotNull(matcher.match("what is this"))
        assertNotNull(matcher.match("what is playing"))
    }

    @Test fun `a leading optional group may be absent`() {
        val matcher = matcherWith("greet" to listOf("(hey) there"))
        assertNotNull(matcher.match("there"))
        assertNotNull(matcher.match("hey there"))
    }

    @Test fun `typed slots capture values`() {
        val matcher = matcherWith("timer.set" to listOf("set a timer for {duration:duration}"))
        val intent = matcher.match("set a timer for five minutes")
        assertEquals(300, intent?.int("duration"))
    }

    @Test fun `a slot that fails to parse rejects the match`() {
        // The words fit the shape but not the meaning, so the timer handler
        // must never see it.
        val matcher = matcherWith("timer.set" to listOf("set a timer for {duration:duration}"))
        assertNull(matcher.match("set a timer for the oven"))
    }

    @Test fun `a text slot does not collapse to its shortest capture`() {
        val matcher = matcherWith("light" to listOf("turn {state:onoff} (the) {device:text}"))
        val intent = matcher.match("turn off the kitchen light")
        assertEquals("off", intent?.string("state"))
        assertEquals("kitchen light", intent?.string("device"))
    }

    @Test fun `more literal words beat a wildcard`() {
        val matcher = matcherWith(
            "timer.cancel" to listOf("stop the timer"),
            "generic.stop" to listOf("stop the {thing:text}"),
        )
        assertEquals("timer.cancel", matcher.match("stop the timer")?.name)
    }

    @Test fun `unmatched text yields nothing`() {
        val matcher = matcherWith("time.now" to listOf("what time is it"))
        assertTrue(matcher.matchAll("order me a sandwich").isEmpty())
        assertNull(matcher.match(""))
    }

    @Test fun `a captured slot keeps its original casing`() {
        // Lowercasing a place name is survivable. Lowercasing the body of a
        // message someone is about to send is not.
        val matcher = matcherWith("send" to listOf("text {who:text} saying {body:text}"))
        val intent = matcher.match("text Mum saying I'm at King's Cross")
        assertEquals("Mum", intent?.string("who"))
        assertEquals("Im at Kings Cross", intent?.string("body"))
    }

    @Test fun `punctuation between words does not shift the captured span`() {
        val matcher = matcherWith("go" to listOf("navigate to {place:text}"))
        assertEquals(
            "Manchester Piccadilly",
            matcher.match("Navigate to Manchester Piccadilly.")?.string("place"),
        )
    }

    @Test fun `typed slots still parse when given original casing`() {
        val matcher = matcherWith("t" to listOf("set a timer for {duration:duration}"))
        assertEquals(300, matcher.match("Set A Timer For FIVE MINUTES")?.int("duration"))
    }

    @Test fun `the original transcript is kept on the intent`() {
        val matcher = matcherWith("time.now" to listOf("what time is it"))
        assertEquals("What time is it?", matcher.match("What time is it?")?.text)
    }
}
