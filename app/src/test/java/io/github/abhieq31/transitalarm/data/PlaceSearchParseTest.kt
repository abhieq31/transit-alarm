package io.github.abhieq31.transitalarm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceSearchParseTest {
    @Test
    fun parsesValidCommaAndSpaceSeparatedCoordinates() {
        val p1 = PlaceSearch.parseCoordinates("12.9716, 77.5946")
        assertNotNull(p1)
        assertEquals(12.9716, p1!!.latitude, 1e-6)
        assertEquals(77.5946, p1.longitude, 1e-6)

        val p2 = PlaceSearch.parseCoordinates(" -33.8688   151.2093 ")
        assertNotNull(p2)
        assertEquals(-33.8688, p2!!.latitude, 1e-6)
        assertEquals(151.2093, p2.longitude, 1e-6)
    }

    @Test
    fun rejectsOutOfRangeAndNonCoordinateQueries() {
        assertNull(PlaceSearch.parseCoordinates("91.0, 77.5"))
        assertNull(PlaceSearch.parseCoordinates("12.9, -181.0"))
        assertNull(PlaceSearch.parseCoordinates("Silk Board Junction"))
        assertNull(PlaceSearch.parseCoordinates(""))
    }
}
