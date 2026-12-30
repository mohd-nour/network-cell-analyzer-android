package com.example.netcellanalyzer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** The numbers behind the four charts, for one range of readings. */
public class Stats {
    public static final String OTHER = "Other";

    /** Share of readings per operator, in percent. At most two operators plus "Other". */
    public final Map<String, Float> operatorShare = new LinkedHashMap<>();
    /** Share of readings per generation (2 to 5), in percent, newest first. 0 is unknown. */
    public final Map<Integer, Float> generationShare = new TreeMap<>((a, b) -> b - a);
    /** Average signal power per generation in dBm, newest first. */
    public final Map<Integer, Float> averagePower = new TreeMap<>((a, b) -> b - a);
    /** Average SNR in dB, or null when no reading in the range had one. */
    public final Float averageSnr;
    public final int count;

    public Stats(List<Reading> readings) {
        count = readings.size();
        Map<String, Integer> operators = new HashMap<>();
        Map<Integer, Integer> generations = new HashMap<>();
        Map<Integer, Long> power = new HashMap<>();
        long snrSum = 0;
        int snrCount = 0;
        for (Reading r : readings) {
            operators.merge(displayName(r.operator), 1, Integer::sum);
            int generation = Reading.generation(r.networkType);
            generations.merge(generation, 1, Integer::sum);
            power.merge(generation, (long) r.dbm, Long::sum);
            if (r.snr != null) {
                snrSum += r.snr;
                snrCount++;
            }
        }
        averageSnr = snrCount == 0 ? null : (float) snrSum / snrCount;
        for (Map.Entry<Integer, Integer> e : generations.entrySet()) {
            generationShare.put(e.getKey(), 100f * e.getValue() / count);
            if (e.getKey() != 0) {
                averagePower.put(e.getKey(), (float) power.get(e.getKey()) / e.getValue());
            }
        }
        List<String> names = new ArrayList<>(operators.keySet());
        names.sort((a, b) -> {
            int byCount = operators.get(b) - operators.get(a);
            return byCount != 0 ? byCount : a.compareTo(b);
        });
        List<String> top = new ArrayList<>(names.subList(0, Math.min(2, names.size())));
        top.sort(null); // alphabetical, so an operator keeps its colour when the lead changes
        int shown = 0;
        for (String name : top) {
            operatorShare.put(name, 100f * operators.get(name) / count);
            shown += operators.get(name);
        }
        if (shown < count) operatorShare.put(OTHER, 100f * (count - shown) / count);
    }

    /** Phones report the same operator as "alfa", "Alfa" or "ALFA". */
    static String displayName(String operator) {
        String name = operator == null ? "" : operator.trim();
        if (name.isEmpty()) return "Unknown";
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equals("alfa") || lower.equals("touch")) {
            return lower.substring(0, 1).toUpperCase(Locale.ROOT) + lower.substring(1);
        }
        return name;
    }
}
