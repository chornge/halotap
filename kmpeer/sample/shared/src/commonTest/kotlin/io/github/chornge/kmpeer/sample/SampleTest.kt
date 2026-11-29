package io.github.chornge.kmpeer.sample

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SampleTest {

    @Test
    fun settingsSurviveTheRoundTrip() {
        val settings = SampleSettings(Units.MI, Accent.AMBER)

        assertEquals(settings, SampleSettings.from(settings.toPayload()))
    }

    @Test
    fun unknownSettingsFallBackToTheDefaults() {
        assertEquals(SampleSettings(), SampleSettings.from(mapOf("units" to "parsecs")))
    }

    @Test
    fun aWorkoutIsReadWithItsMinutesArrivingAsLong() {
        assertEquals(Workout(32, 5.15), Workout.from(mapOf("minutes" to 32L, "kilometers" to 5.15)))
    }

    @Test
    fun aWorkoutReadsInEitherUnit() {
        assertEquals("32 min · 5.2 km", Workout(32, 5.15).describe(Units.KM))
        assertEquals("32 min · 3.2 mi", Workout(32, 5.15).describe(Units.MI))
    }

    @Test
    fun anIncompletePayloadIsNotASessionOrAWorkout() {
        assertNull(Session.from(mapOf("name" to "Ada")))
        assertNull(Session.from(mapOf("name" to "", "token" to "")))
        assertNull(Workout.from(mapOf("minutes" to 32L)))
    }
}
