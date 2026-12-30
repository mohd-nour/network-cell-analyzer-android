package com.example.netcellanalyzer;

import android.annotation.SuppressLint;
import android.os.Build;
import android.telephony.CellIdentityGsm;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityNr;
import android.telephony.CellIdentityTdscdma;
import android.telephony.CellIdentityWcdma;
import android.telephony.CellInfo;
import android.telephony.CellInfoCdma;
import android.telephony.CellInfoGsm;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoNr;
import android.telephony.CellInfoTdscdma;
import android.telephony.CellInfoWcdma;
import android.telephony.CellSignalStrengthNr;

import java.util.List;

/** Turns what Android reports about the connected cell into a {@link Reading}. */
public final class CellReader {
    private CellReader() {}

    /** Returns the connected cell, or null when there is none or it has no signal value. */
    public static Reading read(List<CellInfo> cells, String operator, String timestamp) {
        if (cells == null) return null;
        for (CellInfo cell : cells) {
            if (!cell.isRegistered()) continue;
            Reading reading = read(cell, operator, timestamp);
            if (reading != null) return reading;
        }
        return null;
    }

    @SuppressLint("NewApi") // each newer class is only reached behind its version check
    private static Reading read(CellInfo cell, String operator, String time) {
        if (cell instanceof CellInfoLte) {
            CellInfoLte lte = (CellInfoLte) cell;
            CellIdentityLte id = lte.getCellIdentity();
            Integer snr = known(lte.getCellSignalStrength().getRssnr());
            // Before Android 10 many phones report SNR in tenths of a dB.
            if (snr != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                    && Math.abs(snr) > 30) snr = Math.round(snr / 10f);
            Integer band = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? first(id.getBands()) : null;
            if (band == null) band = Bands.fromEarfcn(id.getEarfcn());
            return make(operator, lte.getCellSignalStrength().getDbm(), snr, "LTE", band,
                    known(id.getCi()), time);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell instanceof CellInfoNr) {
            CellInfoNr nr = (CellInfoNr) cell;
            CellIdentityNr id = (CellIdentityNr) nr.getCellIdentity();
            CellSignalStrengthNr signal = (CellSignalStrengthNr) nr.getCellSignalStrength();
            Integer band = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? first(id.getBands()) : null;
            Long cellId = id.getNci() == CellInfo.UNAVAILABLE_LONG ? null : (Long) id.getNci();
            return make(operator, signal.getDbm(), known(signal.getSsSinr()), "5G", band,
                    cellId, time);
        }
        if (cell instanceof CellInfoWcdma) {
            CellInfoWcdma wcdma = (CellInfoWcdma) cell;
            CellIdentityWcdma id = wcdma.getCellIdentity();
            return make(operator, wcdma.getCellSignalStrength().getDbm(), null, "WCDMA",
                    Bands.fromUarfcn(id.getUarfcn()), known(id.getCid()), time);
        }
        if (cell instanceof CellInfoGsm) {
            CellInfoGsm gsm = (CellInfoGsm) cell;
            CellIdentityGsm id = gsm.getCellIdentity();
            return make(operator, gsm.getCellSignalStrength().getDbm(), null, "GSM",
                    Bands.fromArfcn(id.getArfcn()), known(id.getCid()), time);
        }
        if (cell instanceof CellInfoCdma) {
            CellInfoCdma cdma = (CellInfoCdma) cell;
            return make(operator, cdma.getCellSignalStrength().getDbm(), null, "CDMA", null,
                    known(cdma.getCellIdentity().getBasestationId()), time);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell instanceof CellInfoTdscdma) {
            CellInfoTdscdma td = (CellInfoTdscdma) cell;
            CellIdentityTdscdma id = td.getCellIdentity();
            return make(operator, td.getCellSignalStrength().getDbm(), null, "TD-SCDMA", null,
                    known(id.getCid()), time);
        }
        return null;
    }

    private static Reading make(String operator, int dbm, Integer snr, String type, Integer band,
                                Number cellId, String time) {
        if (dbm >= 0 || dbm < -160) return null; // no usable signal value
        return new Reading(operator, dbm, snr, type, band,
                cellId == null ? null : (Long) cellId.longValue(), time);
    }

    /** Android uses the largest int to say "not available". */
    private static Integer known(int value) {
        return value == Integer.MAX_VALUE ? null : (Integer) value;
    }

    private static Integer first(int[] bands) {
        return bands.length == 0 ? null : (Integer) bands[0];
    }
}
