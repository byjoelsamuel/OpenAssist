package dev.openassist.device

/**
 * The things a skill can ask of the phone.
 *
 * An interface rather than direct calls so skills stay free of Android and
 * testable on a build machine. The real implementation is
 * [AndroidDeviceActions]; tests use a fake.
 */
interface DeviceActions {

    data class App(val label: String, val packageName: String)

    /** Torch on or off. Returns false when the phone has no torch. */
    fun setTorch(on: Boolean): Boolean

    /** Media volume as a percentage, 0..100. */
    fun volumePercent(): Int

    /** Set media volume, 0..100. Returns the value actually applied. */
    fun setVolumePercent(percent: Int): Int

    /** Battery charge, 0..100, and whether it is charging. */
    fun battery(): Pair<Int, Boolean>

    /** Installed apps that can be launched. */
    fun launchableApps(): List<App>

    /** Launch an app. Returns false when it could not be started. */
    fun launch(packageName: String): Boolean

    /** Hand the system an alarm for this time. Returns false if nothing took it. */
    fun setAlarm(hour: Int, minute: Int): Boolean

    // --- people ------------------------------------------------------------

    data class Contact(val name: String, val number: String)

    /** Whether the user has allowed contacts to be read. */
    fun canReadContacts(): Boolean

    /** Contacts whose name resembles this. Empty when not permitted. */
    fun findContacts(name: String): List<Contact>

    /**
     * Open the dialer with this number filled in.
     *
     * OpenAssist does not place calls itself. That needs CALL_PHONE, and a
     * misheard name dialling someone unprompted is a worse failure than one
     * extra tap.
     */
    fun dial(number: String): Boolean

    /** Open the messaging app with the recipient and body filled in. */
    fun composeMessage(number: String, body: String): Boolean

    // --- handing off to other apps ----------------------------------------

    enum class MediaAction { PLAY_PAUSE, NEXT, PREVIOUS, STOP }

    /** Send a media key to whatever is playing. */
    fun media(action: MediaAction): Boolean

    /** Open maps with directions to a place. */
    fun navigateTo(place: String): Boolean

    /** Hand a query to the browser. Leaves the device, and says so. */
    fun webSearch(query: String): Boolean

    fun openCamera(): Boolean

    enum class SettingsPanel { WIFI, BLUETOOTH, SOUND, BATTERY, DISPLAY, ALL }

    fun openSettings(panel: SettingsPanel): Boolean

    enum class Ringer { NORMAL, VIBRATE, SILENT }

    /** Change the ringer. Returns false when the system refuses. */
    fun setRinger(mode: Ringer): Boolean
}
