package com.example.netcellanalyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SurveyTest {
    // 0.0001 degrees of latitude is about 11.1 m
    private fun point(step: Int, dbm: Int?, cell: Long? = 1, generation: Int = 4, x: Double = 10.0) =
        SurveyPoint(step * 5_000L, x, 50 + step * 0.0001, 5f, "", dbm, null, generation, 3, cell, cell?.toInt())

    @Test
    fun distanceFollowsLatitude() {
        val a = point(0, -80)
        assertEquals(111.2, metresBetween(a, a.copy(y = 50.001)), 0.5)
        assertEquals(71.5, metresBetween(a, a.copy(x = 10.001)), 0.5) // narrower up north
        assertEquals(222.4, metresBetween(a.copy(x = 179.999, y = 0.0), a.copy(x = -179.999, y = 0.0)), 1.0)
    }

    @Test
    fun routeCountsWhatHappened() {
        val route = Route(listOf(point(0, -80, 1, 5), point(1, -85, 1, 5), point(2, -90, 2, 4),
            point(3, null, null, 0), point(4, null, null, 0), point(5, -95, 3, 4), point(6, -90, 3, 5)))
        assertEquals(66.7, route.metres, 0.5)
        assertEquals(22.2, route.metresWithoutSignal, 0.5)
        assertEquals(2, route.cellChanges)
        assertEquals(1, route.downgrades)
        assertEquals(listOf("No signal, 20 m", "5G to 4G", "Cell 3"), route.marks.map { it.label })
    }

    @Test
    fun standingStillIsNotDistance() {
        val still = (0..20).map { point(0, -80).copy(time = it * 10_000L, y = 50 + (it % 2) * 0.00003) }
        assertEquals(0.0, Route(still).metres, 0.01)
        assertFalse(worthSaving(still[0], still[0].copy(time = 3_000)))
        assertTrue(worthSaving(still[0], still[0].copy(time = 10_000)))
    }

    @Test
    fun gpsGlitchIsNotDistance() {
        val away = point(1, -80, x = 40.0)
        assertTrue(impossible(point(0, -80), away))
        assertEquals(11.1, Route(listOf(away.copy(time = 0), point(1, -80), point(2, -80))).metres, 0.1)
    }

    @Test
    fun mapIsThickerWhereSignalIsStronger() {
        fun lit(dbm: Int) = (0..20).map { point(it, dbm) }.let { routeMap(it, emptyList(), 70, 60) }
            .radii.count { it > 0.15f }
        assertTrue(lit(-65) > 2 * lit(-110))
        val lost = routeMap((0..20).map { point(it, null) }, emptyList(), 70, 60)
        assertTrue(lost.hollow.size > 5 && lost.radii.all { it == 0f })
    }

    @Test
    fun longPauseLeavesAGap() {
        val far = point(200, -80).copy(time = 1_000_000)
        val near = routeMap(listOf(point(0, -80), far.copy(time = 20_000)), emptyList(), 70, 60)
        val gap = routeMap(listOf(point(0, -80), far), emptyList(), 70, 60)
        assertTrue(gap.radii.count { it > 0 } < near.radii.count { it > 0 } / 3)
    }

    @Test
    fun alarmSoundsOncePerDip() {
        val alarm = Alarm()
        assertEquals(listOf(false, true, false, false, true),
            listOf(-100, -112, -109, -100, null).map { alarm.check(it, -110) })
    }

    @Test
    fun scaleIsARoundNumber() {
        assertEquals(200, roundDistance(499.0))
        assertEquals(500, roundDistance(500.0))
        assertEquals(1, roundDistance(0.4))
    }
}
