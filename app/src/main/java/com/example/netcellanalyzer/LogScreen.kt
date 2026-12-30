package com.example.netcellanalyzer

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.roundToInt

private val Bright = Color(0xFFF3F5F4)
private val Lost = Color(0xFF7B8380)

@Composable
fun LogScreen(onOpen: (Session) -> Unit) {
    val model: LogModel = viewModel()
    val context = LocalContext.current
    LaunchedEffect(Recorder.recording) { model.refresh() }
    val entries = model.entries ?: return // the first load takes a moment, so nothing flashes by
    val chosen = entries.filter { it.session.id in model.chosen }
    val both = if (chosen.size == 2) Comparison(chosen[0], chosen[1]) else null
    var renaming by remember { mutableStateOf<Entry?>(null) }
    var deleting by remember { mutableStateOf<Entry?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val stacked = maxWidth < 350.dp || LocalDensity.current.fontScale > 1.15f
        val inner = minOf(maxWidth, 480.dp) - Edge * 2
        if (entries.isEmpty()) {
            Chart(null, null, inner)
            Note("Nothing recorded yet. Surveys you record are kept here.",
                Modifier.padding(top = 90.dp))
            return@BoxWithConstraints
        }
        LazyColumn(Modifier.widthIn(max = 480.dp).fillMaxSize()) {
            item {
                Column(Modifier.padding(horizontal = Edge)) {
                    Spacer(Modifier.height(8.dp))
                    Chart(both?.before ?: chosen.firstOrNull(), both?.after, inner)
                    Spacer(Modifier.height(8.dp))
                    Legend(both)
                    Spacer(Modifier.height(6.dp))
                    val single = chosen.firstOrNull()
                    if (both != null) {
                        val (big, small) = gainText(both.gain)
                        Facts(big, small, compareRows(both), stacked)
                    } else if (single != null) Facts(single.average?.let(::number) ?: "\u2013\u2013",
                        "dBm average", singleRows(single).drop(1) + ("Readings" to "${single.readings}"),
                        stacked)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().height(50.dp).keySlot()) {
                        for (f in Format.entries) Key("Export ${f.label}", f.label,
                            !model.exporting && (f != Format.KML || chosen.any { it.session.kind == Kind.ROUTE })) {
                            model.export(f, chosen) { context.startActivity(it) }
                        }
                    }
                    if (both == null && single != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth().height(50.dp).keySlot()) {
                            Key("Show on map", "Map", !Recorder.recording) { onOpen(single.session) }
                            Key("Rename", "Rename") { renaming = single }
                            Key("Delete", "Delete") { deleting = single }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            items(entries, { it.session.id }) { entry ->
                Row(entry, when {
                    entry === both?.after -> Yellow
                    entry in chosen -> Bright
                    else -> null
                }) { model.toggle(entry.session.id) }
            }
            item {
                Box(Modifier.fillMaxWidth().background(Ink).padding(start = Edge, end = Edge,
                    top = 4.dp, bottom = 14.dp)) {
                    if (entries.size > 1) Label("Choose two to compare them.", 13, PaleQuiet)
                }
            }
        }
    }

    renaming?.let { entry ->
        Rename(entry, { renaming = null }) { model.rename(entry, it); renaming = null }
    }
    deleting?.let { entry ->
        Ask("Delete \u201C${entry.name}\u201D? This removes its ${entry.readings} readings for good.",
            { deleting = null }, "Keep", "Delete") { model.delete(entry); deleting = null }
    }
    if (model.failed) Ask("The file could not be written. The phone's storage may be full.",
        { model.failed = false }, null, "OK") { model.failed = false }
}

@Composable
private fun RowScope.Key(
    spoken: String, text: String, enabled: Boolean = true, onClick: () -> Unit,
) = PushKey(onClick, Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = spoken },
    enabled = enabled) { DialLabel(text, 15) }

/** One dot is 1 dBm, as on the radio. */
@Composable
private fun Chart(before: Entry?, after: Entry?, width: Dp) = Canvas(
    Modifier.size(width, width / COLUMNS * ROWS * 0.72f).clearAndSetSemantics {
        contentDescription = "Signal from start to end"
    }
) {
    val pitch = size.width / COLUMNS
    val rise = size.height / ROWS
    val layers = LinkedHashMap<Color, ArrayList<Offset>>()
    for (c in 0 until COLUMNS) {
        fun lit(e: Entry?) = e?.profile?.get(c)?.let { litDots(it, Mode.SIGNAL) } ?: 0
        val a = lit(before)
        val b = if (after == null) a else lit(after)
        for (r in 0 until ROWS) {
            val color = if (r < a && r < b) Ink else if (r < b) Yellow else if (r < a) Lost else Hole
            layers.getOrPut(color) { ArrayList() } +=
                Offset((c + 0.5f) * pitch, size.height - (r + 0.5f) * rise)
        }
    }
    for ((color, dots) in layers) drawPoints(dots, PointMode.Points, color,
        minOf(pitch, rise) * if (color == Hole) 0.3f else 0.78f, StrokeCap.Round)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(both: Comparison?) {
    if (both == null) Row(Modifier.fillMaxWidth()) {
        Label("Start", 13, modifier = Modifier.weight(1f))
        Label("End", 13)
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((color, name) in listOf(Ink to "Both", Yellow to "Stronger after", Lost to "Weaker after"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(9.dp)) { drawCircle(color) }
                    Spacer(Modifier.width(6.dp))
                    Label(name, 13)
                }
        }
        if (both.caution != null) Label(both.caution, 13, Amber, Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Facts(big: String, small: String, rows: List<Pair<String, String>>, stacked: Boolean) {
    val number: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            BasicText(big, style = TextStyle(Ink, 54.sp, FontWeight.Medium, fontFamily = Face,
                letterSpacing = (-0.05).em), maxLines = 1, softWrap = false)
            Label(small, 15)
        }
    }
    val table: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            for ((name, value) in rows) Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics(mergeDescendants = true) {}
            ) {
                Label(name, 15, modifier = Modifier.weight(1f))
                Label(value, 17)
            }
        }
    }
    if (stacked) Column {
        number(Modifier)
        Spacer(Modifier.height(8.dp))
        table(Modifier.fillMaxWidth())
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        number(Modifier.weight(1f))
        table(Modifier.weight(1.15f))
    }
}

