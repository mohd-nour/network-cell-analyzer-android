package com.example.netcellanalyzer

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class Kind(val label: String) { ROUTE("Route"), PLAN("Floor plan") }

data class Session(
    val id: Long, val kind: Kind, val started: Long, val ended: Long?, val plan: String?,
    val name: String? = null,
)

/** One measurement and where it was taken. See DatabaseHelper for x and y. No dbm: no signal. */
data class SurveyPoint(
    val time: Long, val x: Double, val y: Double, val accuracy: Float?, val operator: String,
    val dbm: Int?, val snr: Int?, val generation: Int, val band: Int?, val cellId: Long?,
    val code: Int?,
)

/** Flat-earth distance. Good to well under 1% over the few kilometres between two points. */
fun metresBetween(a: SurveyPoint, b: SurveyPoint): Double {
    val east = turn(b.x - a.x) * METRES_PER_DEGREE * cos((a.y + b.y) / 2 * PI / 180)
    return hypot(east, (b.y - a.y) * METRES_PER_DEGREE)
}

private const val METRES_PER_DEGREE = 111_195.0

/** Keeps a difference in longitude small when a route crosses the 180 degree line. */
private fun turn(degrees: Double) = ((degrees + 540) % 360) - 180

/** Standing still adds a point now and then. Moving adds one every few metres. */
fun worthSaving(last: SurveyPoint?, next: SurveyPoint): Boolean =
    last == null || next.time - last.time >= 10_000 || metresBetween(last, next) >= 5

/** Faster than sound: the position is a GPS error, not movement. */
fun impossible(from: SurveyPoint, to: SurveyPoint): Boolean =
    metresBetween(from, to) > 340 * max(1.0, (to.time - from.time) / 1000.0)

/** Something to point out on the map. The most important ones get a label first. */
data class Mark(val at: SurveyPoint, val label: String, val rank: Int)

class Route(points: List<SurveyPoint>) {
    val metres: Double
    val metresWithoutSignal: Double
    val cellChanges: Int
    val downgrades: Int
    val marks: List<Mark>

    init {
        var total = 0.0
        var lost = 0.0
        var changes = 0
        var drops = 0
        val found = mutableListOf<Mark>()
        var anchor: SurveyPoint? = null
        var previous: SurveyPoint? = null
        var before: SurveyPoint? = null // the last point with signal
        val hole = mutableListOf<SurveyPoint>()
        var holeMetres = 0.0

        fun closeHole() {
            if (hole.isNotEmpty()) found += Mark(hole[hole.size / 2],
                if (holeMetres >= 10) "No signal, ${distance(holeMetres.roundToInt())}" else "No signal", 0)
            hole.clear()
            holeMetres = 0.0
        }
        for (p in points) {
            val step = anchor?.let { metresBetween(it, p) } ?: 0.0
            // A resting phone seems to wander by a few metres. That is not distance walked.
            val moved = anchor != null && step >= max(5.0, min(p.accuracy ?: 0f, 30f) / 2.0)
            if (anchor == null || moved) anchor = p
            val real = moved && !(previous?.let { impossible(it, p) } ?: false)
            previous = p
            if (real) total += step
            if (p.dbm == null) {
                hole += p
                if (real) { lost += step; holeMetres += step }
                continue
            }
            closeHole()
            val last = before
            if (last != null) {
                val dropped = p.generation in 1 until last.generation
                val changed = p.cellId != null && last.cellId != null && p.cellId != last.cellId
                if (changed) changes++
                if (dropped) drops++
                if (dropped) found += Mark(p, "${last.generation}G to ${p.generation}G", 1)
                else if (changed) found += Mark(p, p.code?.let { "Cell $it" } ?: "New cell", 2)
            }
            before = p
        }
        closeHole()
        metres = total
        metresWithoutSignal = lost
        cellChanges = changes
        downgrades = drops
        marks = found.sortedWith(compareBy({ it.rank }, { -it.at.time }))
    }
}

/** 0 for hardly any signal, 1 for the strongest, on the same scale as the radio. */
private fun strength(dbm: Int) = ((dbm + 120) / 60f).coerceIn(0.05f, 1f)

/** Positions are in dots, from the top left corner of the grid. */
data class Spot(val x: Float, val y: Float)

/** The grid of dots as a map. The radius of each dot is relative to the distance between dots. */
class DotMap(
    val columns: Int, val rows: Int, val radii: FloatArray, val hollow: List<Spot>,
    val marks: List<Pair<Spot, String>>, val start: Spot?, val end: Spot?, val metresPerDot: Double,
)

private const val DOT = 5f // the approved drawing had 5 units between dots

