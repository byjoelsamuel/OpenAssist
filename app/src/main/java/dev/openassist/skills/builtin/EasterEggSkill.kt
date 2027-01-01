package dev.openassist.skills.builtin

import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill
import kotlin.random.Random

/**
 * The meaning of life, answered by Gotham and a swamp.
 *
 * "making of life" is matched alongside "meaning of life" because that is how
 * the request was phrased, and because recognisers genuinely hear it that way.
 */
class EasterEggSkill(private val random: Random = Random.Default) : Skill {

    override val name = "easter_eggs"
    override val summary = ""

    override val patterns = mapOf(
        "fun.meaning_of_life" to listOf(
            "what is the meaning of life",
            "whats the meaning of life",
            "what is the making of life",
            "whats the making of life",
            "tell me the meaning of life",
            // Small recognisers drop the leading "what's" often enough that the
            // bare phrase has to match too.
            "the meaning of life",
            "the making of life",
            "meaning of life",
        ),
    )

    override fun handle(intent: Intent): Response {
        val (line, source) = QUOTES[random.nextInt(QUOTES.size)]
        return Response.ok(
            speech = line,
            display = "\u201C$line\u201D\n  \u2014 $source",
            data = mapOf("source" to source),
        )
    }

    private companion object {
        val QUOTES = listOf(
            "Ogres are like onions. They have layers." to "Shrek",
            "This is the part where you run away." to "Shrek",
            "Better out than in, I always say." to "Shrek",
            "What kind of knight are you?" to "Shrek",
            "Do you think he's compensating for something?" to "Shrek",
            "It's not who I am underneath, but what I do that defines me." to "Batman",
            "Why do we fall? So we can learn to pick ourselves up." to "Batman Begins",
            "You either die a hero or live long enough to see yourself become the villain."
                to "The Dark Knight",
            "I'm Batman." to "Batman",
            "A hero can be anyone." to "The Dark Knight Rises",
        )
    }
}
