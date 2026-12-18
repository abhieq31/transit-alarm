package io.github.abhieq31.transitalarm.geo

import io.github.abhieq31.transitalarm.data.TriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerEvaluatorTest {
    private val stopLat = 12.9716
    private val stopLon = 77.5946

    @Test
    fun arriveTriggersWhenEnteringRadius() {
        val ev = TriggerEvaluator(stopLat, stopLon, 300, TriggerType.ARRIVE)
        // ~1.1 km north
        val far = ev.onFix(Fix(stopLat + 0.01, stopLon, 15f, 1_000L))
        assertFalse(far.triggered)
        assertFalse(far.ignored)

        // ~111 m north
        val inside = ev.onFix(Fix(stopLat + 0.001, stopLon, 15f, 10_000L))
        assertTrue(inside.triggered)
    }

    @Test
    fun arriveTriggersWhenBusPassesThroughBetweenFixes() {
        val ev = TriggerEvaluator(stopLat, stopLon, 300, TriggerType.ARRIVE)
        // 1 km south
        assertFalse(ev.onFix(Fix(stopLat - 0.009, stopLon, 20f, 1_000L)).triggered)
        // 1 km north 60 seconds later — passed directly through stop
        val after = ev.onFix(Fix(stopLat + 0.009, stopLon, 20f, 61_000L))
        assertTrue(after.triggered)
    }

    @Test
    fun arriveDoesNotTriggerOnCoarseCellTowerJump() {
        val ev = TriggerEvaluator(stopLat, stopLon, 300, TriggerType.ARRIVE)
        // Very inaccurate fix (1200 m > max(300*2, 500)=600 m) placed at stop center
        val coarse = ev.onFix(Fix(stopLat, stopLon, 1200f, 1_000L))
        assertFalse(coarse.ignored)
        assertFalse(coarse.triggered)

        // Fix worse than MAX_USABLE_ACCURACY_M is ignored completely
        val unusable = ev.onFix(Fix(stopLat, stopLon, 2000f, 2_000L))
        assertTrue(unusable.ignored)
        assertFalse(unusable.triggered)
    }

    @Test
    fun arriveDoesNotInterpolateAcrossLargeTimeGap() {
        val ev = TriggerEvaluator(stopLat, stopLon, 300, TriggerType.ARRIVE)
        assertFalse(ev.onFix(Fix(stopLat - 0.009, stopLon, 20f, 1_000L)).triggered)
        // 10 minutes later (> MAX_GAP_FOR_INTERPOLATION_MS)
        assertFalse(ev.onFix(Fix(stopLat + 0.009, stopLon, 20f, 601_000L)).triggered)
    }

    @Test
    fun departRequiresEnteringFirstThenTwoConfirmedOutsideFixes() {
        val ev = TriggerEvaluator(stopLat, stopLon, 200, TriggerType.DEPART)
        // Started outside: waitingToEnter = true
        val startOutside = ev.onFix(Fix(stopLat + 0.01, stopLon, 15f, 1_000L))
        assertFalse(startOutside.triggered)
        assertTrue(startOutside.waitingToEnter)
        assertFalse(ev.wasInside)

        // Enter zone
        val inside = ev.onFix(Fix(stopLat, stopLon, 15f, 10_000L))
        assertFalse(inside.triggered)
        assertFalse(inside.waitingToEnter)
        assertTrue(ev.wasInside)

        // Single outside fix (~333m > 200 + 20m margin): 1st confirmation does not ring
        val outsideOnce = ev.onFix(Fix(stopLat + 0.003, stopLon, 15f, 20_000L))
        assertFalse(outsideOnce.triggered)

        // Second consecutive outside fix rings
        val outsideTwice = ev.onFix(Fix(stopLat + 0.004, stopLon, 15f, 30_000L))
        assertTrue(outsideTwice.triggered)
    }

    @Test
    fun departResetsCounterIfFixBouncesBackInside() {
        val ev = TriggerEvaluator(stopLat, stopLon, 200, TriggerType.DEPART, wasInside = true)
        assertFalse(ev.onFix(Fix(stopLat + 0.003, stopLon, 15f, 1_000L)).triggered)
        // Bounced back inside -> resets outsideCount
        assertFalse(ev.onFix(Fix(stopLat, stopLon, 15f, 5_000L)).triggered)
        // Next single outside fix shouldn't ring immediately
        assertFalse(ev.onFix(Fix(stopLat + 0.003, stopLon, 15f, 10_000L)).triggered)
        assertTrue(ev.onFix(Fix(stopLat + 0.004, stopLon, 15f, 15_000L)).triggered)
    }

    @Test
    fun suggestedPollingIntervalClampsBetween2sAnd60s() {
        assertEquals(2_000L, TriggerEvaluator.suggestedIntervalMillis(10.0))
        assertEquals(60_000L, TriggerEvaluator.suggestedIntervalMillis(20_000.0))
        val mid = TriggerEvaluator.suggestedIntervalMillis(900.0)
        assertEquals(10_000L, mid)
    }

    @Test
    fun etaComputesRemainingSecondsOrZeroOrNull() {
        assertEquals(0L, TriggerEvaluator.etaSeconds(200.0, 300, 10.0))
        assertNull(TriggerEvaluator.etaSeconds(1000.0, 300, 0.5))
        assertNull(TriggerEvaluator.etaSeconds(1000.0, 300, null))
        assertEquals(70L, TriggerEvaluator.etaSeconds(1000.0, 300, 10.0))
    }
}
