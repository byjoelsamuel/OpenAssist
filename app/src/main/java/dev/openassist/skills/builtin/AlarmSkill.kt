package dev.openassist.skills.builtin

import dev.openassist.device.DeviceActions
import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill

/**
 * Sets an alarm in whatever clock app the phone already has.
 *
 * Handing it to the system clock rather than implementing alarms here means it
 * survives the app being killed and rings the way the user expects, which an
 * assistant that only holds a countdown in memory cannot promise.
 */
class AlarmSkill(private val device: DeviceActions) : Skill {

    override val name = "alarm"
    override val summary = "Sets an alarm in your clock app"

    override val patterns = mapOf(
        "alarm.set" to listOf(
            "set an alarm for {hour:number} {minute:number}",
            "set alarm for {hour:number} {minute:number}",
            "wake me at {hour:number} {minute:number}",
            "set an alarm for {hour:number} (oclock)",
            "set alarm for {hour:number} (oclock)",
            "wake me at {hour:number} (oclock)",
        ),
    )

    override fun handle(intent: Intent): Response {
        val hour = intent.int("hour") ?: return Response.failed("I did not catch the time.")
        val minute = intent.int("minute") ?: 0

        if (hour !in 0..23 || minute !in 0..59) {
            return Response.failed("$hour:$minute is not a time I can set.")
        }

        return if (device.setAlarm(hour, minute)) {
            Response.ok(
                "Alarm set for ${spoken(hour, minute)}.",
                display = "Alarm set for %02d:%02d.".format(hour, minute),
                data = mapOf("hour" to hour, "minute" to minute),
            )
        } else {
            Response.failed("No clock app on this phone would take the alarm.")
        }
    }

    companion object {
        fun spoken(hour: Int, minute: Int): String {
            val suffix = if (hour < 12) "AM" else "PM"
            val twelve = when {
                hour % 12 == 0 -> 12
                else -> hour % 12
            }
            return if (minute == 0) {
                "$twelve $suffix"
            } else {
                "$twelve %02d $suffix".format(minute)
            }
        }
    }
}
