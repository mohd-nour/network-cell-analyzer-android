package com.example.netcellanalyzer

import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryTest {
    private fun point(step: Int, dbm: Int?, seconds: Int = step * 5) = SurveyPoint(seconds * 1000L, 10.0,
        50 + step * 0.0001, 5f, "Op, \"One\"", dbm, null, 4, 3, 1, 7)

    private fun entry(points: List<SurveyPoint>, started: Long = 0, name: String? = null, kind: Kind = Kind.ROUTE) =
        Entry(Session(started, kind, started, started + 90_000, null, name), points)

    @Test
    fun profileFollowsDistanceNotTime() {
        // The second walk waits a minute halfway. Its shape stays the same.
        val steady = (0..100).map { point(it, -60 - it / 2) }
        val waited = steady.map { if (it.time > 250_000) it.copy(time = it.time + 60_000) else it }
        assertEquals(entry(steady).profile, entry(waited).profile)
        assertEquals(-60, entry(steady).profile.first())
        assertEquals(-110, entry(steady).profile.last()!!, 1)
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Int) =
        assertTrue("$actual", actual in expected - delta..expected + delta)

    @Test
    fun olderSurveyIsAlwaysBefore() {
        val old = entry((0..20).map { point(it, -95) }, started = 1)
        val new = entry((0..20).map { point(it, -87) }, started = 2)
        for (c in listOf(Comparison(old, new), Comparison(new, old))) {
            assertEquals(8, c.gain)
            assertEquals(old, c.before)
            assertNull(c.caution)
        }
        assertEquals("These routes differ in length.",
            Comparison(old, entry((0..5).map { point(it, -80) }, 3)).caution)
    }

    @Test
    fun missingSignalIsCountedNotAveraged() {
        val e = entry(listOf(point(0, -80), point(1, null), point(2, null), point(3, -90)))
        assertEquals(-85, e.average)
        assertEquals(50, e.withoutSignal)
        assertNull(entry(listOf(point(0, null))).average)
    }

    @Test
    fun csvIsSafeAndComplete() {
        val points = listOf(point(0, -80), point(1, null))
        val lines = csv(listOf(entry(points, name = "=1+1") to points)).trim().split("\r\n")
        assertEquals(3, lines.size)
        assertTrue(lines[1].startsWith("\"'=1+1\","))
        assertTrue(lines[1].contains(",50.000000,10.000000,5.0,,,\"Op, \"\"One\"\"\",4G,-80,,3,1,7"))
        assertTrue(lines[2].endsWith(",4G,,,3,1,7"))
    }

    @Test
    fun kmlIsValidAndJoinsEqualSteps() {
        val points = (0..10).map { point(it, if (it < 5) -70 else -95) } + point(11, null) + point(12, -70)
        val text = kml(listOf(entry(points, name = "A & <B>") to points))
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(text.byteInputStream())
        assertEquals(4, document.getElementsByTagName("LineString").length)
        assertEquals("A & <B>", document.getElementsByTagName("name").item(1).textContent)
    }
}
