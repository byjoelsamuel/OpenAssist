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

    // --- people ------------------------------------------------------------

    var contactsAllowed = true
    var contacts: List<DeviceActions.Contact> = listOf(
        DeviceActions.Contact("Mum", "+447700900111"),
        DeviceActions.Contact("Shayaan Sadiq", "+447700900222"),
        DeviceActions.Contact("Sarah Jones", "+447700900333"),
    )
    var dialled: String? = null
    var composed: Pair<String, String>? = null

    override fun canReadContacts() = contactsAllowed

    override fun findContacts(name: String): List<DeviceActions.Contact> =
        if (contactsAllowed) contacts else emptyList()

    override fun dial(number: String): Boolean {
        dialled = number
        return true
    }

    override fun composeMessage(number: String, body: String): Boolean {
        composed = number to body
        return true
    }

    // --- handoffs ----------------------------------------------------------

    var mediaActions = mutableListOf<DeviceActions.MediaAction>()
    var mediaWorks = true
    var navigatedTo: String? = null
    var searched: String? = null
    var cameraOpened = false
    var settingsPanel: DeviceActions.SettingsPanel? = null
    var ringer = DeviceActions.Ringer.NORMAL
    var dndAllowed = true

    override fun media(action: DeviceActions.MediaAction): Boolean {
        if (!mediaWorks) return false
        mediaActions += action
        return true
    }

    override fun navigateTo(place: String): Boolean {
        navigatedTo = place
        return true
    }

    override fun webSearch(query: String): Boolean {
        searched = query
        return true
    }

    override fun openCamera(): Boolean {
        cameraOpened = true
        return true
    }

    override fun openSettings(panel: DeviceActions.SettingsPanel): Boolean {
        settingsPanel = panel
        return true
    }

    override fun setRinger(mode: DeviceActions.Ringer): Boolean {
        if (mode == DeviceActions.Ringer.SILENT && !dndAllowed) return false
        ringer = mode
        return true
    }
}
