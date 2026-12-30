package com.example.netcellanalyzer

import kotlin.math.abs
import kotlin.math.roundToInt

/** One saved survey, summed up for the log. */
class Entry(val session: Session, points: List<SurveyPoint>) {
    val name: String = session.name?.takeIf { it.isNotBlank() } ?: session.kind.label
    val readings = points.size
    val average: Int?
    val strongest: Int?
    val weakest: Int?
    /** Percentage of the readings that found no signal. */
    val withoutSignal: Int
    val metres: Double
    val minutes: Int = (((session.ended ?: session.started) - session.started) / 60_000.0).roundToInt()
    /** The signal from start to end in equal steps. Null where there was none. */
    val profile: List<Int?>

    init {
        val values = points.mapNotNull { it.dbm }
        average = if (values.isEmpty()) null else values.average().roundToInt()
        strongest = values.maxOrNull()
        weakest = values.minOrNull()
        withoutSignal = if (points.isEmpty()) 0
            else ((points.size - values.size) * 100.0 / points.size).roundToInt()
        metres = if (session.kind == Kind.ROUTE) Route(points).metres else 0.0
        profile = profileOf(points, session.kind, COLUMNS)
    }
}

/**
 * A route is divided by distance, so walking it faster or waiting at a light does not shift it. A
 * floor plan is divided by reading, in the order they were taken.
 */
fun profileOf(points: List<SurveyPoint>, kind: Kind, steps: Int): List<Int?> {
    if (points.isEmpty()) return List(steps) { null }
    val along = DoubleArray(points.size)
    for (i in 1 until points.size) along[i] = along[i - 1] + when {
        kind == Kind.PLAN -> 1.0
        impossible(points[i - 1], points[i]) -> 0.0
        else -> metresBetween(points[i - 1], points[i])
    }
    val total = along.last()
    if (total == 0.0) return List(steps) { points.last().dbm }
    val groups = points.indices.groupBy { (along[it] / total * steps).toInt().coerceAtMost(steps - 1) }
    return List(steps) { step ->
        val group = groups[step]
        if (group != null) {
            val values = group.mapNotNull { points[it].dbm }
            if (values.isEmpty()) null else values.average().roundToInt()
        } else {
            val middle = (step + 0.5) / steps * total
            points[points.indices.minBy { abs(along[it] - middle) }].dbm
        }
    }
}

/** Two surveys side by side. The older one is always "before". */
class Comparison(first: Entry, second: Entry) {
    val before = if (first.session.started <= second.session.started) first else second
    val after = if (before === first) second else first
    /** Positive when the later survey is stronger. */
    val gain: Int? = before.average?.let { b -> after.average?.minus(b) }
    /** Set when the two do not cover the same ground, so the chart is only a rough guide. */
    val caution: String? = when {
        before.session.kind != after.session.kind -> "One is a route and one is a floor plan."
        before.session.kind == Kind.PLAN && before.session.plan != after.session.plan ->
            "These use different floor plans."
        before.session.kind == Kind.ROUTE &&
            abs(before.metres - after.metres) > 0.25 * maxOf(before.metres, after.metres) ->
            "These routes differ in length."
        else -> null
    }
}
