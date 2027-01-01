package dev.openassist.skills.builtin

import dev.openassist.device.DeviceActions
import dev.openassist.nlu.Intent
import dev.openassist.skills.Response
import dev.openassist.skills.Skill
import java.util.Locale

/**
 * Opens apps by name.
 *
 * Matching is fuzzy because a recogniser rarely returns an app's exact label:
 * "whats app" for "WhatsApp", "g mail" for "Gmail".
 *
 * It does not expand abbreviations, so "youtube music" will not find "YT
 * Music". That needs knowledge edit distance does not have, and guessing would
 * mean opening an app nobody asked for. It refuses instead.
 */
class AppsSkill(private val device: DeviceActions) : Skill {

    override val name = "apps"
    override val summary = "Opens apps by name"

    override val patterns = mapOf(
        "apps.open" to listOf(
            "open {app:text}",
            "launch {app:text}",
            "start {app:text}",
            "go to {app:text}",
        ),
    )

    override fun handle(intent: Intent): Response {
        val wanted = intent.string("app")?.trim().orEmpty()
        if (wanted.isEmpty()) return Response.failed("I did not catch which app.")

        val apps = device.launchableApps()
        if (apps.isEmpty()) {
            return Response.failed("I cannot see the installed apps.")
        }

        val match = bestMatch(wanted, apps)
            ?: return Response.failed("I could not find an app called $wanted.")

        return if (device.launch(match.packageName)) {
            Response.ok("Opening ${match.label}.", data = mapOf("package" to match.packageName))
        } else {
            Response.failed("I found ${match.label} but could not open it.")
        }
    }

    companion object {
        /**
         * Pick the closest app name.
         *
         * Exact and prefix matches first, then containment, then a similarity
         * score with a floor: returning the nearest of a bad set would open
         * something the user never asked for, which is worse than saying no.
         */
        fun bestMatch(spoken: String, apps: List<DeviceActions.App>): DeviceActions.App? {
            val wanted = normalise(spoken)
            if (wanted.isEmpty()) return null

            val byLabel = apps.associateBy { normalise(it.label) }

            byLabel[wanted]?.let { return it }
            byLabel.entries.firstOrNull { it.key.startsWith(wanted) }?.let { return it.value }
            byLabel.entries.firstOrNull { it.key.contains(wanted) }?.let { return it.value }
            byLabel.entries.firstOrNull { wanted.contains(it.key) }?.let { return it.value }

            val scored = byLabel.entries
                .map { it.value to similarity(wanted, it.key) }
                .maxByOrNull { it.second }
                ?: return null

            return if (scored.second >= THRESHOLD) scored.first else null
        }

        private const val THRESHOLD = 0.62

        private fun normalise(text: String) = text
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9]"""), "")

        /** Similarity by edit distance, 0..1. */
        private fun similarity(left: String, right: String): Double {
            if (left == right) return 1.0
            val longest = maxOf(left.length, right.length)
            if (longest == 0) return 1.0
            return 1.0 - editDistance(left, right).toDouble() / longest
        }

        private fun editDistance(left: String, right: String): Int {
            var previous = IntArray(right.length + 1) { it }
            var current = IntArray(right.length + 1)

            for (i in 1..left.length) {
                current[0] = i
                for (j in 1..right.length) {
                    val substitution = previous[j - 1] + if (left[i - 1] == right[j - 1]) 0 else 1
                    current[j] = minOf(substitution, previous[j] + 1, current[j - 1] + 1)
                }
                val swap = previous
                previous = current
                current = swap
            }
            return previous[right.length]
        }
    }
}
