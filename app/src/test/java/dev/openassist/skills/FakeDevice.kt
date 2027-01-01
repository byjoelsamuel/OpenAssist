package dev.openassist.skills

import dev.openassist.device.DeviceActions

/** A phone that records what was asked of it. */
class FakeDevice(
    var hasTorch: Boolean = true,
    var volume: Int = 50,
    var charge: Int = 72,
    var charging: Boolean = false,
    var apps: List<DeviceActions.App> = listOf(
        DeviceActions.App("WhatsApp", "com.whatsapp"),
        DeviceActions.App("YT Music", "com.google.android.apps.youtube.music"),
        DeviceActions.App("Gmail", "com.google.android.gm"),
        DeviceActions.App("Maps", "com.google.android.apps.maps"),
    ),
    var clockAppPresent: Boolean = true,
) : DeviceActions {

    var torchOn = false
    var launched: String? = null
    var alarm: Pair<Int, Int>? = null

    override fun setTorch(on: Boolean): Boolean {
        if (!hasTorch) return false
        torchOn = on
        return true
    }

    override fun volumePercent() = volume

    override fun setVolumePercent(percent: Int): Int {
        volume = percent.coerceIn(0, 100)
        return volume
    }

    override fun battery() = charge to charging

    override fun launchableApps() = apps

    override fun launch(packageName: String): Boolean {
        if (apps.none { it.packageName == packageName }) return false
        launched = packageName
        return true
    }

    override fun setAlarm(hour: Int, minute: Int): Boolean {
        if (!clockAppPresent) return false
        alarm = hour to minute
        return true
    }
}
