package io.github.abhieq31.transitalarm.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    @Test
    fun samePointHasZeroDistance() {
        assertEquals(0.0, Geo.distanceMeters(12.9716, 77.5946, 12.9716, 77.5946), 1e-6)
    }

    @Test
    fun oneDegreeLatitudeIsAbout111Km() {
        val d = Geo.distanceMeters(12.0, 77.0, 13.0, 77.0)
        assertTrue("Expected ~111.2 km, got $d", d in 111_000.0..111_400.0)
    }

    @Test
    fun distanceIsSymmetric() {
        val d1 = Geo.distanceMeters(12.9716, 77.5946, 13.0358, 77.5970)
        val d2 = Geo.distanceMeters(13.0358, 77.5970, 12.9716, 77.5946)
        assertEquals(d1, d2, 1e-6)
    }

    @Test
    fun pointOnSegmentHasNearZeroDistance() {
        // Midpoint between (12.90, 77.50) and (13.00, 77.50) is (12.95, 77.50)
        val d = Geo.distanceToSegmentMeters(12.95, 77.50, 12.90, 77.50, 13.00, 77.50)
        assertTrue("Expected ~0m, got $d", d < 1.0)
    }

    @Test
    fun segmentDistanceClampsToEndpoints() {
        // Point further south than segment A=(12.95, 77.50) -> B=(13.00, 77.50)
        val expected = Geo.distanceMeters(12.94, 77.50, 12.95, 77.50)
        val actual = Geo.distanceToSegmentMeters(12.94, 77.50, 12.95, 77.50, 13.00, 77.50)
        assertEquals(expected, actual, 15.0)
    }
}
