package dev.openassist

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives a timer coming due.
 *
 * A stub in v0.1: timers are tracked in the session and do not yet survive it.
 * Wiring this to AlarmManager is the next milestone, and the gap is recorded in
 * the README rather than hidden behind a receiver that looks finished.
 */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Intentionally empty until timers are scheduled through AlarmManager.
    }
}