/** The lamp shows the survey's colour in the chart. */
@Composable
private fun Row(entry: Entry, lamp: Color?, onClick: () -> Unit) {
    val context = LocalContext.current
    val details = remember(entry) {
        listOfNotNull(
            DateUtils.formatDateTime(context, entry.session.started, DateUtils.FORMAT_SHOW_DATE or
                DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL),
            if (entry.minutes > 0) "${entry.minutes} min" else "under 1 min",
            if (entry.session.kind == Kind.ROUTE) distance(entry.metres.roundToInt()) else "floor plan",
        ).joinToString()
    }
    Row(
        Modifier.fillMaxWidth().background(Ink)
            .toggleable(lamp != null, role = Role.Checkbox) { onClick() }
            .padding(horizontal = Edge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(16.dp)) {
            if (lamp != null) drawCircle(lamp)
            else drawCircle(Color(0xFF7D8582), size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        }
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            for ((text, size, color) in listOf(Triple(entry.name, 16, Bright), Triple(details, 13, PaleQuiet)))
                BasicText(text, style = TextStyle(color, size.sp, FontWeight.Medium, fontFamily = Face),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Canvas(Modifier.size(84.dp, 28.dp).clearAndSetSemantics { }) {
            val pitch = size.width / 24
            val on = ArrayList<Offset>()
            val off = ArrayList<Offset>()
            for (c in 0 until 24) {
                val dbm = entry.profile[c * COLUMNS / 24]
                val lit = if (dbm == null) 0 else ((dbm + 120) / 7.5f).roundToInt().coerceIn(1, 8)
                for (r in 0 until 8)
                    (if (r < lit) on else off) += Offset((c + 0.5f) * pitch, size.height - (r + 0.5f) * pitch)
            }
            drawPoints(off, PointMode.Points, Quiet, pitch * 0.28f, StrokeCap.Round)
            drawPoints(on, PointMode.Points, if (lamp == Yellow) Yellow else Color(0xFFE3E6E4), pitch * 0.76f,
                StrokeCap.Round)
        }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier) = BasicText(text,
    modifier.widthIn(max = 260.dp).background(Dial, RoundedCornerShape(8.dp)).padding(16.dp),
    TextStyle(Ink, 15.sp, FontWeight.Medium, fontFamily = Face, lineHeight = 21.sp))

@Composable
private fun Card(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Dialog(onClose) {
    Column(Modifier.widthIn(max = 340.dp).fillMaxWidth().background(Body, RoundedCornerShape(10.dp))
        .padding(20.dp), content = content)
}

@Composable
private fun Answers(no: String?, yes: String, onNo: () -> Unit, onYes: () -> Unit) {
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth().height(54.dp).keySlot()) {
        if (no != null) Key(no, no, onClick = onNo)
        Key(yes, yes, onClick = onYes)
    }
}

@Composable
private fun Ask(text: String, onClose: () -> Unit, no: String?, yes: String, onYes: () -> Unit) =
    Card(onClose) {
        BasicText(text, style = TextStyle(Ink, 16.sp, FontWeight.Medium, fontFamily = Face,
            lineHeight = 22.sp))
        Answers(no, yes, onClose, onYes)
    }

@Composable
private fun Rename(entry: Entry, onClose: () -> Unit, onSave: (String) -> Unit) = Card(onClose) {
    val old = entry.session.name.orEmpty()
    // The old name starts selected, so typing replaces it.
    var field by remember { mutableStateOf(TextFieldValue(old, TextRange(0, old.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Label("Name", 13)
    Spacer(Modifier.height(6.dp))
    BasicTextField(field, { if (it.text.length <= 60) field = it },
        Modifier.fillMaxWidth().focusRequester(focus).background(Dial, RoundedCornerShape(5.dp))
            .padding(horizontal = 12.dp, vertical = 13.dp),
        textStyle = TextStyle(Ink, 17.sp, FontWeight.Medium, fontFamily = Face), singleLine = true,
        cursorBrush = SolidColor(Amber),
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSave(field.text) }))
    Answers("Cancel", "Save", onClose) { onSave(field.text) }
}
