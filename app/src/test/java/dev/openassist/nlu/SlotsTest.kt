package dev.openassist.nlu

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SlotsTest {

    @Test fun `digits parse`() = assertEquals(7, Slots.parseNumber("7"))

    @Test fun `number words parse`() = assertEquals(5, Slots.parseNumber("five"))

    @Test fun `compound number words parse`() {
        assertEquals(25, Slots.parseNumber("twenty five"))
        assertEquals(25, Slots.parseNumber("twenty-five"))
    }

    @Test fun `hundreds multiply`() = assertEquals(200, Slots.parseNumber("two hundred"))

    @Test fun `nonsense is rejected`() {
        assertNull(Slots.parseNumber("banana"))
        assertNull(Slots.parseNumber(""))
    }

    @Test fun `durations convert to seconds`() {
        assertEquals(300, Slots.parseDuration("five minutes"))
        assertEquals(90, Slots.parseDuration("90 seconds"))
        assertEquals(3600, Slots.parseDuration("1 hour"))
        assertEquals(5_400, Slots.parseDuration("one hour and thirty minutes"))
    }

    @Test fun `spoken half hours convert`() {
        assertEquals(1_800, Slots.parseDuration("half an hour"))
        assertEquals(5_400, Slots.parseDuration("an hour and a half"))
    }

    @Test fun `a duration needs a unit`() {
        assertNull(Slots.parseDuration("five"))
        assertNull(Slots.parseDuration("the oven"))
    }

    @Test fun `on and off words normalise`() {
        assertEquals("on", Slots.parseOnOff("on"))
        assertEquals("on", Slots.parseOnOff("start"))
        assertEquals("off", Slots.parseOnOff("off"))
        assertEquals("off", Slots.parseOnOff("Stop"))
        assertNull(Slots.parseOnOff("sideways"))
    }

    @Test fun `percentages parse and are bounded`() {
        assertEquals(40, Slots.parsePercent("40"))
        assertEquals(40, Slots.parsePercent("40 percent"))
        assertEquals(40, Slots.parsePercent("forty percent"))
        assertNull(Slots.parsePercent("140"))
    }

    @Test fun `every declared slot type has a parser and a pattern`() {
        assertEquals(Slots.patterns.keys, Slots.parsers.keys)
    }
}
