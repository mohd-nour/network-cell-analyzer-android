package com.example.netcellanalyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryTest {
    private val end = 1_800_000_000_000L
    private val start = end - Span.HOUR.millis

    private fun reading(minutesAgo: Int, dbm: Int, snr: Int?, operator: String = "first") =
        Reading(operator, dbm, snr, "LTE", 3, 1L, formatTime(end - minutesAgo * 60_000L))

    @Test
    fun missingSnrIsLeftOut() {
        val h = History(listOf(reading(10, -90, 12), reading(9, -80, null)), start, end)
        assertEquals(12, h.average(Mode.SNR))
        assertEquals(-85, h.average(Mode.SIGNAL))
        assertNull(History(listOf(reading(5, -90, null)), start, end).lowest(Mode.SNR))
    }

    @Test
    fun readingsLandInTheirColumnAndGapsStayEmpty() {
        val h = History(listOf(reading(59, -100, 1), reading(30, -90, 2), reading(0, -70, 3)), start, end)
        assertEquals(-100, h.slots[1].dbm)
        assertEquals(-90, h.slots[35].dbm)
        assertEquals(-70, h.slots[COLUMNS - 1].dbm)
        assertEquals(COLUMNS - 3, h.slots.count { it.dbm == null })
    }

    @Test
    fun readingsOutsideTheSpanAreIgnored() {
        val h = History(listOf(reading(61, -119, 0), reading(5, -80, 9)), start, end)
        assertEquals(-80, h.lowest(Mode.SIGNAL)?.value)
    }

    @Test
    fun anyNumberOfOperatorsIsCompared() {
        val h = History(listOf(reading(10, -80, 9), reading(9, -90, 9, "FIRST"),
            reading(8, -100, 9, "Second"), reading(7, -70, null, "third")), start, end)
        assertEquals(listOf("FIRST" to -85, "Second" to -100, "third" to -70), h.byOperator(Mode.SIGNAL))
        assertEquals(listOf("FIRST" to 9, "Second" to 9), h.byOperator(Mode.SNR))
    }

    @Test
    fun oneDotIsOneDbm() {
        assertEquals(36, litDots(-84, Mode.SIGNAL))
        assertEquals(35, litDots(-85, Mode.SIGNAL))
        assertEquals(ROWS, litDots(-44, Mode.SIGNAL))
        assertEquals(1, litDots(-130, Mode.SIGNAL))
    }

    @Test
    fun frequencyComesFromTheChannelNumber() {
        assertEquals(1815f, Bands.lteMegahertz(1300), 0.05f)
        assertEquals(3500.1f, Bands.lteMegahertz(42591), 0.05f)
        assertEquals(2140f, Bands.wcdmaMegahertz(10700), 0.05f)
        assertEquals(942.4f, Bands.wcdmaMegahertz(3012), 0.05f)
        assertEquals(945f, Bands.gsmMegahertz(50, null), 0.05f)
        assertEquals(3549.99f, Bands.nrMegahertz(636666), 0.05f)
        assertEquals(2140f, Bands.nrMegahertz(428000), 0.05f)
        assertNull(Bands.nrMegahertz(9000))
        assertEquals(24250.08f, Bands.nrMegahertz(2016667), 0.05f)
    }

    @Test
    fun bandsComeFromTheChannelNumber() {
        assertEquals(3, Bands.fromEarfcn(1300))
        assertEquals(1, Bands.fromUarfcn(10700))
        assertEquals(8, Bands.fromArfcn(50, null))
        assertEquals(3, Bands.fromArfcn(600, "262")) // Germany
        assertEquals(2, Bands.fromArfcn(600, "310")) // USA
        assertNull(Bands.fromArfcn(600, "724")) // Brazil uses both
        assertNull(Bands.fromEarfcn(Int.MAX_VALUE))
    }
}
