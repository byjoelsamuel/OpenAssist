package dev.openassist.skills.builtin

import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill
import dev.openassist.nlu.Slots
import kotlin.math.abs
import kotlin.math.roundToLong

/** Arithmetic, spoken or written. */
class MathSkill : Skill {

    override val name = "math"
    override val summary = "Does arithmetic and percentages"

    override val patterns = mapOf(
        "math.add" to listOf(
            "whats {a:number} plus {b:number}",
            "what is {a:number} plus {b:number}",
            "{a:number} plus {b:number}",
            "add {a:number} (and|to) {b:number}",
        ),
        "math.subtract" to listOf(
            "whats {a:number} minus {b:number}",
            "what is {a:number} minus {b:number}",
            "{a:number} minus {b:number}",
            "subtract {b:number} from {a:number}",
        ),
        "math.multiply" to listOf(
            "whats {a:number} times {b:number}",
            "what is {a:number} times {b:number}",
            "{a:number} times {b:number}",
            "multiply {a:number} by {b:number}",
        ),
        "math.divide" to listOf(
            "whats {a:number} divided by {b:number}",
            "what is {a:number} divided by {b:number}",
            "{a:number} divided by {b:number}",
            "divide {a:number} by {b:number}",
        ),
        "math.percent_of" to listOf(
            "whats {percent:number} percent of {total:number}",
            "what is {percent:number} percent of {total:number}",
            "{percent:number} percent of {total:number}",
        ),
    )

    override fun handle(intent: Intent): Response {
        val result: Double = when (intent.name) {
            "math.add" -> two(intent) { a, b -> a + b }
            "math.subtract" -> two(intent) { a, b -> a - b }
            "math.multiply" -> two(intent) { a, b -> a * b }
            "math.divide" -> {
                val b = intent.int("b")?.toDouble() ?: return missing()
                if (b == 0.0) {
                    return Response.failed("Nothing divides by zero.")
                }
                (intent.int("a")?.toDouble() ?: return missing()) / b
            }
            "math.percent_of" -> {
                val percent = intent.int("percent")?.toDouble() ?: return missing()
                val total = intent.int("total")?.toDouble() ?: return missing()
                percent / 100.0 * total
            }
            else -> return Response.failed("The math skill cannot handle ${intent.name}.")
        } ?: return missing()

        return Response.ok(format(result), data = mapOf("result" to result))
    }

    private fun two(intent: Intent, operation: (Double, Double) -> Double): Double? {
        val a = intent.int("a")?.toDouble() ?: return null
        val b = intent.int("b")?.toDouble() ?: return null
        return operation(a, b)
    }

    private fun missing() = Response.failed("I did not catch the numbers.")

    companion object {
        /** Whole results read as whole numbers; the rest keep two decimals. */
        fun format(value: Double): String {
            val rounded = (value * 100).roundToLong() / 100.0
            return if (abs(rounded - rounded.roundToLong()) < 1e-9) {
                rounded.roundToLong().toString()
            } else {
                rounded.toString()
            }
        }
    }
}

/** Coin flips, dice and random numbers. */
class ChanceSkill(private val random: kotlin.random.Random = kotlin.random.Random.Default) : Skill {

    override val name = "chance"
    override val summary = "Flips a coin, rolls a die, picks a number"

    override val patterns = mapOf(
        "chance.coin" to listOf(
            "flip (a) coin",
            "toss (a) coin",
            "heads or tails",
        ),
        "chance.die" to listOf(
            "roll (a) die",
            "roll (a) dice",
            "roll {sides:number} sided die",
        ),
        "chance.number" to listOf(
            "pick a number between {low:number} and {high:number}",
            "random number between {low:number} and {high:number}",
            "number between {low:number} and {high:number}",
        ),
    )

    override fun handle(intent: Intent): Response = when (intent.name) {
        "chance.coin" -> {
            val heads = random.nextBoolean()
            Response.ok(if (heads) "Heads." else "Tails.", data = mapOf("heads" to heads))
        }

        "chance.die" -> {
            val sides = (intent.int("sides") ?: 6).coerceIn(2, 1000)
            val rolled = random.nextInt(1, sides + 1)
            Response.ok("$rolled.", data = mapOf("value" to rolled, "sides" to sides))
        }

        "chance.number" -> {
            val low = intent.int("low") ?: 1
            val high = intent.int("high") ?: 100
            if (low >= high) {
                Response.failed("That range does not work: $low to $high.")
            } else {
                val picked = random.nextInt(low, high + 1)
                Response.ok("$picked.", data = mapOf("value" to picked))
            }
        }

        else -> Response.failed("The chance skill cannot handle ${intent.name}.")
    }
}
