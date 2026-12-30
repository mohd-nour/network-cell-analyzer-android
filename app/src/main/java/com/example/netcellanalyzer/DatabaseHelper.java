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
    private static final int VERSION = 2;

    DatabaseHelper(Context context) {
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

    /** The first and last minute with a reading, as "yyyy-MM-dd HH:mm", or null when empty. */
    public String[] getRange() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT substr(MIN(timestamp), 1, 16), " +
                "substr(MAX(timestamp), 1, 16) FROM " + TABLE_NAME, null)) {
            c.moveToFirst();
            return c.isNull(0) ? null : new String[]{c.getString(0), c.getString(1)};
        }
    }

    /** Readings from the start of one minute to the end of another. The order does not matter. */
    public List<Reading> getReadings(String minuteA, String minuteB) {
        boolean ordered = minuteA.compareTo(minuteB) <= 0;
        String[] range = {(ordered ? minuteA : minuteB) + ":00", (ordered ? minuteB : minuteA) + ":59"};
        List<Reading> readings = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT operator, signalPower, sinr, " +
                "networkType, freqBand, cellid, timestamp FROM " + TABLE_NAME +
                " WHERE timestamp BETWEEN ? AND ? ORDER BY timestamp", range)) {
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