/** Draws a route: thick where the signal is strong, thin where it is weak, rings where it is gone. */
fun routeMap(points: List<SurveyPoint>, marks: List<Mark>, columns: Int, rows: Int): DotMap {
    val radii = FloatArray(columns * rows)
    if (points.isEmpty()) return DotMap(columns, rows, radii, emptyList(), emptyList(), null, null, 0.0)
    val first = points[0]
    val shrink = cos(points.sumOf { it.y } / points.size * PI / 180)
    fun east(p: SurveyPoint) = turn(p.x - first.x) * METRES_PER_DEGREE * shrink
    fun south(p: SurveyPoint) = (first.y - p.y) * METRES_PER_DEGREE
    val left = points.minOf(::east)
    val right = points.maxOf(::east)
    val top = points.minOf(::south)
    val bottom = points.maxOf(::south)
    // The edge leaves room for labels. A short route is not blown up beyond 100 m across.
    val scale = maxOf((right - left) / (columns - 16), (bottom - top) / (rows - 16), 100.0 / columns)
    fun spot(p: SurveyPoint) = Spot(
        ((east(p) - (left + right) / 2) / scale + (columns - 1) / 2.0).toFloat(),
        ((south(p) - (top + bottom) / 2) / scale + (rows - 1) / 2.0).toFloat())

    val hollow = mutableListOf<Spot>()
    fun stamp(x: Float, y: Float, q: Float) {
        val reach = 1 + q * 3.6f
        for (r in max(0, (y - reach).toInt())..min(rows - 1, ceil(y + reach).toInt()))
            for (c in max(0, (x - reach).toInt())..min(columns - 1, ceil(x + reach).toInt())) {
                val d = hypot(c - x, r - y)
                if (d >= reach) continue
                val radius = min(2.15f, (0.95f + 1.25f * q) * (1 - d / reach).pow(0.35f)) / DOT
                if (radius > radii[r * columns + c]) radii[r * columns + c] = radius
            }
    }
    fun ring(s: Spot) {
        if (hollow.none { hypot(it.x - s.x, it.y - s.y) < 1.5f }) hollow += s
    }
    for (i in points.indices) {
        val p = points[i]
        val at = spot(p)
        val last = points.getOrNull(i - 1)
        // After a long pause, such as a tunnel without GPS, the path in between is unknown.
        val joined = last != null && !impossible(last, p) &&
            (p.time - last.time < 60_000 || metresBetween(last, p) < 100)
        if (joined && last != null) {
            val from = spot(last)
            val steps = ceil(hypot(at.x - from.x, at.y - from.y) / 0.5f).toInt()
            for (s in 1 until steps) {
                val t = s / steps.toFloat()
                val x = from.x + (at.x - from.x) * t
                val y = from.y + (at.y - from.y) * t
                if (p.dbm == null || last.dbm == null) ring(Spot(x, y))
                else stamp(x, y, strength(last.dbm) * (1 - t) + strength(p.dbm) * t)
            }
        }
        if (p.dbm == null) ring(at) else stamp(at.x, at.y, strength(p.dbm))
    }
    return DotMap(columns, rows, radii, hollow, marks.map { spot(it.at) to it.label },
        spot(points.first()), spot(points.last()), scale)
}

/** Spreads the readings taken on a floor plan over the area around them. */
fun planMap(points: List<SurveyPoint>, aspect: Float, columns: Int, rows: Int): DotMap {
    val radii = FloatArray(columns * rows)
    val (width, height) = planSize(aspect, columns, rows)
    val left = (columns - 1 - width) / 2
    val top = (rows - 1 - height) / 2
    val spots = points.map { Spot(left + it.x.toFloat() * width, top + it.y.toFloat() * height) }
    val reach = max(width, height) * 0.16f
    for (r in 0 until rows) for (c in 0 until columns) {
        if (c < left - 0.5f || c > left + width + 0.5f || r < top - 0.5f || r > top + height + 0.5f) continue
        var nearest = Float.MAX_VALUE
        var sum = 0f
        var weights = 0f
        for (i in spots.indices) {
            val d = hypot(c - spots[i].x, r - spots[i].y)
            nearest = min(nearest, d)
            val w = 1 / (d * d + 1)
            sum += w * (points[i].dbm?.let(::strength) ?: 0f)
            weights += w
        }
        if (nearest >= reach) continue
        val q = sum / weights
        if (q < 0.04f) continue
        radii[r * columns + c] = (0.75f + 1.4f * q) * (1 - nearest / reach).pow(0.35f) / DOT
    }
    return DotMap(columns, rows, radii, spots.filterIndexed { i, _ -> points[i].dbm == null },
        emptyList(), null, spots.lastOrNull(), 0.0)
}

/** The size, in dots, of a picture that fits inside the grid. */
fun planSize(aspect: Float, columns: Int, rows: Int): Pair<Float, Float> {
    val width = min(columns - 1f, (rows - 1) * aspect)
    return width to width / aspect
}

/** The longest round distance that fits, for the scale under the map. */
fun roundDistance(limit: Double): Int {
    var best = 1
    var unit = 1
    while (unit <= limit) {
        for (n in listOf(1, 2, 5)) if (n * unit <= limit) best = n * unit
        unit *= 10
    }
    return best
}

/** Tells when the signal falls below the limit. Small wobbles around it do not repeat the alarm. */
class Alarm {
    private var low = false

    fun check(dbm: Int?, limit: Int): Boolean {
        val value = dbm ?: Int.MIN_VALUE
        val fire = value < limit && !low
        if (value < limit) low = true else if (value >= limit + 5) low = false
        return fire
    }
}
