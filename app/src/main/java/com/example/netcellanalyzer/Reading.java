package com.example.netcellanalyzer;

/** One measurement of the cell the phone is connected to. Null means the phone did not report it. */
public class Reading {
    public final String operator;
    public final int dbm;
    public final Integer snr;
    public final String networkType;
    public final Integer band;
    public final Long cellId;
    public final String timestamp;

    public Reading(String operator, int dbm, Integer snr, String networkType, Integer band,
                   Long cellId, String timestamp) {
        this.operator = operator;
        this.dbm = dbm;
        this.snr = snr;
        this.networkType = networkType;
        this.band = band;
        this.cellId = cellId;
        this.timestamp = timestamp;
    }

    /** The operator's name exactly as the phone gives it. */
    public static String displayName(String operator) {
        String name = operator == null ? "" : operator.trim();
        return name.isEmpty() ? "Unknown" : name;
    }

    /** 2 to 5, or 0 when the type is unknown. Also understands the names saved by version 1.0. */
    public static int generation(String networkType) {
        if (networkType == null) return 0;
        switch (networkType) {
            case "GSM":
            case "GPRS":
            case "EDGE":
            case "CDMA":
            case "1xRTT":
            case "iDen":
                return 2;
            case "WCDMA":
            case "TD-SCDMA":
            case "UMTS":
            case "HSPA":
            case "HSPA+":
            case "HSDPA":
            case "HSUPA":
            case "EVDO rev. 0":
            case "EVDO rev. A":
            case "EVDO rev. B":
            case "eHRPD":
                return 3;
            case "LTE":
                return 4;
            case "5G":
                return 5;
            default:
                return 0;
        }
    }
}
