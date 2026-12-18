package io.github.abhieq31.transitalarm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlarmSerializationTest {
    @Test
    fun alarmJsonRoundTripPreservesFields() {
        val original = Alarm(
            id = 7,
            label = "Home bus stop",
            latitude = 12.9716,
            longitude = 77.5946,
            placeName = "Majestic Bus Station",
            radiusMeters = 450,
            trigger = TriggerType.DEPART,
            ringtoneUri = "content://media/external/audio/media/42",
            ringtoneTitle = "Morning Bell",
            vibrate = true,
            gradualVolume = true,
            snoozeMinutes = 10,
            silenceAfterMinutes = 15,
            scheduleEnabled = true,
            repeatDays = setOf(1, 3, 5),
            startHour = 18,
            startMinute = 45,
            giveUpMinutes = 240,
        )
        val decoded = Alarm.fromJson(original.toJson())
        assertEquals(original, decoded)
    }

    @Test
    fun tripJsonRoundTripPreservesFields() {
        val original = Trip(
            alarmId = 7,
            phase = TripPhase.SNOOZED,
            armedAtMillis = 1_700_000_000_000L,
            wasInside = true,
            snoozeUntilMillis = 1_700_000_300_000L,
        )
        val decoded = Trip.fromJson(original.toJson())
        assertEquals(original, decoded)
    }

    @Test
    fun sanitizedClampsOutOfRangeValuesAndRejectsUnsafeUris() {
        val dirty = Alarm(
            id = 1,
            label = "x".repeat(500),
            latitude = Double.NaN,
            longitude = 250.0,
            placeName = "  Central  ",
            radiusMeters = 5,
            ringtoneUri = "https://evil.example/payload.mp3",
            snoozeMinutes = 999,
            silenceAfterMinutes = -5,
            repeatDays = setOf(0, 1, 7, 9),
            startHour = 99,
            startMinute = -1,
            giveUpMinutes = 1,
        ).sanitized()

        assertEquals(200, dirty.label.length)
        assertEquals(0.0, dirty.latitude, 0.0)
        assertEquals(180.0, dirty.longitude, 0.0)
        assertEquals("Central", dirty.placeName)
        assertEquals(Alarm.MIN_RADIUS, dirty.radiusMeters)
        assertNull(dirty.ringtoneUri)
        assertEquals(60, dirty.snoozeMinutes)
        assertEquals(0, dirty.silenceAfterMinutes)
        assertEquals(setOf(1, 7), dirty.repeatDays)
        assertEquals(23, dirty.startHour)
        assertEquals(0, dirty.startMinute)
        assertEquals(15, dirty.giveUpMinutes)
    }

    @Test
    fun sanitizedRejectsPathTraversalAndOversizedUris() {
        val traversal = Alarm(
            id = 2,
            label = "Test",
            latitude = 12.0,
            longitude = 77.0,
            placeName = "Stop",
            ringtoneUri = "content://provider/../secret",
        ).sanitized()
        assertNull(traversal.ringtoneUri)

        val fileUri = Alarm(
            id = 3,
            label = "Test",
            latitude = 12.0,
            longitude = 77.0,
            placeName = "Stop",
            ringtoneUri = "file:///data/local/tmp/a.mp3",
        ).sanitized()
        assertNull(fileUri.ringtoneUri)

        val validResource = Alarm(
            id = 4,
            label = "Test",
            latitude = 12.0,
            longitude = 77.0,
            placeName = "Stop",
            ringtoneUri = "android.resource://pkg/123",
        ).sanitized()
        assertEquals("android.resource://pkg/123", validResource.ringtoneUri)
    }

    @Test
    fun sanitizedStripsControlAndBidiCharsAndRejectsWhitespaceUris() {
        val nasty = Alarm(
            id = 5,
            label = "Home\u202EStop\u0000\n",
            latitude = 12.9,
            longitude = 77.5,
            placeName = "\u2066Silk\u200F Board\u2069",
            ringtoneUri = "content://media/audio/1 2",
            ringtoneTitle = "Ring\u0007Tone\u202B",
        ).sanitized()

        assertEquals("HomeStop", nasty.label)
        assertEquals("Silk Board", nasty.placeName)
        assertEquals("RingTone", nasty.ringtoneTitle)
        assertNull(nasty.ringtoneUri)
    }
}
