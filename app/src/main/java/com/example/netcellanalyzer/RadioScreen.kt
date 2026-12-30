package com.example.netcellanalyzer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RadioScreen(model: RadioModel, onFix: (Problem) -> Unit) {
    val history = model.history
    val live = model.live
    var touched by remember { mutableStateOf<Int?>(null) }
    val slot = touched?.let { history?.slots?.get(it) }
    // While a finger is on the grille, the number and the needles show that moment.
    val dbm = if (slot != null) slot.dbm else live?.dbm
    val snr = if (slot != null) slot.snr else live?.snr

    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        // Large text and narrow phones need the full width for each part.
        val stacked = maxWidth < 350.dp || LocalDensity.current.fontScale > 1.15f
        val compact = !stacked && maxWidth < 380.dp
        // On shorter phones the grille gives up some height, so everything stays in view.
        val inner = minOf(maxWidth, 480.dp) - Edge * 2
        val full = inner * (ROWS / COLUMNS.toFloat())
        val operators = history?.byOperator(model.mode)?.size ?: 0
        val summary = 68.dp + if (operators > 1) 18.dp + 27.dp * operators else 54.dp
        val rest = 158.dp + inner * (1.75f / 2.75f * 148 / 218) + maxOf(150.dp, summary)
        val grille = if (stacked) full else (maxHeight - rest).coerceIn(full * 0.75f, full)
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.padding(horizontal = Edge)) {
                Grille(history, model.mode, live, touched, grille) { touched = it }
                model.problem?.let { Notice(it, onFix) }
            }
            Spacer(Modifier.height(10.dp))
            TimeLabels(history, model.span, touched)
            Spacer(Modifier.height(12.dp))
            if (stacked) Column(Modifier.padding(horizontal = Edge)) {
                Readout(dbm, live, slot, model.span, Modifier)
                Spacer(Modifier.height(16.dp))
                Meter(dbm, snr, Modifier.fillMaxWidth())
            } else Row(
                Modifier.padding(horizontal = Edge), verticalAlignment = Alignment.CenterVertically,
            ) {
                Readout(dbm, live, slot, model.span, Modifier.weight(1f))
                Meter(dbm, snr, Modifier.weight(1.75f))
            }
            Spacer(Modifier.height(14.dp))
            Tuner(live, model.sims.firstOrNull { it.id == model.simId }?.serving?.mhz)
            Spacer(Modifier.height(14.dp))
            if (stacked) Column(Modifier.padding(horizontal = Edge)) {
                ModeSwitch(model.mode) { model.mode = it }
                Spacer(Modifier.height(14.dp))
                Summary(history, model.mode, model.span)
                Spacer(Modifier.height(24.dp))
                Knob(model.span, model::choose, Modifier.align(Alignment.CenterHorizontally))
            } else Row(Modifier.padding(horizontal = Edge)) {
                Column(Modifier.weight(1f)) {
                    Spacer(Modifier.height(4.dp))
                    ModeSwitch(model.mode) { model.mode = it }
                    Spacer(Modifier.height(8.dp))
                    Summary(history, model.mode, model.span, compact)
                }
                Spacer(Modifier.width(if (compact) 4.dp else 12.dp))
                Knob(model.span, model::choose)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun Grille(
    history: History?, mode: Mode, live: Reading?, touched: Int?, height: Dp,
    onTouch: (Int?) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(touched)
    fun touch(x: Float, width: Int) {
        val column = (x / width * COLUMNS).toInt().coerceIn(0, COLUMNS - 1)
        if (column != current) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        onTouch(column)
    }
    Canvas(
        // Its own layer, so moving needles do not redraw 4,200 dots.
        Modifier.fillMaxWidth().height(height)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    touch(down.position.x, size.width)
                    // Sideways movement reads the history. Up and down still scrolls the page.
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                    }
                    if (drag != null) horizontalDrag(drag.id) {
                        touch(it.position.x, size.width)
                        it.consume()
                    }
                    onTouch(null)
                }
            }
            .clearAndSetSemantics {
                val average = history?.average(mode)
                contentDescription = if (average == null) "${mode.label} history, empty"
                else "${mode.label} history, average ${number(average)}"
            }
    ) {
        val pitch = size.width / COLUMNS
        val rise = size.height / ROWS
        val dot = minOf(pitch, rise)
        val ink = ArrayList<Offset>(COLUMNS * ROWS)
        val yellow = ArrayList<Offset>(ROWS)
        val holes = ArrayList<Offset>(COLUMNS * ROWS)
        for (c in 0 until COLUMNS) {
            val isLive = c == COLUMNS - 1 && live != null
            val value = if (isLive) mode.of(live) else history?.slots?.get(c)?.value(mode)
            val lit = value?.let { litDots(it, mode) } ?: 0
            val marked = if (touched == null) isLive else c == touched
            for (r in 0 until ROWS) {
                val on = r < lit
                val center = Offset((c + 0.5f) * pitch, size.height - (r + 0.5f) * rise)
                when {
                    !on -> holes += center
                    marked -> yellow += center
                    else -> ink += center
                }
            }
            // An empty moment still needs a marker under the finger.
            if (marked && lit == 0) drawLine(Yellow, Offset((c + 0.5f) * pitch, 0f),
                Offset((c + 0.5f) * pitch, size.height), pitch * 0.2f)
        }
        // One call per colour is far cheaper than one per dot.
        fun dots(at: List<Offset>, color: Color, diameter: Float) =
            drawPoints(at, PointMode.Points, color, dot * diameter, StrokeCap.Round)
        dots(holes, Hole, 0.3f)
        dots(ink, Ink, 0.78f)
        dots(yellow, Yellow, 0.78f)
    }
}

