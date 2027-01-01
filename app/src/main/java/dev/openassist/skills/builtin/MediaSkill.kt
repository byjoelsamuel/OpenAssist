package dev.openassist.skills.builtin

import dev.openassist.device.DeviceActions
import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill

/**
 * Controls whatever is already playing.
 *
 * Media keys rather than a music library: this works with every player on the
 * phone and needs no permission, where owning playback would mean reading the
 * user's files.
 */
class MediaSkill(private val device: DeviceActions) : Skill {

    override val name = "media"
    override val summary = "Plays, pauses and skips whatever is playing"

    override val patterns = mapOf(
        "media.play_pause" to listOf(
            "play", "pause", "resume", "play music", "pause (the) music",
            "stop (the) music", "carry on",
        ),
        "media.next" to listOf(
            "next (track|song)", "skip (this|the song)", "skip",
        ),
        "media.previous" to listOf(
            "previous (track|song)", "go back a (track|song)", "last song",
        ),
    )

    override fun handle(intent: Intent): Response {
        val action = when (intent.name) {
            "media.play_pause" -> DeviceActions.MediaAction.PLAY_PAUSE
            "media.next" -> DeviceActions.MediaAction.NEXT
            "media.previous" -> DeviceActions.MediaAction.PREVIOUS
            else -> return Response.failed("The media skill cannot handle ${intent.name}.")
        }

        return if (device.media(action)) {
            Response.ok(
                when (action) {
                    DeviceActions.MediaAction.NEXT -> "Skipping."
                    DeviceActions.MediaAction.PREVIOUS -> "Going back."
                    else -> "Done."
                },
                data = mapOf("action" to action.name),
            )
        } else {
            Response.failed("Nothing is playing that I can control.")
        }
    }
}

/** Opens other apps for things OpenAssist cannot do itself. */
class HandoffSkill(private val device: DeviceActions) : Skill {

    override val name = "handoff"
    override val summary = "Opens maps, the camera, settings, and searches the web"

    override val patterns = mapOf(
        "handoff.navigate" to listOf(
            "navigate to {place:text}",
            "directions to {place:text}",
            "take me to {place:text}",
            "how do i get to {place:text}",
        ),
        "handoff.search" to listOf(
            "search for {query:text}",
            "search the web for {query:text}",
            "google {query:text}",
            "look up {query:text}",
        ),
        "handoff.camera" to listOf(
            "open (the) camera", "take a photo", "take a picture",
        ),
        "handoff.settings" to listOf(
            "open {panel:text} settings",
            "open settings",
        ),
    )

    override fun handle(intent: Intent): Response = when (intent.name) {
        "handoff.navigate" -> {
            val place = intent.string("place").orEmpty()
            if (device.navigateTo(place)) {
                Response.ok("Getting directions to $place.")
            } else {
                Response.failed("No maps app on this phone took that.")
            }
        }

        "handoff.search" -> {
            val query = intent.string("query").orEmpty()
            if (device.webSearch(query)) {
                // Said plainly: this is the one thing that leaves the phone,
                // and the user should know it is happening.
                Response.ok(
                    "Searching the web for $query. That goes to your browser.",
                    display = "Searching the web for \u201C$query\u201D\n" +
                        "This leaves your phone, in your browser.",
                )
            } else {
                Response.failed("No browser on this phone took that.")
            }
        }

        "handoff.camera" ->
            if (device.openCamera()) {
                Response.ok("Opening the camera.")
            } else {
                Response.failed("I could not open a camera app.")
            }

        "handoff.settings" -> {
            val wanted = intent.string("panel")?.lowercase()?.trim()
            val panel = when {
                wanted == null -> DeviceActions.SettingsPanel.ALL
                wanted.contains("wifi") || wanted.contains("wi fi") ->
                    DeviceActions.SettingsPanel.WIFI
                wanted.contains("bluetooth") -> DeviceActions.SettingsPanel.BLUETOOTH
                wanted.contains("sound") || wanted.contains("volume") ->
                    DeviceActions.SettingsPanel.SOUND
                wanted.contains("batter") -> DeviceActions.SettingsPanel.BATTERY
                wanted.contains("display") || wanted.contains("screen") ->
                    DeviceActions.SettingsPanel.DISPLAY
                else -> DeviceActions.SettingsPanel.ALL
            }
            if (device.openSettings(panel)) {
                Response.ok("Opening settings.")
            } else {
                Response.failed("I could not open settings.")
            }
        }

        else -> Response.failed("The handoff skill cannot handle ${intent.name}.")
    }
}

/** Silent, vibrate and back again. */
class RingerSkill(private val device: DeviceActions) : Skill {

    override val name = "ringer"
    override val summary = "Switches between silent, vibrate and ring"

    override val patterns = mapOf(
        "ringer.silent" to listOf(
            "silence (the|my) phone", "go silent", "mute (the|my) phone", "silent mode",
        ),
        "ringer.vibrate" to listOf(
            "vibrate (only)", "set (the|my) phone to vibrate", "vibrate mode",
        ),
        "ringer.normal" to listOf(
            "unmute (the|my) phone", "turn the ringer (back) on", "normal mode", "ring (out loud)",
        ),
    )

    override fun handle(intent: Intent): Response {
        val mode = when (intent.name) {
            "ringer.silent" -> DeviceActions.Ringer.SILENT
            "ringer.vibrate" -> DeviceActions.Ringer.VIBRATE
            "ringer.normal" -> DeviceActions.Ringer.NORMAL
            else -> return Response.failed("The ringer skill cannot handle ${intent.name}.")
        }

        return if (device.setRinger(mode)) {
            Response.ok(
                when (mode) {
                    DeviceActions.Ringer.SILENT -> "Silenced."
                    DeviceActions.Ringer.VIBRATE -> "Vibrate only."
                    DeviceActions.Ringer.NORMAL -> "Ringer on."
                },
                data = mapOf("mode" to mode.name),
            )
        } else {
            Response.failed(
                "Android will not let me change that without Do Not Disturb access, " +
                    "which OpenAssist does not ask for.",
            )
        }
    }
}
