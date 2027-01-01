package dev.openassist.skills.builtin

import dev.openassist.device.DeviceActions
import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill

/** Torch, volume and battery. */
class DeviceSkill(private val device: DeviceActions) : Skill {

    override val name = "device"
    override val summary = "Controls the torch and volume, and reads the battery"

    override val patterns = mapOf(
        "device.torch" to listOf(
            "turn {state:onoff} (the) torch",
            "turn {state:onoff} (the) flashlight",
            "turn {state:onoff} (the) light",
            "torch {state:onoff}",
            "flashlight {state:onoff}",
        ),
        "device.volume_set" to listOf(
            "set (the) volume to {level:percent}",
            "volume {level:percent}",
            "turn (the) volume to {level:percent}",
        ),
        "device.volume_up" to listOf(
            "turn (the) volume up",
            "volume up",
            "louder",
            "turn it up",
        ),
        "device.volume_down" to listOf(
            "turn (the) volume down",
            "volume down",
            "quieter",
            "turn it down",
        ),
        "device.volume_query" to listOf(
            "whats (the) volume",
            "what is (the) volume",
            "how loud is it",
        ),
        "device.battery" to listOf(
            "whats (the) battery",
            "what is (the) battery",
            "battery (level)",
            "how much battery (is left)",
            "hows (the) battery",
        ),
    )

    override fun handle(intent: Intent): Response {
        return when (intent.name) {
            "device.torch" -> torch(intent)
            "device.volume_set" -> {
                val level = intent.int("level")
                    ?: return Response.failed("I did not catch what to set it to.")
                volume(level)
            }
            "device.volume_up" -> volume(device.volumePercent() + STEP)
            "device.volume_down" -> volume(device.volumePercent() - STEP)
            "device.volume_query" ->
                Response.ok("The volume is ${device.volumePercent()} percent.")
            "device.battery" -> battery()
            else -> Response.failed("The device skill cannot handle ${intent.name}.")
        }
    }

    private fun torch(intent: Intent): Response {
        val on = intent.string("state") == "on"
        return if (device.setTorch(on)) {
            Response.ok(
                if (on) "Torch on." else "Torch off.",
                data = mapOf("on" to on),
            )
        } else {
            Response.failed("This phone has no torch I can reach.")
        }
    }

    private fun volume(target: Int): Response {
        val applied = device.setVolumePercent(target.coerceIn(0, 100))
        return Response.ok(
            if (applied == 0) "Volume off." else "Volume $applied percent.",
            data = mapOf("percent" to applied),
        )
    }

    private fun battery(): Response {
        val (level, charging) = device.battery()
        val charge = if (charging) ", and charging" else ""
        return Response.ok(
            "Battery is at $level percent$charge.",
            data = mapOf("percent" to level, "charging" to charging),
        )
    }

    private companion object {
        const val STEP = 15
    }
}
