package dev.openassist.skills.builtin

import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Clock and calendar. */
class TimeSkill(private val now: () -> LocalDateTime = LocalDateTime::now) : Skill {

    override val name = "time"
    override val summary = "Tells the time and date"

    override val patterns = mapOf(
        "time.now" to listOf(
            "what time is it",
            "whats the time",
            "what is the time",
            "tell me the time",
            "the time",
            "time",
        ),
        "time.date" to listOf(
            "what day is it",
            "whats the date",
            "what is the date",
            "what is todays date",
            "whats todays date",
            "tell me the date",
            "the date",
            "what is the day",
        ),
    )

    override fun handle(intent: Intent): Response = when (intent.name) {
        "time.now" -> {
            val moment = now()
            Response.ok(
                // Spoken and written forms differ: "13:05" is the clearer
                // thing to read and the wrong thing to hear.
                speech = moment.format(DateTimeFormatter.ofPattern("h:mm a")),
                display = moment.format(DateTimeFormatter.ofPattern("HH:mm")),
                data = mapOf("hour" to moment.hour, "minute" to moment.minute),
            )
        }

        "time.date" -> {
            val today = now()
            val spoken = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))
            Response.ok(
                speech = spoken,
                display = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
                data = mapOf("iso" to today.toLocalDate().toString()),
            )
        }

        else -> Response.failed("The time skill cannot handle ${intent.name}.")
    }
}
