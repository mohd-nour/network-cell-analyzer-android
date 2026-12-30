package com.example.netcellanalyzer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private const val NONE = "\u2013\u2013"

/** Shown until the first answer, so the scales are already in place. */
private val Blank = CellDetail(0, null, listOf(
    Gauge("RSRP", null, -120, -60, 20, -95, "dBm"), Gauge("RSRQ", null, -20, -4, 4, -12, "dB"),
    Gauge("RSSI", null, -100, -40, 20, -75, "dBm"), Gauge("SNR", null, -10, 30, 10, 10, "dB"),
    Gauge("CQI", null, 0, 15, 5, 9, "")), null, null, null, null,
    listOf("eNodeB" to null, "Sector" to null, "PCI" to null, "TAC" to null))

@Composable
fun CellsScreen(
    sims: List<Sim>, simId: Int?, problem: Problem?, onSim: (Int) -> Unit, onFix: (Problem) -> Unit,
) {
    val sim = sims.firstOrNull { it.id == simId }
    val cell = sim?.serving ?: Blank
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val stacked = maxWidth < 350.dp || LocalDensity.current.fontScale > 1.15f
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.padding(horizontal = Edge)) {
                if (sims.size > 1) SimSwitch(sims, simId, onSim)
                else Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Label(if (sim?.serving == null) "No reading" else "${sim.operator} ${cell.generation}G",
                        17, modifier = Modifier.weight(1f))
                    Label(cell.power?.let { "${number(it)} dBm, ${quality(it)}" } ?: "", 17)
                }
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.padding(horizontal = Edge)) {
                Column(
                    Modifier.fillMaxWidth().background(Rim, RoundedCornerShape(7.dp))
                        .padding(2.dp).background(Dial, RoundedCornerShape(5.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) { for (g in cell.gauges) key(g.name) { Scale(g, stacked) } }
                problem?.let { Notice(it, onFix) }
            }
            Spacer(Modifier.height(16.dp))
            Identity(cell)
            Spacer(Modifier.height(14.dp))
            Neighbours(cell, sim?.neighbours.orEmpty())
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Both SIMs' strength stays visible, so they can be compared without switching. */
@Composable
private fun SimSwitch(sims: List<Sim>, selected: Int?, onChange: (Int) -> Unit) {
    val sameName = sims.distinctBy { it.operator }.size < sims.size
    KeyBank(sims.size, sims.indexOfFirst { it.id == selected }, { onChange(sims[it].id) }) { i ->
        Row(Modifier.padding(horizontal = 14.dp)) {
            BasicText(if (sameName) "SIM ${i + 1}" else sims[i].operator,
                Modifier.weight(1f).padding(end = 6.dp), TextStyle(Ink, 16.sp, FontWeight.Medium,
                    fontFamily = Face), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Label(sims[i].serving?.power?.let(::number) ?: NONE, 16)
        }
    }
}

/** A slide-rule scale. The thick part of the line is the good range. */
@Composable
private fun Scale(gauge: Gauge, stacked: Boolean) {
    val noise = gauge.name == "SNR" || gauge.name == "SS-SINR" // amber, as on the radio's dial
    val color = if (noise) Amber else Ink
    fun place(v: Float) = ((v - gauge.low) / (gauge.high - gauge.low)).coerceIn(0f, 1f)
    val at by animateFloatAsState(gauge.value?.let { place(it.toFloat()) } ?: 0f, spring(0.5f, 120f),
        label = gauge.name)
    val measurer = rememberTextMeasurer(16)
    val spoken = gauge.value?.let { "${number(it)} ${gauge.unit}" } ?: "not reported"

    @Composable
    fun Ruler(modifier: Modifier) = Canvas(modifier.height(42.dp).graphicsLayer()) {
        val y = 17.dp.toPx()
        val pad = 14.dp.toPx() // room for half of the first and last number
        val width = size.width - 2 * pad
        fun x(v: Float) = pad + width * place(v)
        drawLine(color, Offset(pad, y), Offset(pad + width, y), 1.4.dp.toPx())
        drawLine(color, Offset(x(gauge.good.toFloat()), y), Offset(pad + width, y), 4.dp.toPx())
        for (v in gauge.low..gauge.high step gauge.step) {
            drawLine(color, Offset(x(v.toFloat()), y), Offset(x(v.toFloat()), y + 7.dp.toPx()),
                1.6.dp.toPx())
            print(measurer, number(v), Offset(x(v.toFloat()), y + 15.dp.toPx()), 11.dp.toPx(), color)
        }
        if (gauge.value != null) drawRect(if (noise) Yellow else Ink,
            Offset(pad + width * at - 2.dp.toPx(), y - 13.dp.toPx()), Size(4.dp.toPx(), 20.dp.toPx()))
    }

    @Composable
    fun Value() = Row(verticalAlignment = Alignment.Bottom) {
        if (gauge.value == null) Label("Not reported", 12, Quiet, Modifier.padding(bottom = 2.dp))
        else {
            Label(number(gauge.value), 19, color)
            if (gauge.unit.isNotEmpty()) Label(gauge.unit, 12, color,
                Modifier.padding(start = 3.dp, bottom = 2.dp))
        }
    }

    val described = Modifier.clearAndSetSemantics { contentDescription = "${gauge.name} $spoken" }
    if (stacked) Column(described.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(gauge.name, 15, color, Modifier.weight(1f))
            Value()
        }
        Ruler(Modifier.fillMaxWidth())
    } else Row(described, verticalAlignment = Alignment.CenterVertically) {
        Label(gauge.name, if (gauge.name.length > 5) 13 else 15, color, Modifier.width(58.dp))
        Ruler(Modifier.weight(1f))
        Box(Modifier.width(76.dp), Alignment.CenterEnd) { Value() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Identity(cell: CellDetail) {
    Column(Modifier.fillMaxWidth().background(Ink).padding(horizontal = Edge, vertical = 11.dp)) {
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(8.dp)) {
            val all = listOf("Band" to cell.band?.toString(), "Channel" to cell.channel?.toString()) +
                cell.ids
            all.forEachIndexed { i, (name, value) ->
                Column(Modifier.padding(end = 8.dp).semantics(mergeDescendants = true) {}) {
                    Label(value ?: NONE, 17, if (i == 0) Yellow else Pale)
                    Label(name, 12, if (i == 0) Yellow else PaleQuiet)
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            val width = cell.bandwidthKhz?.let { "${number1(it / 1000f)} MHz wide" }
            Label(listOfNotNull(cell.mhz?.let { "${number1((it * 10).roundToInt() / 10f)} MHz" }, width).joinToString()
                .ifEmpty { "Frequency not reported" }, 13, Pale)
            Label(cell.metres?.let { "Tower within ${distance(it)}" } ?: "Distance not reported",
                13, Pale)
        }
    }
}

private fun number1(v: Float) = if (v % 1f == 0f) "${v.toInt()}" else "$v"

/** One dot is 1 dBm, as on the radio. The yellow line is the cell in use. */
@Composable
private fun Neighbours(serving: CellDetail, cells: List<CellDetail>) {
    val names = 86.dp
    val values = 54.dp
    Column(Modifier.padding(horizontal = Edge)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Neighbours", 15, modifier = Modifier.widthIn(min = names))
            if (cells.isNotEmpty() && serving.power != null) {
                BoxWithConstraints(Modifier.weight(1f)) {
                    Label("In use ${number(serving.power)}", 13, Amber, Modifier.align(
                        androidx.compose.ui.BiasAlignment(
                            // the label is centred on the line, but never leaves the row
                            ((litDots(serving.power, Mode.SIGNAL) / 60f - 0.5f) * 2 *
                                (maxWidth / (maxWidth - 72.dp))).coerceIn(-1f, 1f), 0f)))
                }
                Spacer(Modifier.width(values))
            }
        }
        if (cells.isEmpty()) BasicText("The phone reports no other cells right now.",
            Modifier.padding(top = 6.dp), TextStyle(Quiet, 15.sp, FontWeight.Medium, fontFamily = Face))
        for (cell in cells) Row(
            Modifier.heightIn(min = 40.dp).height(IntrinsicSize.Min)
                .semantics(mergeDescendants = true) {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.width(names)) {
                Label(cell.code?.toString() ?: NONE, 15)
                val kind = if (cell.generation != serving.generation) "${cell.generation}G " else ""
                Label(kind + (cell.band?.let { if (kind.isEmpty()) "Band $it" else "band $it" }
                    ?: if (kind.isEmpty()) "Band $NONE" else ""), 12)
            }
            Canvas(Modifier.weight(1f).fillMaxHeight()) {
                val pitch = size.width / 60
                val lit = litDots(cell.power!!, Mode.SIGNAL)
                val on = ArrayList<Offset>(240)
                val off = ArrayList<Offset>(240)
                for (c in 0 until 60) for (r in 0 until 4)
                    (if (c < lit) on else off) += Offset((c + 0.5f) * pitch, center.y + (r - 1.5f) * pitch)
                drawPoints(off, PointMode.Points, Hole, pitch * 0.3f, StrokeCap.Round)
                drawPoints(on, PointMode.Points, if (cell.alsoInUse) Amber else Ink, pitch * 0.78f,
                    StrokeCap.Round)
                serving.power?.let {
                    val x = litDots(it, Mode.SIGNAL) * pitch
                    drawLine(Yellow, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
                }
            }
            Column(Modifier.width(values), horizontalAlignment = Alignment.End) {
                Label(number(cell.power!!), 17, align = TextAlign.End)
                if (cell.alsoInUse) Label("In use", 12, Amber)
            }
        }
    }
}
