package com.example.netcellanalyzer

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Paper = Color(0xFFDCDFDE)

@Composable
fun SurveyScreen(
    model: RadioModel, onRecord: () -> Unit, onPlan: () -> Unit, onFix: (Problem) -> Unit,
) {
    val kind = Recorder.kind
    val recording = Recorder.recording
    val points = Recorder.points
    // No signal is worth recording here, so only missing access to the location stops a survey.
    val problem = model.problem.takeIf { it != Problem.NO_SIGNAL }

    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val stacked = maxWidth < 350.dp || LocalDensity.current.fontScale > 1.15f
        val inner = minOf(maxWidth, 480.dp) - Edge * 2
        val height = if (stacked) inner else (maxHeight - 356.dp).coerceIn(inner * 0.7f, inner * 1.15f)
        val rows = (height / inner * COLUMNS).toInt()
        val route by produceState(Route(emptyList()), points.size, Recorder.session?.id) {
            val copy = points.toList()
            value = withContext(Dispatchers.Default) { Route(copy) }
        }
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.padding(horizontal = Edge)) {
                if (kind == Kind.ROUTE) RouteView(points, route, rows, inner, recording)
                else PlanView(points, rows, inner, recording, onPlan)
                problem?.let { Notice(it, onFix) }
            }
            Spacer(Modifier.height(12.dp))
            Counter(Recorder.session, recording, if (kind == Kind.ROUTE) route.metres else null,
                points.size)
            Spacer(Modifier.height(12.dp))
            val record: @Composable (Modifier) -> Unit = { modifier ->
                RecordKey(recording, enabled = recording ||
                    (problem == null && (kind == Kind.ROUTE || Recorder.plan != null)), onRecord, modifier)
            }
            if (stacked) Column(Modifier.padding(horizontal = Edge)) {
                record(Modifier.fillMaxWidth().height(104.dp))
                Spacer(Modifier.height(12.dp))
                Controls(kind, recording, route, points, onPlan)
            } else Row(Modifier.padding(horizontal = Edge)) {
                Column(Modifier.weight(1f)) { Controls(kind, recording, route, points, onPlan) }
                Spacer(Modifier.width(16.dp))
                record(Modifier.width(112.dp).height(132.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun Controls(
    kind: Kind, recording: Boolean, route: Route, points: List<SurveyPoint>, onPlan: () -> Unit,
) {
    KeyBank(Kind.entries.size, kind.ordinal, { Recorder.choose(Kind.entries[it]) },
        enabled = !recording) { DialLabel(Kind.entries[it].label, 15) }
    Spacer(Modifier.height(8.dp))
    val rows = if (kind == Kind.ROUTE) listOf(
        "Cell changes" to "${route.cellChanges}",
        "Network downgrades" to "${route.downgrades}",
        "Without signal" to distance(route.metresWithoutSignal.roundToInt()),
    ) else {
        val values = points.mapNotNull { it.dbm }
        fun show(v: Int?) = v?.let(::number) ?: "\u2013\u2013"
        listOf("Average" to show(if (values.isEmpty()) null else values.average().roundToInt()),
            "Strongest" to show(values.maxOrNull()), "Weakest" to show(values.minOrNull()))
    }
    for ((name, value) in rows) Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).semantics(mergeDescendants = true) {}
    ) {
        Label(name, 15, modifier = Modifier.weight(1f))
        Label(value, 17)
    }
    Spacer(Modifier.height(4.dp))
    if (kind == Kind.ROUTE) Row(verticalAlignment = Alignment.CenterVertically) {
        Label("Alarm below", 15, modifier = Modifier.weight(1f))
        Row(Modifier.height(48.dp).keySlot()) {
            PushKey(Recorder::nextLimit, Modifier.width(54.dp).fillMaxHeight()
                .semantics { contentDescription = "Alarm limit, press to change" }) {
                DialLabel(number(Recorder.alarmLimit), 15)
            }
            PushKey(Recorder::toggleAlarm, Modifier.width(48.dp).fillMaxHeight(), Recorder.alarmOn,
                role = Role.Switch) { DialLabel(if (Recorder.alarmOn) "On" else "Off", 15) }
        }
    } else if (Recorder.plan != null) Box(Modifier.keySlot()) {
        PushKey(onPlan, Modifier.height(48.dp), enabled = !recording) {
            Box(Modifier.padding(horizontal = 14.dp)) { DialLabel("Change plan", 15) }
        }
    }
}

/** Like the record key of a tape recorder: it stays down while recording. */
@Composable
private fun RecordKey(recording: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) =
    Box(modifier.keySlot()) {
        PushKey(onClick, Modifier.fillMaxSize(), recording, enabled, Role.Switch) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(30.dp)) {
                    drawCircle(if (recording) Color(0xFF9D2A17) else Color(0xFF7B2A1D))
                    drawCircle(if (recording) Color(0xFFE8472C) else Color(0xFFA8402F),
                        size.minDimension / 2 - 2.5.dp.toPx())
                }
                Spacer(Modifier.height(8.dp))
                DialLabel(if (recording) "Stop" else "Record", 16)
            }
        }
    }

