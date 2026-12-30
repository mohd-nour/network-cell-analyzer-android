package com.example.netcellanalyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CellDetailTest {
    @Test
    fun cellNumberSplitsIntoSiteAndSector() {
        assertEquals(listOf("eNodeB" to "184", "Sector" to "4"), lteIds(47108))
        assertEquals(listOf("eNodeB" to null, "Sector" to null), lteIds(null))
    }

    @Test
    fun timingAdvanceBecomesDistance() {
        assertEquals("630 m", distance(metres(4, 7)!!)) // seven full steps, inside the eighth
        assertEquals("80 m", distance(metres(4, 0)!!))
        assertEquals("1.1 km", distance(metres(2, 1)!!))
        assertNull(metres(3, 5))
        assertNull(metres(4, -1))
    }
}
