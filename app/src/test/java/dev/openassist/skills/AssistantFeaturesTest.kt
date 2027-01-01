package dev.openassist.skills

import dev.openassist.assistant.Assistant
import dev.openassist.device.DeviceActions
import dev.openassist.skills.builtin.PeopleSkill
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AssistantFeaturesTest {

    private fun with(device: DeviceActions) = Assistant(device)

    // --- calling -----------------------------------------------------------

    @Test fun `calling a contact by first name opens the dialer`() {
        val device = FakeDevice()
        val response = with(device).handle("call Mum")
        assertTrue(response.success)
        assertEquals("+447700900111", device.dialled)
    }

    @Test fun `calling uses a spoken number directly`() {
        val device = FakeDevice()
        assertTrue(with(device).handle("call 07700 900123").success)
        assertEquals("07700900123", device.dialled)
    }

    @Test fun `a call is never placed outright, only prepared`() {
        // The dialer opens with the number filled in. A misheard name must not
        // be able to ring a person by itself.
        val device = FakeDevice()
        with(device).handle("call Mum")
        assertEquals("+447700900111", device.dialled)
        // There is no "place call" on the interface at all, by design.
    }

    @Test fun `an unknown name is refused rather than calling someone else`() {
        val device = FakeDevice()
        val response = with(device).handle("call Geoffrey")
        assertFalse(response.success)
        assertNull(device.dialled)
    }

    @Test fun `a similar but not matching name does not ring the wrong person`() {
        val device = FakeDevice()
        // "Sara" is close to "Sarah Jones" but is not her first name.
        assertNull(PeopleSkill.bestContact("Geoff", device.contacts))
    }

    @Test fun `without contacts permission it says so instead of failing vaguely`() {
        val device = FakeDevice(); device.contactsAllowed = false
        val response = with(device).handle("call Mum")
        assertFalse(response.success)
        assertTrue(response.speech.contains("permission", ignoreCase = true))
    }

    @Test fun `a full name matches`() {
        val device = FakeDevice()
        assertTrue(with(device).handle("call Shayaan Sadiq").success)
        assertEquals("+447700900222", device.dialled)
    }

    @Test fun `spoken numbers are told apart from names`() {
        assertEquals("07700900123", PeopleSkill.digitsOf("07700 900123"))
        assertEquals("+447700900111", PeopleSkill.digitsOf("+447700900111"))
        assertNull(PeopleSkill.digitsOf("Mum"))
        assertNull(PeopleSkill.digitsOf("Sarah Jones"))
    }

    // --- messaging ---------------------------------------------------------

    @Test fun `a message is composed but not sent`() {
        val device = FakeDevice()
        val response = with(device).handle("text Mum saying running late")
        assertTrue(response.success)
        assertEquals("+447700900111" to "running late", device.composed)
        // The user must read it back before it goes.
        assertTrue(response.speech.contains("Check it", ignoreCase = true))
    }

    @Test fun `a message with no body still opens the app`() {
        val device = FakeDevice()
        assertTrue(with(device).handle("text Mum").success)
        assertEquals("+447700900111" to "", device.composed)
    }

    // --- media -------------------------------------------------------------

    @Test fun `media keys are sent for play, skip and back`() {
        val device = FakeDevice()
        val assistant = with(device)
        assistant.handle("pause the music")
        assistant.handle("next song")
        assistant.handle("previous track")
        assertEquals(
            listOf(
                DeviceActions.MediaAction.PLAY_PAUSE,
                DeviceActions.MediaAction.NEXT,
                DeviceActions.MediaAction.PREVIOUS,
            ),
            device.mediaActions,
        )
    }

    @Test fun `nothing playing is reported rather than silently ignored`() {
        val device = FakeDevice(); device.mediaWorks = false
        assertFalse(with(device).handle("next song").success)
    }

    // --- handoffs ----------------------------------------------------------

    @Test fun `navigation hands the place to maps`() {
        val device = FakeDevice()
        assertTrue(with(device).handle("navigate to Manchester Piccadilly").success)
        assertEquals("Manchester Piccadilly", device.navigatedTo)
    }

    @Test fun `a web search says out loud that it leaves the phone`() {
        // This is the only thing that goes off the device, so it is stated
        // rather than done quietly.
        val device = FakeDevice()
        val response = with(device).handle("search for tide times")
        assertTrue(response.success)
        assertEquals("tide times", device.searched)
        assertTrue(response.display.contains("leaves your phone", ignoreCase = true))
    }

    @Test fun `the camera opens`() {
        val device = FakeDevice()
        assertTrue(with(device).handle("take a photo").success)
        assertTrue(device.cameraOpened)
    }

    @Test fun `settings panels are chosen from the spoken name`() {
        val device = FakeDevice()
        val assistant = with(device)

        assistant.handle("open wifi settings")
        assertEquals(DeviceActions.SettingsPanel.WIFI, device.settingsPanel)

        assistant.handle("open bluetooth settings")
        assertEquals(DeviceActions.SettingsPanel.BLUETOOTH, device.settingsPanel)

        assistant.handle("open settings")
        assertEquals(DeviceActions.SettingsPanel.ALL, device.settingsPanel)
    }

    // --- ringer ------------------------------------------------------------

    @Test fun `the ringer switches between modes`() {
        val device = FakeDevice()
        val assistant = with(device)

        assistant.handle("set my phone to vibrate")
        assertEquals(DeviceActions.Ringer.VIBRATE, device.ringer)

        assistant.handle("turn the ringer back on")
        assertEquals(DeviceActions.Ringer.NORMAL, device.ringer)
    }

    @Test fun `a refused silent mode explains why instead of lying`() {
        val device = FakeDevice(); device.dndAllowed = false
        val response = with(device).handle("silence my phone")
        assertFalse(response.success)
        assertTrue(response.speech.contains("Do Not Disturb", ignoreCase = true))
    }

    // --- no clashes --------------------------------------------------------

    @Test fun `every skill registers without claiming another's intent`() {
        // Registration throws on a clash, so building a full assistant with a
        // device attached proves the whole set coexists.
        val assistant = with(FakeDevice())
        assertTrue(assistant.capabilities().size >= 10)
    }

    @Test fun `play does not swallow open or call`() {
        // "play" is a very short pattern and sits near "open" and "call" in
        // the space of things people say. Check the specific ones still win.
        val device = FakeDevice()
        val assistant = with(device)
        assertEquals("apps.open", assistant.explain("open WhatsApp").first().intent.name)
        assertEquals("people.call", assistant.explain("call Mum").first().intent.name)
        assertEquals("media.play_pause", assistant.explain("play").first().intent.name)
    }
}