// ---- the map

private fun DrawScope.dots(map: DotMap) {
    val pitch = size.width / map.columns
    fun at(s: Spot) = Offset((s.x + 0.5f) * pitch, (s.y + 0.5f) * pitch)
    val empty = ArrayList<Offset>()
    // Dots of nearly the same size are drawn together, which is far cheaper than one by one.
    val sized = Array(24) { ArrayList<Offset>() }
    for (r in 0 until map.rows) for (c in 0 until map.columns) {
        val radius = map.radii[r * map.columns + c]
        val spot = Offset((c + 0.5f) * pitch, (r + 0.5f) * pitch)
        if (radius < 0.15f) empty += spot
        else sized[(radius / 0.43f * 23).roundToInt().coerceIn(0, 23)] += spot
    }
    drawPoints(empty, PointMode.Points, Hole, pitch * 0.3f, StrokeCap.Round)
    sized.forEachIndexed { i, spots ->
        drawPoints(spots, PointMode.Points, Ink, pitch * 0.86f * i / 23, StrokeCap.Round)
    }
    for (s in map.hollow) {
        drawCircle(Paper, pitch * 0.52f, at(s))
        drawCircle(Ink, pitch * 0.52f, at(s), style = Stroke(1.2.dp.toPx()))
    }
}

/** Labels move out of each other's way. One that finds no room is left out. */
private fun DrawScope.labels(map: DotMap, measurer: TextMeasurer, avoid: List<Rect>) {
    val pitch = size.width / map.columns
    val taken = avoid.toMutableList()
    val lines = mutableListOf<Pair<Offset, Offset>>()
    val style = TextStyle(Ink, (13 / fontScale).sp, FontWeight.Medium, fontFamily = Face)
    val pad = 7.dp.toPx()
    val tall = 24.dp.toPx()
    for ((spot, text) in map.marks) {
        if (taken.size - avoid.size == 5) break
        val at = Offset((spot.x + 0.5f) * pitch, (spot.y + 0.5f) * pitch)
        val layout = measurer.measure(text, style)
        val wide = layout.size.width + 2 * pad
        var best: Rect? = null
        var cost = 60 // a label may cover a few dots of the route, but not hide it
        for (reach in listOf(34, 52, 74)) for ((dx, dy) in DIRECTIONS) {
            val center = at + Offset(dx * (reach.dp.toPx() + wide / 3), dy * reach.dp.toPx())
            val box = Rect(center - Offset(wide / 2, tall / 2), Size(wide, tall))
            if (box.left < 0 || box.top < 0 || box.right > size.width || box.bottom > size.height) continue
            if (taken.any { it.overlaps(box.inflate(4.dp.toPx())) }) continue
            // Neither may a label's line run through another label, or the other way around.
            if (lines.any { (a, b) -> crosses(box, a, b) }) continue
            if (taken.drop(avoid.size).any { crosses(it, at, center) }) continue
            var covered = reach / 10
            for (r in (box.top / pitch).toInt()..(box.bottom / pitch).toInt())
                for (c in (box.left / pitch).toInt()..(box.right / pitch).toInt())
                    if ((map.radii.getOrNull(r * map.columns + c) ?: 0f) > 0.15f) covered++
            if (covered < cost) { cost = covered; best = box }
        }
        val box = best ?: continue
        taken += box
        lines += at to box.center
        drawLine(Ink, at, box.center, 1.4.dp.toPx())
        drawRoundRect(Rim, box.topLeft, box.size, CornerRadius(4.dp.toPx()))
        val rim = 1.dp.toPx()
        drawRoundRect(Dial, box.topLeft + Offset(rim, rim),
            Size(box.width - 2 * rim, box.height - 2 * rim), CornerRadius(3.dp.toPx()))
        drawText(layout, topLeft = box.center - Offset(layout.size.width / 2f, layout.size.height / 2f))
    }
}