@Composable
private fun TimeLabels(history: History?, span: Span, touched: Int?) {
    Box(Modifier.fillMaxWidth().padding(horizontal = Edge).heightIn(min = 18.dp)) {
        if (history == null) return@Box
        if (touched != null) {
            val time = java.text.SimpleDateFormat(
                if (span == Span.WEEK) "EEE d MMM, HH:mm" else "HH:mm", java.util.Locale.getDefault()
            ).format(java.util.Date(history.slots[touched].time))
            Label(time, 13, Amber, Modifier.align(BiasAlignment(touched / (COLUMNS - 1f) * 2 - 1)))
        } else {
            Label(clock(history.start, span), 13, modifier = Modifier.align(Alignment.CenterStart))
            Label(clock((history.start + history.end) / 2, span), 13,
                modifier = Modifier.align(Alignment.Center))
            Label("Now", 13, modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
}

private fun BiasAlignment(bias: Float) = androidx.compose.ui.BiasAlignment(bias, 0f)

@Composable
private fun Readout(dbm: Int?, live: Reading?, slot: Slot?, span: Span, modifier: Modifier) {
    Column(modifier) {
        BoxWithConstraints(Modifier.padding(end = 10.dp)) {
            val style = TextStyle(Ink, 60.sp, FontWeight.Medium, fontFamily = Face,
                letterSpacing = (-0.06).em)
            // Sized for the widest reading, so the number never changes size as it moves.
            val widest = rememberTextMeasurer().measure(number(-120), style).size.width
            val fit = (constraints.maxWidth / widest.toFloat()).coerceAtMost(1f)
            BasicText(dbm?.let(::number) ?: "\u2013\u2013",
                style = style.copy(fontSize = 60.sp * fit), maxLines = 1, softWrap = false)
        }
        Label(if (dbm == null) "dBm" else "dBm, ${quality(dbm)}")
        Spacer(Modifier.height(3.dp))
        Label(when {
            slot != null && slot.dbm == null -> "Not recorded"
            slot != null -> if (span == Span.WEEK) "Average" else "Earlier"
            live == null -> "No reading"
            else -> "${Reading.displayName(live.operator)} ${Reading.generation(live.networkType)}G"
        })
    }
}

private fun DrawScope.polar(center: Offset, radius: Float, degrees: Float): Offset {
    val a = degrees * PI.toFloat() / 180
    return Offset(center.x + radius * cos(a), center.y + radius * sin(a))
}

@Composable
private fun Meter(dbm: Int?, snr: Int?, modifier: Modifier) {
    fun fraction(value: Int?, mode: Mode) = if (value == null) -0.07f // resting on the stop
    else ((value - mode.low).toFloat() / (mode.high - mode.low)).coerceIn(-0.03f, 1.03f)
    // Loose springs give the needles weight: they swing past the value and settle.
    val signal by animateFloatAsState(fraction(dbm, Mode.SIGNAL), spring(0.42f, 70f), label = "signal")
    val noise by animateFloatAsState(fraction(snr, Mode.SNR), spring(0.38f, 90f), label = "snr")
    val measurer = rememberTextMeasurer(64)
    Canvas(modifier.aspectRatio(218 / 148f).graphicsLayer().clearAndSetSemantics {
        contentDescription = "Signal ${dbm?.let(::number) ?: "unknown"} dBm, " +
            "SNR ${snr?.let { number(it) + " dB" } ?: "not reported"}"
    }) {
        val u = size.width / 218
        drawRoundRect(Color(0xFF9AA19F), cornerRadius = CornerRadius(7 * u))
        drawRoundRect(Color(0xFFF7F9F8), Offset(2 * u, 2.5f * u),
            Size(size.width - 4 * u, size.height - 4 * u), CornerRadius(5 * u))
        val pivot = Offset(112 * u, 144 * u)
        val from = -138f
        val sweep = 96f

        fun scale(radius: Float, mode: Mode, step: Int, minor: Int, color: Color) {
            val r = radius * u
            drawArc(color, from, sweep, false, pivot - Offset(r, r), Size(2 * r, 2 * r),
                style = Stroke(1.4f * u))
            for (v in mode.low..mode.high step minor) {
                val a = from + sweep * (v - mode.low) / (mode.high - mode.low)
                val major = (v - mode.low) % step == 0
                drawLine(color, polar(pivot, r, a), polar(pivot, r + (if (major) 8 else 5) * u, a),
                    (if (major) 1.8f else 1f) * u)
                if (major) print(measurer, number(v), polar(pivot, r + 17 * u, a), 12 * u, color)
            }
        }
        scale(102f, Mode.SIGNAL, 20, 5, Ink)
        scale(54f, Mode.SNR, 10, 5, Amber)
        print(measurer, "Signal", Offset(81 * u, 62 * u), 12 * u, Ink)
        print(measurer, "Weak", Offset(24 * u, 88 * u), 12 * u, Ink)
        print(measurer, "Strong", Offset(192 * u, 88 * u), 12 * u, Ink)
        print(measurer, if (snr == null) "No SNR" else "SNR",
            Offset((if (snr == null) 38 else 60) * u, (if (snr == null) 121 else 116) * u), 12 * u, Amber)
        drawLine(Yellow, pivot, polar(pivot, 63 * u, from + sweep * noise), 4 * u)
        drawLine(Ink, pivot, polar(pivot, 109 * u, from + sweep * signal), 2.4f * u)
        drawArc(Ink, 180f, 180f, true, pivot - Offset(17 * u, 15.5f * u), Size(34 * u, 34 * u))
    }
}

private class TunerDial(val low: Int, val high: Int, val step: Int, val labels: List<Int>)

/** Most networks fit the first dial. The strip changes over for the rest, up to 5G mmWave. */
private val Dials = listOf(
    TunerDial(600, 4000, 100, listOf(800, 1800, 2600, 3500)),
    TunerDial(400, 4000, 100, listOf(600, 1000, 1800, 3500)),
    TunerDial(600, 7200, 100, listOf(800, 1800, 3500, 6000)),
    TunerDial(24_000, 48_000, 1000, listOf(26_000, 30_000, 36_000, 44_000)),
)

@Composable
private fun Tuner(live: Reading?, exact: Float?) {
    val band = live?.band
    val mhz = if (live == null) null else exact?.roundToInt()
    val dial = Dials.firstOrNull { mhz != null && mhz <= it.high && mhz >= it.low } ?: Dials[0]
    // Logarithmic, so the whole range fits with room between the common bands.
    fun place(f: Float) = (ln(f / dial.low) / ln(dial.high.toFloat() / dial.low)).coerceIn(0f, 1f)
    val target by animateFloatAsState(mhz?.let { place(it.toFloat()) } ?: 0f, spring(0.8f, 60f),
        label = "tuner")
    val measurer = rememberTextMeasurer(32)
    val bandText = when {
        live == null -> ""
        band == null -> "Band not reported"
        else -> "Band $band"
    }
    val cell = live?.cellId?.let { "Cell $it" } ?: ""
    Canvas(Modifier.fillMaxWidth().height(72.dp).background(Ink).clearAndSetSemantics {
        contentDescription = listOf(bandText, mhz?.let { "$it megahertz" }, cell)
            .filterNot { it.isNullOrEmpty() }.joinToString()
    }) {
        val left = Edge.toPx()
        val width = size.width - 2 * left
        fun x(f: Float) = left + width * place(f)
        for (f in dial.low..dial.high step dial.step) {
            val major = f % (5 * dial.step) == 0
            drawLine(Pale, Offset(x(f.toFloat()), 0f),
                Offset(x(f.toFloat()), (if (major) 14 else 8).dp.toPx()), 1.2.dp.toPx())
        }
        for (f in dial.labels) {
            if (mhz != null && abs(x(f.toFloat()) - x(mhz.toFloat())) < 46.dp.toPx()) continue
            print(measurer, "$f", Offset(x(f.toFloat()), 31.dp.toPx()), 15.dp.toPx(), Pale)
        }
        if (mhz != null) {
            val at = left + width * target
            drawLine(Yellow, Offset(at, 0f), Offset(at, 21.dp.toPx()), 3.dp.toPx())
            print(measurer, "$mhz", Offset(at.coerceIn(left + 18.dp.toPx(), left + width - 18.dp.toPx()),
                31.dp.toPx()), 15.dp.toPx(), Yellow)
        }
        fun small(text: String, color: Color, fraction: Float) {
            val layout = measurer.measure(text, TextStyle(color, (13 / fontScale).sp,
                FontWeight.Medium, fontFamily = Face))
            drawText(layout, topLeft = Offset(left + (width - layout.size.width) * fraction, 48.dp.toPx()))
        }
        small("MHz", Pale, 0f)
        small(bandText, Yellow, 0.5f)
        small(cell, Pale, 1f)
    }
}

@Composable
private fun ModeSwitch(mode: Mode, onChange: (Mode) -> Unit) =
    KeyBank(Mode.entries.size, mode.ordinal, { onChange(Mode.entries[it]) }) {
        DialLabel(Mode.entries[it].label, 16)
    }

@Composable
private fun Summary(history: History?, mode: Mode, span: Span, compact: Boolean = false) {
    val operators = history?.byOperator(mode).orEmpty()
    val lowest = history?.lowest(mode)
    val rows = when {
        operators.size > 1 -> operators.map { (name, average) -> name to number(average) }
        lowest != null -> listOf("Average" to number(history.average(mode)!!),
            "Weakest, ${clock(lowest.time, span)}" to number(lowest.value))
        else -> listOf("Average" to "\u2013\u2013", "Weakest" to "\u2013\u2013")
    }
    if (operators.size > 1) Label("Average per operator", 13, Quiet)
    for ((name, value) in rows) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        // Operator names can be long, so they end in dots before they reach the number.
        BasicText(name, Modifier.weight(1f).padding(end = 6.dp), TextStyle(Ink,
            (if (compact) 13 else 15).sp, FontWeight.Medium, fontFamily = Face), maxLines = 1,
            overflow = TextOverflow.Ellipsis)
        Label(value, if (compact) 14 else 17)
    }
}

@Composable
private fun Knob(span: Span, onChange: (Span) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(span)
    val turn by animateFloatAsState((span.ordinal - 1) * 60f, spring(0.55f, 500f), label = "knob")
    fun select(next: Span) {
        if (next == current) return
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onChange(next)
    }
    Box(modifier.size(172.dp, 150.dp).selectableGroup()) {
        val center = Offset(86f, 86f)
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(center.x.dp.toPx(), center.y.dp.toPx())
            for (i in 0..2) {
                val a = -150f + 60 * i
                drawLine(Ink, polar(c, 48.dp.toPx(), a), polar(c, 55.dp.toPx(), a), 2.dp.toPx())
            }
        }
        for (s in Span.entries) {
            val align = listOf(Alignment.TopStart, Alignment.TopCenter, Alignment.TopEnd)[s.ordinal]
            Box(Modifier.align(align).offset(y = if (s == Span.DAY) (-10).dp else 22.dp)
                .size(48.dp, if (s == Span.DAY) 40.dp else 44.dp)
                .selectable(s == span, role = Role.RadioButton, interactionSource = null,
                    indication = null) { select(s) }, Alignment.Center) { DialLabel(s.label) }
        }
        Canvas(
            Modifier.offset((center.x - 43).dp, (center.y - 43).dp).size(86.dp)
                .shadow(10.dp, CircleShape).background(Metal, CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val x = change.position.x - size.width / 2f
                        val y = change.position.y - size.height / 2f
                        val angle = atan2(x, -y) * 180 / PI // 0 is up, clockwise is positive
                        if (abs(angle) < 120) select(
                            if (angle < -30) Span.HOUR else if (angle > 30) Span.WEEK else Span.DAY)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { select(Span.entries[(current.ordinal + 1) % 3]) }
                }
                .clearAndSetSemantics { }
        ) {
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(Color(0xFFDFE3E1), 35.dp.toPx(), c)
            drawLine(Yellow, polar(c, 17.dp.toPx(), turn - 90), polar(c, 31.dp.toPx(), turn - 90),
                5.dp.toPx(), StrokeCap.Round)
        }
        Box(Modifier.align(Alignment.BottomCenter)) { DialLabel("History") }
    }
}

