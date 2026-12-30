package com.example.netcellanalyzer

import android.content.ContentValues
import android.content.Context

/** Saves and loads surveys. Call it away from the main thread. */
class SurveyStore(context: Context) {
    private val database = DatabaseHelper.get(context)

    fun create(kind: Kind, plan: String?): Session {
        val now = System.currentTimeMillis()
        val id = database.writableDatabase.insertOrThrow("sessions", null, ContentValues().apply {
            put("kind", kind.name)
            put("started", now)
            put("plan", plan)
        })
        return Session(id, kind, now, null, plan)
    }

    /** Ends a session. One without any points is not worth keeping. */
    fun finish(id: Long, time: Long) {
        val db = database.writableDatabase
        db.execSQL("UPDATE sessions SET ended = ? WHERE id = ?", arrayOf(time, id))
        db.execSQL("DELETE FROM sessions WHERE id = ? AND id NOT IN (SELECT session FROM points)",
            arrayOf(id))
    }

    /** After a crash or a dead battery, a session ends at its last point. */
    fun finishInterrupted() {
        val db = database.writableDatabase
        db.execSQL("DELETE FROM sessions WHERE ended IS NULL AND id NOT IN (SELECT session FROM points)")
        db.execSQL("UPDATE sessions SET ended = (SELECT MAX(time) FROM points WHERE session = " +
            "sessions.id) WHERE ended IS NULL")
    }

    fun add(session: Long, p: SurveyPoint) {
        database.writableDatabase.insertOrThrow("points", null, ContentValues().apply {
            put("session", session)
            put("time", p.time)
            put("x", p.x)
            put("y", p.y)
            put("accuracy", p.accuracy)
            put("operator", p.operator)
            put("dbm", p.dbm)
            put("snr", p.snr)
            put("generation", p.generation)
            put("band", p.band)
            put("cellid", p.cellId)
            put("code", p.code)
        })
    }

    fun latest(kind: Kind): Session? = sessions("WHERE kind = ?", arrayOf(kind.name), 1).firstOrNull()

    /** Finished surveys, newest first. */
    fun finished(): List<Session> = sessions("WHERE ended IS NOT NULL", null, -1)

    private fun sessions(where: String, values: Array<String>?, limit: Int): List<Session> =
        database.readableDatabase.rawQuery("SELECT id, kind, started, ended, plan, name FROM sessions " +
            "$where ORDER BY started DESC LIMIT $limit", values).use { c ->
            buildList {
                while (c.moveToNext()) add(Session(c.getLong(0), Kind.valueOf(c.getString(1)),
                    c.getLong(2), if (c.isNull(3)) null else c.getLong(3), c.getString(4), c.getString(5)))
            }
        }

    fun rename(id: Long, name: String?) {
        database.writableDatabase.execSQL("UPDATE sessions SET name = ? WHERE id = ?", arrayOf(name, id))
    }

    fun delete(id: Long) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            db.delete("points", "session = ?", arrayOf(id.toString()))
            db.delete("sessions", "id = ?", arrayOf(id.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun points(session: Long): List<SurveyPoint> = database.readableDatabase.rawQuery(
        "SELECT time, x, y, accuracy, operator, dbm, snr, generation, band, cellid, code " +
            "FROM points WHERE session = ? ORDER BY time, id", arrayOf(session.toString()),
    ).use { c ->
        fun int(i: Int) = if (c.isNull(i)) null else c.getInt(i)
        buildList {
            while (c.moveToNext()) add(SurveyPoint(c.getLong(0), c.getDouble(1), c.getDouble(2),
                if (c.isNull(3)) null else c.getFloat(3), c.getString(4).orEmpty(), int(5), int(6),
                c.getInt(7), int(8), if (c.isNull(9)) null else c.getLong(9), int(10)))
        }
    }

    fun planInUse(plan: String): Boolean = database.readableDatabase
        .rawQuery("SELECT 1 FROM sessions WHERE plan = ? LIMIT 1", arrayOf(plan))
        .use { it.moveToFirst() }
}
