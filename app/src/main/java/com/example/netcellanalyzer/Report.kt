package com.example.netcellanalyzer

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.text.TextPaint
import android.text.TextUtils
import android.text.format.DateUtils
import java.io.OutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** A printable report: a comparison page when there are two surveys, then a page for each one. */
class Report(private val context: Context) {
    // Letter paper where it is the standard, A4 everywhere else. In points, 72 to an inch.
    private val letter = Locale.getDefault().country in
        setOf("US", "CA", "MX", "CO", "VE", "CL", "PH", "PR", "GT", "CR", "PA", "DO", "SV", "NI")
    private val width = if (letter) 612 else 595
    private val height = if (letter) 792 else 842
    private val edge = 48f
    private val face = context.resources.getFont(R.font.host_grotesk)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ink = Color.rgb(0x1D, 0x20, 0x21)
    private val yellow = Color.rgb(0xF5, 0xB4, 0x00)
    private val grey = Color.rgb(0x5D, 0x65, 0x63)
    private val lost = Color.rgb(0x9A, 0xA1, 0x9F)
    private val hole = Color.rgb(0xC4, 0xCA, 0xC8)

    fun write(surveys: List<Pair<Entry, List<SurveyPoint>>>, out: OutputStream) {
        val document = PdfDocument()
        try {
            var number = 1
            fun page(draw: (Canvas) -> Unit) {
                val page = document.startPage(PdfDocument.PageInfo.Builder(width, height, number++).create())
                draw(page.canvas)
                document.finishPage(page)
            }
            if (surveys.size == 2) page { comparison(it, Comparison(surveys[0].first, surveys[1].first)) }
            for ((entry, points) in surveys) page { single(it, entry, points) }
            document.writeTo(out)
        } finally {
            document.close()
        }
    }

