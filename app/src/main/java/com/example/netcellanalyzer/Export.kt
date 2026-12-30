package com.example.netcellanalyzer

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ISO 8601 with the offset from UTC, so the time is clear in any country. */
private fun iso(time: Long) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date(time))

private fun coordinate(value: Double) = "%.6f".format(Locale.US, value)

/** Quotes a text cell. A leading = + - or @ would make a spreadsheet run it as a formula. */
private fun cell(text: String): String {
    val safe = if (text.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
    return "\"" + safe.replace("\"", "\"\"") + "\""
}

/** One row per reading. Empty cells were not reported by the phone. */
fun csv(surveys: List<Pair<Entry, List<SurveyPoint>>>): String = buildString {
    append("survey,time,latitude,longitude,accuracy_m,plan_x,plan_y,operator,generation,signal_dbm," +
        "snr_db,band,cell_id,cell_code\r\n")
    for ((entry, points) in surveys) for (p in points) {
        val route = entry.session.kind == Kind.ROUTE
        append(listOf(
            cell(entry.name), iso(p.time),
            if (route) coordinate(p.y) else "", if (route) coordinate(p.x) else "",
            p.accuracy?.let { "%.1f".format(Locale.US, it) } ?: "",
            if (route) "" else "%.4f".format(Locale.US, p.x),
            if (route) "" else "%.4f".format(Locale.US, p.y),
            cell(p.operator), if (p.generation > 0) "${p.generation}G" else "",
            p.dbm ?: "", p.snr ?: "", p.band ?: "", p.cellId ?: "", p.code ?: "",
        ).joinToString(",")).append("\r\n")
    }
}

private fun xml(text: String) = text.filter { it >= ' ' }
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

/** Strength classes for map programs. Lines get thinner as well as changing colour. */
private enum class Level(val label: String, val color: String, val width: Int) { // color is aabbggrr
    EXCELLENT("Excellent", "ff5b8c1a", 8), GOOD("Good", "ff6fc98f", 6), FAIR("Fair", "ff00b4f5", 5),
    WEAK("Weak", "ff1f6fe8", 4), NONE("No signal", "ff2a2ac8", 3)
}

private fun level(dbm: Int?) = when {
    dbm == null -> Level.NONE
    dbm >= -80 -> Level.EXCELLENT
    dbm >= -90 -> Level.GOOD
    dbm >= -100 -> Level.FAIR
    else -> Level.WEAK
}

/** Routes for Google Earth and other map programs. Floor plans have no place on a map. */
fun kml(surveys: List<Pair<Entry, List<SurveyPoint>>>): String = buildString {
    append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    append("<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document><name>Signal survey</name>\n")
    for (l in Level.entries) append("<Style id=\"${l.name}\"><LineStyle><color>${l.color}</color>" +
        "<width>${l.width}</width></LineStyle></Style>\n")
    for ((entry, points) in surveys) {
        if (entry.session.kind != Kind.ROUTE || points.isEmpty()) continue
        append("<Folder><name>${xml(entry.name)}</name><description>${iso(entry.session.started)}" +
            "</description>\n")
        // Neighbouring steps of the same strength become one line.
        var from = 0
        while (from < points.size - 1) {
            val l = level(points[from + 1].dbm)
            var to = from + 1
            val broken = impossible(points[from], points[to])
            while (!broken && to + 1 < points.size && level(points[to + 1].dbm) == l &&
                !impossible(points[to], points[to + 1])) to++
            if (!broken) {
                append("<Placemark><name>${l.label}</name><styleUrl>#${l.name}</styleUrl><LineString>" +
                    "<tessellate>1</tessellate><coordinates>")
                points.subList(from, to + 1).joinTo(this, " ") { "${coordinate(it.x)},${coordinate(it.y)}" }
                append("</coordinates></LineString></Placemark>\n")
            }
            from = to
        }
        for (m in Route(points).marks) append("<Placemark><name>${xml(m.label)}</name><TimeStamp><when>" +
            "${iso(m.at.time)}</when></TimeStamp><Point><coordinates>${coordinate(m.at.x)}," +
            "${coordinate(m.at.y)}</coordinates></Point></Placemark>\n")
        append("</Folder>\n")
    }
    append("</Document></kml>\n")
}