private fun crosses(box: Rect, from: Offset, to: Offset) =
    (0..20).any { box.contains(from + (to - from) * (it / 20f)) }

private val DIRECTIONS = listOf(0f to -1f, 0f to 1f, 1f to 0f, -1f to 0f, 0.7f to -0.7f,
    -0.7f to -0.7f, 0.7f to 0.7f, -0.7f to 0.7f)

/** The yellow marker for the latest reading, with its value beside it. */
private fun DrawScope.here(at: Offset, dbm: Int?, measurer: TextMeasurer): Rect {
    drawCircle(Ink, 11.dp.toPx(), at)
    drawCircle(Yellow, 7.dp.toPx(), at)
    val layout = measurer.measure(dbm?.let(::number) ?: "No signal",
        TextStyle(Ink, (17 / fontScale).sp, FontWeight.Medium, fontFamily = Face))
    val w = layout.size.width.toFloat()
    val h = layout.size.height.toFloat()
    val x = (at.x - w / 2).coerceIn(0f, size.width - w)
    val y = if (at.y + 15.dp.toPx() + h < size.height) at.y + 13.dp.toPx() else at.y - 13.dp.toPx() - h
    drawRoundRect(Paper, Offset(x - 4.dp.toPx(), y), Size(w + 8.dp.toPx(), h), CornerRadius(4.dp.toPx()),
        alpha = 0.85f)
    drawText(layout, topLeft = Offset(x, y))
    return Rect(at, 12.dp.toPx()).let { Rect(minOf(it.left, x), minOf(it.top, y),
        maxOf(it.right, x + w), maxOf(it.bottom, y + h)) }
}

@Composable
private fun RouteView(
    points: List<SurveyPoint>, route: Route, rows: Int, width: Dp, recording: Boolean,
) {
    val blank = remember(rows) { routeMap(emptyList(), emptyList(), COLUMNS, rows) }
    val map by produceState(blank, route, rows) {
        val copy = points.toList()
        value = withContext(Dispatchers.Default) { routeMap(copy, route.marks, COLUMNS, rows) }
    }
    val measurer = rememberTextMeasurer(32)
    val pitch = width / COLUMNS
    Column {
        Box {
            Canvas(Modifier.size(width, pitch * rows)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .clearAndSetSemantics {
                    contentDescription = if (points.isEmpty()) "Route map, empty"
                    else "Route map, " + (listOf(distance(route.metres.roundToInt())) +
                        route.marks.map { it.label }).joinToString()
                }
            ) {
                dots(map)
                val p = size.width / map.columns
                fun at(s: Spot) = Offset((s.x + 0.5f) * p, (s.y + 0.5f) * p)
                map.start?.let {
                    drawCircle(Paper, 6.dp.toPx(), at(it))
                    drawCircle(Ink, 6.dp.toPx(), at(it), style = Stroke(2.4.dp.toPx()))
                }
                val taken = map.end?.let { listOf(here(at(it), points.lastOrNull()?.dbm, measurer)) }
                labels(map, measurer, taken.orEmpty())
            }
            val hint = when {
                recording && Recorder.searching -> "Finding your position. This works best outdoors."
                points.isEmpty() && recording -> "Start moving."
                points.isEmpty() -> "Press Record and start moving. Your route appears here."
                else -> null
            }
            if (hint != null) Hint(hint, Modifier.align(
                if (points.isEmpty()) Alignment.Center else Alignment.TopCenter))
        }
        Spacer(Modifier.height(6.dp))
        Legend(if (points.isEmpty()) null else map.metresPerDot / pitch.value)
    }
}

