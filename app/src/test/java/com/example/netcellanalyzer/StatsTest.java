package com.example.netcellanalyzer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class StatsTest {
    private static Reading r(String operator, int dbm, Integer snr, String type) {
        return new Reading(operator, dbm, snr, type, null, null, "2026-12-30 10:00:00");
    }

    @Test
    public void missingSnrDoesNotAffectTheAverage() {
        Stats s = new Stats(Arrays.asList(r("alfa", -90, 12, "LTE"), r("alfa", -90, null, "LTE")));
        assertEquals(12f, s.averageSnr, 0.001f);
        assertNull(new Stats(Collections.singletonList(r("alfa", -90, null, "LTE"))).averageSnr);
    }

    @Test
    public void everyGenerationIsCountedAsItself() {
        Stats s = new Stats(Arrays.asList(r("alfa", -80, 9, "5G"), r("alfa", -90, 9, "LTE"),
                r("alfa", -95, null, "HSDPA"), r("alfa", -100, null, "EDGE")));
        for (int g = 2; g <= 5; g++) assertEquals(25f, s.generationShare.get(g), 0.001f);
        assertEquals(-80f, s.averagePower.get(5), 0.001f);
        assertEquals(-90f, s.averagePower.get(4), 0.001f);
        assertEquals(-95f, s.averagePower.get(3), 0.001f);
        assertEquals(-100f, s.averagePower.get(2), 0.001f);
    }

    @Test
    public void otherOperatorsAreNotCountedAsTouch() {
        Stats s = new Stats(Arrays.asList(r("alfa", -80, 9, "LTE"), r("ALFA", -80, 9, "LTE"),
                r("alfa", -80, 9, "LTE"), r("touch", -80, 9, "LTE"), r("touch", -80, 9, "LTE"),
                r("Roaming", -80, 9, "LTE")));
        assertEquals(50f, s.operatorShare.get("Alfa"), 0.001f);
        assertEquals(100f / 3, s.operatorShare.get("Touch"), 0.001f);
        assertEquals(100f / 6, s.operatorShare.get(Stats.OTHER), 0.001f);
    }

    @Test
    public void emptyRangeIsSafe() {
        Stats s = new Stats(Collections.emptyList());
        assertEquals(0, s.count);
        assertTrue(s.operatorShare.isEmpty() && s.averagePower.isEmpty());
        assertNull(s.averageSnr);
    }

    @Test
    public void bandsComeFromTheChannelNumber() {
        assertEquals(3, (int) Bands.fromEarfcn(1300));
        assertEquals(20, (int) Bands.fromEarfcn(6300));
        assertEquals(1, (int) Bands.fromUarfcn(10700));
        assertEquals(8, (int) Bands.fromArfcn(50));
        assertEquals(1800, (int) Bands.megahertz(3));
        assertNull(Bands.fromEarfcn(Integer.MAX_VALUE));
    }
}
