package dev.openassist.skills.builtin

import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill
import java.util.concurrent.atomic.AtomicLong

/**
 * Countdown timers.
 *
 * Firing is delegated through [onFire] rather than done here, so the skill
 * stays free of Android and the app can route it to whatever is appropriate:
 * an alarm, a notification, or a test recording the call.
 */
class TimerSkill(
    private val clock: () -> Long = System::currentTimeMillis,
    private val schedule: (id: Long, atMillis: Long) -> Unit = { _, _ -> },
    private val cancelScheduled: (id: Long) -> Unit = { },
) : Skill {

    data class Timer(val id: Long, val label: String?, val firesAtMillis: Long)

    private val timers = LinkedHashMap<Long, Timer>()
    private val nextId = AtomicLong(1)

    override val name = "timer"
    override val summary = "Sets and cancels countdown timers"

    override val patterns = mapOf(
        "timer.set" to listOf(
            "set a timer for {duration:duration}",
            "set timer for {duration:duration}",
            "timer for {duration:duration}",
            "set a {duration:duration} timer",
            "remind me in {duration:duration}",
            "wake me in {duration:duration}",
            "count down {duration:duration}",
        ),
        "timer.cancel" to listOf(
            "cancel (the) timer",
            "stop (the) timer",
            "cancel all timers",
            "clear (the) timers",
        ),
        "timer.query" to listOf(
            "how long (is) left",
            "hows (the) timer",
            "how much time is left",
            "whats left on (the) timer",
            "check (the) timer",
        ),
    )

    val active: List<Timer> get() = timers.values.toList()

    /** Called by the host when a scheduled timer comes due. */
    fun fired(id: Long): Timer? = timers.remove(id)

    override fun handle(intent: Intent): Response = when (intent.name) {
        "timer.set" -> set(intent)
        "timer.cancel" -> cancel()
        "timer.query" -> query()
        else -> Response.failed("The timer skill cannot handle ${intent.name}.")
    }

    private fun set(intent: Intent): Response {
        val seconds = intent.int("duration")
            ?: return Response.failed("I did not catch how long to set it for.")
        if (seconds <= 0) return Response.failed("A timer needs a length.")

        val id = nextId.getAndIncrement()
        val firesAt = clock() + seconds * 1000L
        timers[id] = Timer(id, null, firesAt)
        schedule(id, firesAt)

        return Response.ok(
            "Timer set for ${humanise(seconds)}.",
            data = mapOf("id" to id, "durationSeconds" to seconds),
        )
    }

    private fun cancel(): Response {
        if (timers.isEmpty()) return Response.failed("There is no timer running.")
        val count = timers.size
        timers.keys.toList().forEach { cancelScheduled(it) }
        timers.clear()
        return Response.ok(
            if (count == 1) "Timer cancelled." else "Cancelled $count timers.",
            data = mapOf("cancelled" to count),
        )
    }

    private fun query(): Response {
        val soonest = timers.values.minByOrNull { it.firesAtMillis }
            ?: return Response.failed("There is no timer running.")
        val remaining = ((soonest.firesAtMillis - clock()) / 1000L).toInt().coerceAtLeast(0)
        return Response.ok(
            "${humanise(remaining)} left.",
            data = mapOf("remainingSeconds" to remaining),
        )
    }

    companion object {
        /** Seconds as something worth hearing: "1 minute 30 seconds". */
        fun humanise(seconds: Int): String {
            if (seconds < 60) return "$seconds second${plural(seconds)}"

            val parts = mutableListOf<String>()
            var left = seconds
            for ((unit, size) in listOf("hour" to 3600, "minute" to 60, "second" to 1)) {
                val amount = left / size
                if (amount > 0) parts += "$amount $unit${plural(amount)}"
                left %= size
            }
            return parts.joinToString(" ")
        }

        private fun plural(count: Int) = if (count == 1) "" else "s"
    }
}