/** What dot sizes mean, and how long a distance is on the map. */
@Composable
private fun Legend(metresPerDp: Double?) {
    val measurer = rememberTextMeasurer(8)
    Canvas(Modifier.fillMaxWidth().height(24.dp).clearAndSetSemantics { }) {
        val y = 12.dp.toPx()
        val px = 13.dp.toPx()
        print(measurer, "Weak", Offset(16.dp.toPx(), y), px, Ink)
        for (i in 0 until 9) drawCircle(Ink, (0.9f + i * 0.2f).dp.toPx(), Offset((40 + i * 6).dp.toPx(), y))
        print(measurer, "Strong", Offset(117.dp.toPx(), y), px, Ink)
        if (metresPerDp == null) return@Canvas
        val metres = roundDistance(120 * metresPerDp)
        val left = size.width - (metres / metresPerDp).toFloat().dp.toPx()
        val base = 20.dp.toPx()
        fun line(a: Offset, b: Offset) = drawLine(Ink, a, b, 1.6.dp.toPx())
        line(Offset(left, base), Offset(size.width, base))
        line(Offset(left, base - 5.dp.toPx()), Offset(left, base))
        line(Offset(size.width, base - 5.dp.toPx()), Offset(size.width, base))
        val text = if (metres < 1000) "$metres m" else "${metres / 1000} km"
        print(measurer, text, Offset((left + size.width) / 2, base - 10.dp.toPx()), px, Ink)
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier, action: (@Composable () -> Unit)? = null) = Column(
    modifier.padding(8.dp).widthIn(max = 260.dp).shadow(6.dp, RoundedCornerShape(8.dp))
        .background(Dial, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    BasicText(text, style = TextStyle(Ink, 15.sp, FontWeight.Medium, fontFamily = Face,
        lineHeight = 21.sp, textAlign = TextAlign.Center))
    if (action != null) {
        Spacer(Modifier.height(12.dp))
        action()
    }
}

@Composable
private fun PlanView(
    points: List<SurveyPoint>, rows: Int, width: Dp, recording: Boolean, onPlan: () -> Unit,
) {
    val name = Recorder.plan
    val image by produceState<ImageBitmap?>(null, name) {
        value = name?.let { withContext(Dispatchers.IO) { loadPlan(Recorder.planFile(it).path) } }
    }
    val aspect = image?.let { it.width / it.height.toFloat() } ?: 1f
    val map by produceState(planMap(emptyList(), 1f, COLUMNS, rows), points.size, aspect, rows,
        Recorder.session?.id) {
        val copy = points.toList()
        value = withContext(Dispatchers.Default) { planMap(copy, aspect, COLUMNS, rows) }
    }
    var waiting by remember { mutableStateOf<Offset?>(null) } // tapped, the reading is on its way
    LaunchedEffect(points.size, recording) { waiting = null }
    val measurer = rememberTextMeasurer(8)
    val pitch = width / COLUMNS
    Column {
        Box {
            val (w, h) = planSize(aspect, COLUMNS, rows)
            Canvas(Modifier.size(width, pitch * rows)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .pointerInput(recording, aspect, rows) {
                    if (recording) detectTapGestures { tap ->
                        val p = size.width / COLUMNS.toFloat()
                        val x = (tap.x / p - 0.5f - (COLUMNS - 1 - w) / 2) / w
                        val y = (tap.y / p - 0.5f - (rows - 1 - h) / 2) / h
                        if (x in 0f..1f && y in 0f..1f && waiting == null) {
                            waiting = tap
                            Recorder.measure(x.toDouble(), y.toDouble(), null)
                        }
                    }
                }
                .clearAndSetSemantics { contentDescription = "Floor plan, ${points.size} readings" }
            ) {
                val p = size.width / COLUMNS
                val corner = Offset(((COLUMNS - 1 - w) / 2 + 0.5f) * p, ((rows - 1 - h) / 2 + 0.5f) * p)
                image?.let {
                    drawImage(it, dstOffset = IntOffset(corner.x.roundToInt(), corner.y.roundToInt()),
                        dstSize = IntSize((w * p).roundToInt(), (h * p).roundToInt()), alpha = 0.7f)
                }
                dots(map)
                for (s in points) drawCircle(Yellow, 2.5.dp.toPx(),
                    corner + Offset(s.x.toFloat() * w * p, s.y.toFloat() * h * p))
                waiting?.let { drawCircle(Yellow, 11.dp.toPx(), it, style = Stroke(3.dp.toPx())) }
                map.end?.let { here(Offset((it.x + 0.5f) * p, (it.y + 0.5f) * p), points.lastOrNull()?.dbm,
                    measurer) }
            }
            when {
                name == null -> Hint("Load a picture of a floor plan to map the signal indoors.",
                    Modifier.align(Alignment.Center)) {
                    Box(Modifier.keySlot()) {
                        PushKey(onPlan, Modifier.height(50.dp)) {
                            Label("Choose a plan", 15, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                points.isEmpty() && recording -> Hint("Walk around. Tap the plan where you are standing.",
                    Modifier.align(Alignment.TopCenter))
                points.isEmpty() -> Hint("Press Record, then tap where you are standing.",
                    Modifier.align(Alignment.TopCenter))
            }
        }
        Spacer(Modifier.height(6.dp))
        Legend(null)
    }
}

private fun loadPlan(path: String): ImageBitmap? =
    BitmapFactory.decodeFile(path, planOptions(path))?.asImageBitmap()

/** Large photos are read at a reduced size. */
internal fun planOptions(path: String): BitmapFactory.Options {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, size)
    var sample = 1
    while (maxOf(size.outWidth, size.outHeight) / sample > 2048) sample *= 2
    return BitmapFactory.Options().apply { inSampleSize = sample }
}

// ---- the tape counter

@Composable
private fun Counter(session: Session?, recording: Boolean, metres: Double?, readings: Int) {
    val now by produceState(System.currentTimeMillis(), recording) {
        while (recording) {
            value = System.currentTimeMillis()
            delay(500)
        }
    }
    val seconds = session?.let { ((it.ended ?: maxOf(now, it.started)) - it.started) / 1000 } ?: 0
    Row(
        Modifier.fillMaxWidth().background(Ink).padding(horizontal = Edge, vertical = 10.dp),
        Arrangement.SpaceBetween,
    ) {
        Drums("%02d:%02d".format(Locale.US, seconds / 60, seconds % 60), "Minutes")
        if (metres != null) {
            val km = metres / 1000
            Drums((if (km < 10) "%.2f" else if (km < 100) "%.1f" else "%.0f").format(Locale.US, km),
                "Kilometres")
        }
        Drums("%04d".format(Locale.US, readings), "Readings")
    }
}

@Composable
private fun Drums(text: String, name: String) = Column(
    Modifier.clearAndSetSemantics { contentDescription = "$name $text" }
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        for (ch in text) {
            if (ch.isDigit()) Box(
                Modifier.padding(end = 2.dp).size(21.dp, 34.dp).drawBehind {
                    drawRoundRect(Color(0xFF33383A), cornerRadius = CornerRadius(3.dp.toPx()))
                    drawLine(Ink, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
                }, Alignment.Center,
            ) { DialLabel("$ch", 19, Color(0xFFF3F5F4)) }
            else Box(Modifier.width(7.dp).offset(x = (-1).dp), Alignment.Center) {
                DialLabel("$ch", 19, Color(0xFFF3F5F4))
            }
        }
    }
    Spacer(Modifier.height(5.dp))
    Label(name, 13, Pale)
}
