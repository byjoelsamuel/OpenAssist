package dev.openassist.skills.builtin

import dev.openassist.device.DeviceActions
import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill
import java.util.Locale

/**
 * Calling and messaging people.
 *
 * Neither places a call nor sends a message outright. Both open the relevant
 * app with everything filled in, leaving one deliberate tap. A recogniser that
 * mishears a name should not be able to ring someone, and sending a message
 * without the sender reading it back is worse still.
 */
class PeopleSkill(private val device: DeviceActions) : Skill {

    override val name = "people"
    override val summary = "Calls and texts people from your contacts"

    override val patterns = mapOf(
        "people.call" to listOf(
            "call {who:text}",
            "phone {who:text}",
            "ring {who:text}",
            "dial {who:text}",
        ),
        "people.message" to listOf(
            "text {who:text} saying {body:text}",
            "message {who:text} saying {body:text}",
            "send {who:text} a message saying {body:text}",
            "text {who:text}",
            "message {who:text}",
        ),
    )

    override fun handle(intent: Intent): Response = when (intent.name) {
        "people.call" -> call(intent)
        "people.message" -> message(intent)
        else -> Response.failed("The people skill cannot handle ${intent.name}.")
    }

    private fun call(intent: Intent): Response {
        val who = intent.string("who")?.trim().orEmpty()
        if (who.isEmpty()) return Response.failed("I did not catch who to call.")

        digitsOf(who)?.let { number ->
            return if (device.dial(number)) {
                Response.ok("Calling $number.", data = mapOf("number" to number))
            } else {
                Response.failed("This phone cannot make calls.")
            }
        }

        val contact = resolve(who) ?: return noContact(who)
        return if (device.dial(contact.number)) {
            Response.ok(
                "Calling ${contact.name}.",
                display = "Calling ${contact.name}\n${contact.number}",
                data = mapOf("name" to contact.name),
            )
        } else {
            Response.failed("This phone cannot make calls.")
        }
    }

    private fun message(intent: Intent): Response {
        val who = intent.string("who")?.trim().orEmpty()
        if (who.isEmpty()) return Response.failed("I did not catch who to message.")
        val body = intent.string("body")?.trim().orEmpty()

        val number = digitsOf(who) ?: run {
            val contact = resolve(who) ?: return noContact(who)
            contact.number
        }

        return if (device.composeMessage(number, body)) {
            Response.ok(
                if (body.isEmpty()) "Opening a message." else "Ready to send. Check it first.",
                display = if (body.isEmpty()) "Message to $who" else "To $who:\n\u201C$body\u201D",
                data = mapOf("number" to number),
            )
        } else {
            Response.failed("This phone has no messaging app I can open.")
        }
    }

    private fun noContact(who: String): Response = if (!device.canReadContacts()) {
        Response.failed(
            "I need permission to read your contacts before I can call people by name. " +
                "Open OpenAssist to allow it.",
        )
    } else {
        Response.failed("I could not find $who in your contacts.")
    }

    private fun resolve(spoken: String): DeviceActions.Contact? =
        bestContact(spoken, device.findContacts(spoken))

    companion object {
        /** A spoken number: "call 555 1234" rather than a name. */
        fun digitsOf(spoken: String): String? {
            val compact = spoken.replace(Regex("""[\s\-().]"""), "")
            val usable = compact.removePrefix("+")
            return if (usable.length >= 3 && usable.all { it.isDigit() }) compact else null
        }

        /**
         * Pick the contact meant.
         *
         * Only a confident match counts. Ringing the wrong person because a
         * name sounded vaguely similar is the kind of mistake that makes
         * someone uninstall an assistant, so an unclear result is refused.
         */
        fun bestContact(
            spoken: String,
            candidates: List<DeviceActions.Contact>,
        ): DeviceActions.Contact? {
            if (candidates.isEmpty()) return null
            val wanted = normalise(spoken)
            if (wanted.isEmpty()) return null

            candidates.firstOrNull { normalise(it.name) == wanted }?.let { return it }

            // A first name on its own is how people actually speak.
            candidates.firstOrNull { contact ->
                normalise(contact.name).split(" ").any { it == wanted }
            }?.let { return it }

            candidates.firstOrNull { normalise(it.name).startsWith("$wanted ") }?.let { return it }

            return null
        }

        private fun normalise(text: String) = text
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9 ]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
