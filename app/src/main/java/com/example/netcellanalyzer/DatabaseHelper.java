package com.example.netcellanalyzer;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

public class DatabaseHelper extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "nca_db";
    private static final String TABLE_NAME = "logs_table";
    private static final int VERSION = 4;
    private static DatabaseHelper shared;

    /** One connection for the whole app, because the screen and the recorder write at once. */
    static synchronized DatabaseHelper get(Context context) {
        if (shared == null) shared = new DatabaseHelper(context.getApplicationContext());
        return shared;
    }

    private DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("create table " + TABLE_NAME +
                "(id INTEGER PRIMARY KEY, " +
                "operator TEXT, " +
                "signalPower INTEGER, " +
                "sinr INTEGER, " +
                "networkType TEXT, " +
                "freqBand INTEGER, " +
                "cellid INTEGER, " +
                "timestamp TEXT)");
        createIndex(db);
        createSurveys(db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            // 1.0 saved 2147483647 or 100 when there was no SNR, and bandwidth as the band.
            db.execSQL("UPDATE " + TABLE_NAME + " SET sinr = NULL WHERE sinr IN (2147483647, 100)");
            db.execSQL("UPDATE " + TABLE_NAME + " SET freqBand = NULL");
            db.execSQL("DELETE FROM " + TABLE_NAME + " WHERE signalPower >= 0");
            createIndex(db);
        }
        if (oldVersion < 3) createSurveys(db);
        else if (oldVersion < 4) db.execSQL("ALTER TABLE sessions ADD COLUMN name TEXT");
    }

    /**
     * Times are milliseconds since 1970. For a route, x and y are longitude and latitude. On a floor
     * plan they run from 0 to 1 across the picture. No signal is saved as a point without a dbm.
     */
    private void createSurveys(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sessions(id INTEGER PRIMARY KEY, kind TEXT NOT NULL, " +
                "started INTEGER NOT NULL, ended INTEGER, plan TEXT, name TEXT)");
        db.execSQL("CREATE TABLE points(id INTEGER PRIMARY KEY, session INTEGER NOT NULL, " +
                "time INTEGER NOT NULL, x REAL NOT NULL, y REAL NOT NULL, accuracy REAL, " +
                "operator TEXT, dbm INTEGER, snr INTEGER, generation INTEGER, band INTEGER, " +
                "cellid INTEGER, code INTEGER)");
        db.execSQL("CREATE INDEX points_session ON points(session)");
    }

    private void createIndex(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS logs_time ON " + TABLE_NAME + "(timestamp)");
    }

    public void logData(Reading r) {
        ContentValues values = new ContentValues();
        values.put("operator", r.operator);
        values.put("signalPower", r.dbm);
        values.put("sinr", r.snr);
        values.put("networkType", r.networkType);
        values.put("freqBand", r.band);
        values.put("cellid", r.cellId);
        values.put("timestamp", r.timestamp);
        getWritableDatabase().insert(TABLE_NAME, null, values);
    }

    /** Readings from a moment until now, oldest first. The moment is "yyyy-MM-dd HH:mm:ss". */
    public List<Reading> getReadingsSince(String moment) {
        String[] range = {moment};
        List<Reading> readings = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT operator, signalPower, sinr, " +
                "networkType, freqBand, cellid, timestamp FROM " + TABLE_NAME +
                " WHERE timestamp >= ? ORDER BY timestamp", range)) {
            while (c.moveToNext()) {
                readings.add(new Reading(c.getString(0), c.getInt(1),
                        c.isNull(2) ? null : (Integer) c.getInt(2), c.getString(3),
                        c.isNull(4) ? null : (Integer) c.getInt(4),
                        c.isNull(5) ? null : (Long) c.getLong(5), c.getString(6)));
            }
        }
        return readings;
    }
}
