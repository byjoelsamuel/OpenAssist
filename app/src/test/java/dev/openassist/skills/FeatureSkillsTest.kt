package dev.openassist.skills

import dev.openassist.assistant.Assistant
import dev.openassist.device.DeviceActions
import dev.openassist.skills.builtin.AlarmSkill
import dev.openassist.skills.builtin.AppsSkill
import dev.openassist.skills.builtin.ChanceSkill
import dev.openassist.skills.builtin.MathSkill
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeatureSkillsTest {

    private fun assistantWith(device: DeviceActions) = Assistant(device)

    // --- torch, volume, battery -------------------------------------------

    @Test fun `the torch turns on and off`() {
        val device = FakeDevice()
        val assistant = assistantWith(device)

        assertTrue(assistant.handle("turn on the torch").success)
        assertTrue(device.torchOn)

        assertTrue(assistant.handle("turn off the flashlight").success)
        assertFalse(device.torchOn)
    }

    @Test fun `a phone with no torch says so instead of pretending`() {
        val device = FakeDevice(hasTorch = false)
        val response = assistantWith(device).handle("turn on the torch")
        assertFalse(response.success)
    }

    @Test fun `volume is set as a percentage`() {
        val device = FakeDevice(volume = 20)
        assertTrue(assistantWith(device).handle("set the volume to 70 percent").success)
        assertEquals(70, device.volume)
    }

    @Test fun `volume steps up and down and never leaves the range`() {
        val device = FakeDevice(volume = 95)
        val assistant = assistantWith(device)

        assistant.handle("turn the volume up")
        assertEquals(100, device.volume)

        device.volume = 5
        assistant.handle("turn the volume down")
        assertEquals(0, device.volume)
    }

    @Test fun `the battery reports charge and whether it is charging`() {
        val device = FakeDevice(charge = 31, charging = true)
        val response = assistantWith(device).handle("what's the battery")
        assertTrue(response.success)
        assertEquals(31, response.data["percent"])
        assertEquals(true, response.data["charging"])
        assertTrue(response.speech.contains("charging"))
    }

    // --- opening apps ------------------------------------------------------

    @Test fun `an app opens by its exact name`() {
        val device = FakeDevice()
        assertTrue(assistantWith(device).handle("open WhatsApp").success)
        assertEquals("com.whatsapp", device.launched)
    }

    @Test fun `an app opens despite how a recogniser spells it`() {
        // These are the shapes a recogniser actually returns.
        for (spoken in listOf("whats app", "Whats App", "whatsapp")) {
            val device = FakeDevice()
            assertTrue(
                assistantWith(device).handle("open $spoken").success,
                "did not open for: $spoken",
            )
            assertEquals("com.whatsapp", device.launched, "wrong app for: $spoken")
        }
    }

    @Test fun `a partial name still finds the app`() {
        val device = FakeDevice()
        assertTrue(assistantWith(device).handle("open music").success)
        assertEquals("com.google.android.apps.youtube.music", device.launched)
    }

    @Test fun `an expanded abbreviation is not matched, and is refused cleanly`() {
        // "YT Music" for "youtube music" needs knowing that YT abbreviates
        // YouTube, which edit distance cannot work out. Recorded as a known
        // limit rather than left as a surprise: the important part is that it
        // refuses instead of opening some unrelated app.
        val device = FakeDevice()
        val response = assistantWith(device).handle("open youtube music")
        assertFalse(response.success)
        assertNull(device.launched)
    }

    @Test fun `an unknown app is refused rather than opening the nearest thing`() {
        // Opening something the user did not ask for is worse than saying no.
        val device = FakeDevice()
        val response = assistantWith(device).handle("open Photoshop")
        assertFalse(response.success)
        assertNull(device.launched)
    }

    @Test fun `app matching is not fooled by an empty list`() {
        assertNull(AppsSkill.bestMatch("whatsapp", emptyList()))
    }

    // --- alarms ------------------------------------------------------------

    @Test fun `an alarm is handed to the clock app`() {
        val device = FakeDevice()
        assertTrue(assistantWith(device).handle("set an alarm for 7 30").success)
        assertEquals(7 to 30, device.alarm)
    }

    @Test fun `an alarm on the hour needs no minutes`() {
        val device = FakeDevice()
        assertTrue(assistantWith(device).handle("set an alarm for 6").success)
        assertEquals(6 to 0, device.alarm)
    }

    @Test fun `no clock app means the alarm is refused, not silently dropped`() {
        val device = FakeDevice(clockAppPresent = false)
        assertFalse(assistantWith(device).handle("set an alarm for 7 30").success)
    }

    @Test fun `alarm times read back the way people say them`() {
        assertEquals("7 AM", AlarmSkill.spoken(7, 0))
        assertEquals("7 30 AM", AlarmSkill.spoken(7, 30))
        assertEquals("12 AM", AlarmSkill.spoken(0, 0))
        assertEquals("12 PM", AlarmSkill.spoken(12, 0))
        assertEquals("11 05 PM", AlarmSkill.spoken(23, 5))
    }

    // --- arithmetic --------------------------------------------------------

    @Test fun `arithmetic works in digits and in words`() {
        val assistant = assistantWith(FakeDevice())
        assertEquals("12", assistant.handle("what's 7 plus 5").speech)
        assertEquals("12", assistant.handle("what's seven plus five").speech)
        assertEquals("2", assistant.handle("what's 7 minus 5").speech)
        assertEquals("35", assistant.handle("what's 7 times 5").speech)
    }

    @Test fun `percentages of a total are worked out`() {
        assertEquals("12", assistantWith(FakeDevice()).handle("what's 15 percent of 80").speech)
    }

    @Test fun `dividing by zero is refused rather than returning infinity`() {
        val response = assistantWith(FakeDevice()).handle("what's 7 divided by 0")
        assertFalse(response.success)
    }

    @Test fun `whole answers are not read out with decimals`() {
        assertEquals("4", MathSkill.format(4.0))
        assertEquals("4.5", MathSkill.format(4.5))
        assertEquals("3.33", MathSkill.format(10.0 / 3.0))
    }

    // --- chance ------------------------------------------------------------

    @Test fun `a coin lands on one of two faces`() {
        val skill = ChanceSkill(Random(3))
        val response = skill.handle(dev.openassist.nlu.Intent("chance.coin"))
        assertTrue(response.speech in listOf("Heads.", "Tails."))
    }

    @Test fun `a die stays within its faces over many rolls`() {
        val skill = ChanceSkill(Random(11))
        repeat(200) {
            val value = skill.handle(dev.openassist.nlu.Intent("chance.die")).data["value"] as Int
            assertTrue(value in 1..6, "rolled outside the die: $value")
        }
    }

    @Test fun `a backwards range is refused`() {
        val assistant = assistantWith(FakeDevice())
        assertFalse(assistant.handle("pick a number between 90 and 10").success)
    }

    // --- intro and wiring --------------------------------------------------

    @Test fun `the assistant explains itself when asked`() {
        val response = assistantWith(FakeDevice()).handle("how does this work")
        assertTrue(response.success)
        assertTrue(response.display.contains("side button"))
    }

    @Test fun `help lists the new skills`() {
        val shown = assistantWith(FakeDevice()).handle("what can you do").display
        for (expected in listOf("torch", "apps", "arithmetic", "alarm")) {
            assertTrue(shown.contains(expected, ignoreCase = true), "help omits: $expected")
        }
    }

    @Test fun `without a phone the assistant still answers everything else`() {
        // The setup screen builds one of these to list capabilities.
        val assistant = Assistant()
        assertTrue(assistant.handle("what time is it").success)
        assertTrue(assistant.handle("what's 2 plus 2").success)
        assertFalse(assistant.handle("turn on the torch").success)
    }

    @Test fun `no two skills claim the same intent`() {
        // Registration throws on a clash, so building it at all proves this;
        // the assertion states the intent so a future clash reads clearly.
        assertTrue(assistantWith(FakeDevice()).capabilities().isNotEmpty())
    }
}
