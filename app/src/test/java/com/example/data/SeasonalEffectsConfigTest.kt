package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonalEffectsConfigTest {
    @Test
    fun `scheduled effects respect each device local date including year boundaries`() {
        val config = SeasonalEffectsConfig(
            christmas = SeasonalEventSettings(
                enabled = true,
                scheduled = true,
                start = SeasonalDate(12, 24),
                end = SeasonalDate(12, 26)
            ),
            newYear = SeasonalEventSettings(
                enabled = true,
                scheduled = true,
                start = SeasonalDate(12, 31),
                end = SeasonalDate(1, 2)
            )
        )

        assertTrue(SeasonalEffect.CHRISTMAS in config.activeEffectsAt(SeasonalDate(12, 25)))
        assertFalse(SeasonalEffect.CHRISTMAS in config.activeEffectsAt(SeasonalDate(12, 27)))
        assertTrue(SeasonalEffect.NEW_YEAR in config.activeEffectsAt(SeasonalDate(12, 31)))
        assertTrue(SeasonalEffect.NEW_YEAR in config.activeEffectsAt(SeasonalDate(1, 1)))
        assertFalse(SeasonalEffect.NEW_YEAR in config.activeEffectsAt(SeasonalDate(1, 3)))
    }

    @Test
    fun `manual enable is available when scheduling is disabled`() {
        val alwaysOn = SeasonalEventSettings(
            enabled = true,
            scheduled = false,
            start = SeasonalDate(12, 20),
            end = SeasonalDate(12, 26)
        )
        assertTrue(alwaysOn.isActiveOn(SeasonalDate(4, 1)))
        assertEquals(SeasonalDate(1, 2), SeasonalDate.parse("01-02"))
        assertEquals(null, SeasonalDate.parse("13-42"))
    }

    @Test
    fun scheduledEffectsUseEachDeviceLocalHourAndMinute() {
        val event = SeasonalEventSettings(
            enabled = true,
            scheduled = true,
            start = SeasonalDate(12, 25),
            end = SeasonalDate(12, 25),
            startTime = SeasonalTime(14, 0),
            endTime = SeasonalTime(18, 30)
        )

        assertFalse(event.isActiveAt(SeasonalMoment(SeasonalDate(12, 25), SeasonalTime(13, 59))))
        assertTrue(event.isActiveAt(SeasonalMoment(SeasonalDate(12, 25), SeasonalTime(14, 0))))
        assertTrue(event.isActiveAt(SeasonalMoment(SeasonalDate(12, 25), SeasonalTime(18, 30))))
        assertFalse(event.isActiveAt(SeasonalMoment(SeasonalDate(12, 25), SeasonalTime(18, 31))))
    }

    @Test
    fun defaultEffectsAndGreetingsHaveSeparateLocalSchedules() {
        val defaults = SeasonalEffectsConfig()
        assertEquals(SeasonalDate(12, 19), defaults.christmas.start)
        assertEquals(SeasonalDate(12, 26), defaults.christmas.end)
        assertEquals(SeasonalDate(12, 31), defaults.newYear.start)
        assertEquals(SeasonalDate(1, 1), defaults.newYear.end)
        assertEquals(SeasonalDate(12, 25), defaults.christmasGreeting.start)
        assertEquals(SeasonalDate(12, 25), defaults.christmasGreeting.end)
        assertEquals(SeasonalDate(1, 1), defaults.newYearGreeting.start)
        assertEquals(SeasonalDate(1, 1), defaults.newYearGreeting.end)
        assertEquals(SeasonalTime(0, 0), defaults.christmas.startTime)
        assertTrue(defaults.christmas.enabled)
        assertTrue(defaults.newYear.enabled)
    }

    @Test
    fun effectsAndGreetingsCanBeScheduledIndependentlyPerDevice() {
        val config = SeasonalEffectsConfig(
            christmas = SeasonalEventSettings(
                enabled = true,
                scheduled = true,
                start = SeasonalDate(12, 19),
                end = SeasonalDate(12, 26)
            ),
            christmasGreeting = SeasonalEventSettings(
                enabled = true,
                scheduled = true,
                start = SeasonalDate(12, 25),
                end = SeasonalDate(12, 25),
                startTime = SeasonalTime(12, 0),
                endTime = SeasonalTime(20, 0)
            )
        )

        assertTrue(SeasonalEffect.CHRISTMAS in config.activeEffectsAt(SeasonalDate(12, 20)))
        assertFalse(SeasonalGreeting.CHRISTMAS in config.activeGreetingsAt(SeasonalDate(12, 20)))
        assertFalse(SeasonalGreeting.CHRISTMAS in config.activeGreetingsAt(
            SeasonalMoment(SeasonalDate(12, 25), SeasonalTime(11, 59))
        ))
        assertTrue(SeasonalGreeting.CHRISTMAS in config.activeGreetingsAt(
            SeasonalMoment(SeasonalDate(12, 25), SeasonalTime(12, 0))
        ))
    }

    @Test
    fun localTimeScheduleRoundTripsThroughPublishedConfiguration() {
        val original = SeasonalEffectsConfig(
            christmas = SeasonalEventSettings(
                enabled = true,
                scheduled = true,
                start = SeasonalDate(12, 25),
                end = SeasonalDate(12, 26),
                startTime = SeasonalTime(9, 15),
                endTime = SeasonalTime(22, 45)
            ),
            christmasGreeting = SeasonalEventSettings(
                enabled = true,
                scheduled = true,
                start = SeasonalDate(12, 25),
                end = SeasonalDate(12, 25),
                startTime = SeasonalTime(13, 0),
                endTime = SeasonalTime(15, 0)
            )
        )

        val restored = SeasonalEffectsConfig.fromFirestore(original.asFirestoreMap())
        assertEquals(original.christmas, restored.christmas)
        assertEquals(original.christmasGreeting, restored.christmasGreeting)
    }

    @Test
    fun legacyPublishedSchedulesKeepTheirPreviousGreetingUntilResaved() {
        val legacy = mapOf<String, Any?>(
            "christmasEnabled" to true,
            "christmasScheduled" to true,
            "christmasStartMonth" to 12,
            "christmasStartDay" to 20,
            "christmasEndMonth" to 12,
            "christmasEndDay" to 26
        )

        val restored = SeasonalEffectsConfig.fromFirestore(legacy)
        assertEquals(restored.christmas, restored.christmasGreeting)
    }
}
