package com.example.netcellanalyzer

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

const val COLUMNS = 70
const val ROWS = 60

enum class Span(val label: String, val millis: Long) {
    HOUR("Hour", 3_600_000L), DAY("Day", 86_400_000L), WEEK("Week", 604_800_000L)
}

enum class Mode(val label: String, val low: Int, val high: Int) {
    SIGNAL("Signal", -120, -60), SNR("SNR", -10, 30);

    fun of(reading: Reading): Int? = if (this == SIGNAL) reading.dbm else reading.snr
}

/** One column of the grille. Values are null where nothing was recorded. */
data class Slot(val time: Long, val dbm: Int?, val snr: Int?) {
    fun value(mode: Mode) = if (mode == Mode.SIGNAL) dbm else snr
}

data class Lowest(val value: Int, val time: Long)

/** Everything the screen shows about the past, for one time span. */
class History(readings: List<Reading>, val start: Long, val end: Long) {
    val slots: List<Slot>
    private val timed = readings.map { parseTime(it.timestamp) to it }
        .filter { it.first in start..end }

    init {
        val width = (end - start).toDouble() / COLUMNS
        val groups = timed.groupBy { ((it.first - start) / width).toInt().coerceIn(0, COLUMNS - 1) }
        slots = List(COLUMNS) { i ->
            val group = groups[i].orEmpty().map { it.second }
            Slot(
                (start + (i + 0.5) * width).toLong(),
                group.map { it.dbm }.mean(),
                group.mapNotNull { it.snr }.mean(),
            )
        }
    }

    fun average(mode: Mode): Int? = timed.mapNotNull { mode.of(it.second) }.mean()

    fun lowest(mode: Mode): Lowest? = timed
        .mapNotNull { (time, reading) -> mode.of(reading)?.let { Lowest(it, time) } }
        .minByOrNull { it.value }

    /**
     * Average per operator, most recorded first. Phones may spell one operator in different ways,
     * such as "OPERATOR" and "Operator", so capitals are ignored and the latest spelling is shown.
     */
    fun byOperator(mode: Mode): List<Pair<String, Int>> = timed.map { it.second }
        .groupBy { Reading.displayName(it.operator).lowercase(Locale.ROOT) }.values
        .sortedByDescending { it.size }
        .mapNotNull { group ->
            group.mapNotNull { mode.of(it) }.mean()
                ?.let { Reading.displayName(group.last().operator) to it }
        }
}

private fun List<Int>.mean(): Int? = if (isEmpty()) null else average().roundToInt()

/** How many dots are lit in a column. One dot is 1 dBm for signal. */
fun litDots(value: Int, mode: Mode): Int =
    ((value - mode.low) * ROWS.toFloat() / (mode.high - mode.low)).roundToInt().coerceIn(1, ROWS)

fun quality(dbm: Int) = when {
    dbm >= -80 -> "excellent"
    dbm >= -90 -> "good"
    dbm >= -100 -> "fair"
    else -> "weak"
}

/** Uses a real minus sign, which lines up with the digits. */
fun number(value: Int) = if (value < 0) "\u2212${-value}" else "$value"

fun formatTime(time: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(time))

private fun parseTime(text: String): Long =
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(text)?.time ?: 0

/** A short label that makes sense for the span: a time of day, or a weekday. */
fun clock(time: Long, span: Span): String =
    SimpleDateFormat(if (span == Span.WEEK) "EEE" else "HH:mm", Locale.getDefault()).format(Date(time))