    private fun Canvas.text(
        text: String, x: Float, y: Float, size: Float, color: Int = ink,
        align: Paint.Align = Paint.Align.LEFT, limit: Float = width - 2 * edge,
    ) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            fontVariationSettings = "'wght' 500"
            textSize = size
            this.color = color
            textAlign = align
        }
        val fits = TextUtils.ellipsize(text, paint, limit, TextUtils.TruncateAt.END).toString()
        drawText(fits, x, y, paint)
    }

    private fun Canvas.rows(rows: List<Pair<String, String>>, left: Float, right: Float, top: Float) {
        rows.forEachIndexed { i, (name, value) ->
            val y = top + i * 20
            text(name, left, y, 11f, limit = (right - left) * 0.7f)
            text(value, right, y, 12f, align = Paint.Align.RIGHT)
            line.color = hole
            line.strokeWidth = 0.5f
            drawLine(left, y + 6, right, y + 6, line)
        }
    }

    private fun date(time: Long) = DateUtils.formatDateTime(context, time,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME)

    private fun comparison(c: Canvas, both: Comparison) {
        c.text("${both.before.name} and ${both.after.name}", edge, 70f, 22f)
        c.text("Signal before and after", edge, 90f, 11f, grey)
        val columns = COLUMNS
        val pitch = (width - 2 * edge) / columns
        val top = 116f
        for (x in 0 until columns) {
            val a = both.before.profile[x]?.let { litDots(it, Mode.SIGNAL) } ?: 0
            val b = both.after.profile[x]?.let { litDots(it, Mode.SIGNAL) } ?: 0
            for (y in 0 until ROWS) {
                fill.color = if (y < a && y < b) ink else if (y < b) yellow else if (y < a) lost else hole
                c.drawCircle(edge + (x + 0.5f) * pitch, top + (ROWS - y - 0.5f) * pitch * 0.75f,
                    if (y < max(a, b)) pitch * 0.29f else pitch * 0.09f, fill)
            }
        }
        var y = top + ROWS * pitch * 0.75f + 20
        var x = edge
        for ((color, name) in listOf(ink to "Both", yellow to "Stronger after", lost to "Weaker after")) {
            fill.color = color
            c.drawCircle(x + 4, y - 4, 4f, fill)
            c.text(name, x + 13, y, 11f)
            x += 110
        }
        y += 66
        c.text(gainText(both.gain).first, edge, y, 44f)
        c.text(gainText(both.gain).second, edge, y + 20, 12f)
        c.rows(compareRows(both), width / 2f, width - edge, y - 26)
        y += 84
        for ((label, e) in listOf("Before" to both.before, "After" to both.after)) {
            c.text("$label: ${e.name}, ${date(e.session.started)}", edge, y, 11f, grey)
            y += 17
        }
        both.caution?.let { c.text("$it The chart is a rough guide.", edge, y + 6, 11f, grey) }
    }

    private fun single(c: Canvas, entry: Entry, points: List<SurveyPoint>) {
        c.text(entry.name, edge, 70f, 22f)
        c.text(date(entry.session.started), edge, 90f, 11f, grey)
        val route = entry.session.kind == Kind.ROUTE
        val rows = 66
        val side = width - 2 * edge
        val pitch = side / COLUMNS
        val top = 108f
        val marks = if (route) Route(points).marks else emptyList()
        var aspect = 1f
        if (!route && entry.session.plan != null) {
            val picture = BitmapFactory.decodeFile(Recorder.planFile(entry.session.plan).path,
                planOptions(Recorder.planFile(entry.session.plan).path))
            if (picture != null) {
                aspect = picture.width / picture.height.toFloat()
                val (w, h) = planSize(aspect, COLUMNS, rows)
                val left = edge + ((COLUMNS - 1 - w) / 2 + 0.5f) * pitch
                val y = top + ((rows - 1 - h) / 2 + 0.5f) * pitch
                c.drawBitmap(picture, null, RectF(left, y, left + w * pitch, y + h * pitch),
                    Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 170 })
                picture.recycle()
            }
        }
        val map = if (route) routeMap(points, marks, COLUMNS, rows) else planMap(points, aspect, COLUMNS, rows)
        fun x(s: Spot) = edge + (s.x + 0.5f) * pitch
        fun y(s: Spot) = top + (s.y + 0.5f) * pitch
        for (r in 0 until rows) for (col in 0 until COLUMNS) {
            val radius = map.radii[r * COLUMNS + col]
            fill.color = if (radius < 0.15f) hole else ink
            val s = Spot(col.toFloat(), r.toFloat())
            c.drawCircle(x(s), y(s), pitch * if (radius < 0.15f) 0.09f else radius * 0.86f, fill)
        }
        line.color = ink
        line.strokeWidth = 0.9f
        for (s in map.hollow) {
            fill.color = Color.WHITE
            c.drawCircle(x(s), y(s), pitch * 0.45f, fill)
            c.drawCircle(x(s), y(s), pitch * 0.45f, line)
        }
        // On paper the marks are numbered, with the list below, so they never cover the route.
        val listed = map.marks.take(6)
        listed.forEachIndexed { i, (s, _) ->
            fill.color = yellow
            c.drawCircle(x(s), y(s), 7.5f, fill)
            c.text("${i + 1}", x(s), y(s) + 3.6f, 10f, align = Paint.Align.CENTER)
        }
        var bottom = top + rows * pitch + 14
        c.text("Larger dots mean a stronger signal. Rings mean no signal.", edge, bottom, 10f, grey)
        if (route && map.metresPerDot > 0) {
            val metres = roundDistance(110 / pitch * map.metresPerDot)
            val long = (metres / map.metresPerDot * pitch).toFloat()
            c.drawLine(width - edge - long, bottom, width - edge, bottom, line)
            c.text(distance(metres), width - edge - long / 2, bottom - 4, 10f, align = Paint.Align.CENTER)
        }
        bottom += 30
        val facts = singleRows(entry) + listOf("Readings" to "${entry.readings}") +
            (if (route) listOf("Distance" to distance(entry.metres.roundToInt())) else emptyList())
        c.rows(facts, edge, width / 2f - 16, bottom)
        listed.forEachIndexed { i, (_, label) ->
            c.text("${i + 1}   $label", width / 2f + 16, bottom + i * 20, 11f)
        }
    }
}

fun gainText(gain: Int?): Pair<String, String> = when {
    gain == null -> "\u2013\u2013" to "No signal to compare"
    gain > 0 -> "+$gain" to "dB better"
    gain < 0 -> number(gain) to "dB worse"
    else -> "0" to "dB, the same"
}

private fun show(value: Int?) = value?.let(::number) ?: "\u2013\u2013"

fun compareRows(both: Comparison): List<Pair<String, String>> {
    val a = both.before
    val b = both.after
    return listOf("Average before" to show(a.average), "Average after" to show(b.average)) +
        if (a.withoutSignal > 0 || b.withoutSignal > 0) listOf(
            "No signal before" to "${a.withoutSignal}%", "No signal after" to "${b.withoutSignal}%")
        else listOf("Weakest before" to show(a.weakest), "Weakest after" to show(b.weakest))
}

fun singleRows(entry: Entry): List<Pair<String, String>> = listOf(
    "Average" to show(entry.average), "Strongest" to show(entry.strongest),
    "Weakest" to show(entry.weakest), "No signal" to "${entry.withoutSignal}%")
