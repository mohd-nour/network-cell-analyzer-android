package com.example.netcellanalyzer

import android.os.Build
import android.telephony.CellIdentityNr
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthNr
import kotlin.math.abs
import kotlin.math.roundToInt

/** One measurement and the scale it is drawn on. From [good] upwards the value is good. */
data class Gauge(
    val name: String, val value: Int?, val low: Int, val high: Int, val step: Int, val good: Int,
    val unit: String,
)

/** Everything Android reports about one cell. Null means the phone did not report it. */
data class CellDetail(
    val generation: Int,
    val power: Int?,
    val gauges: List<Gauge>,
    val band: Int?,
    val channel: Int?,
    val mhz: Float?,
    /** The short number that tells nearby cells apart: PCI, PSC or BSIC. */
    val code: Int?,
    /** Identity numbers with the names engineers use for them. */
    val ids: List<Pair<String, String?>>,
    val bandwidthKhz: Int? = null,
    val metres: Int? = null,
    /** A second cell the phone uses together with the main one, such as 5G next to 4G. */
    val alsoInUse: Boolean = false,
)

/** One SIM: the cell it uses and the other cells it can hear, strongest first. */
data class Sim(
    val id: Int, val operator: String, val serving: CellDetail?, val neighbours: List<CellDetail>,
)

fun simOf(id: Int, operator: String, serving: CellInfo?, cells: List<CellInfo>) = Sim(
    id, Reading.displayName(operator), serving?.let(::detailOf),
    cells.filter { it !== serving && !it.isRegistered }
        .mapNotNull(::detailOf).filter { it.power != null }
        .sortedByDescending { it.power },
)

/** The registered cell with a signal value. Some phones list both SIMs' cells in one answer. */
fun servingCell(cells: List<CellInfo>, networkCode: String?): CellInfo? {
    val usable = cells.filter { it.isRegistered && CellReader.read(it, "", "") != null }
    return usable.firstOrNull { !networkCode.isNullOrEmpty() && codeOf(it) == networkCode }
        ?: usable.firstOrNull()
}

private fun codeOf(cell: CellInfo): String? {
    if (Build.VERSION.SDK_INT < 28) return null
    return when {
        cell is CellInfoLte -> cell.cellIdentity.run { join(mccString, mncString) }
        cell is CellInfoWcdma -> cell.cellIdentity.run { join(mccString, mncString) }
        cell is CellInfoGsm -> cell.cellIdentity.run { join(mccString, mncString) }
        Build.VERSION.SDK_INT >= 29 && cell is CellInfoNr ->
            (cell.cellIdentity as CellIdentityNr).run { join(mccString, mncString) }
        else -> null
    }
}

private fun join(mcc: String?, mnc: String?) = if (mcc == null || mnc == null) null else mcc + mnc

fun detailOf(cell: CellInfo): CellDetail? {
    val secondary = Build.VERSION.SDK_INT >= 28 &&
        cell.cellConnectionStatus == CellInfo.CONNECTION_SECONDARY_SERVING
    return when {
        cell is CellInfoLte -> {
            val id = cell.cellIdentity
            val s = cell.cellSignalStrength
            // Before Android 10 many phones report SNR in tenths of a dB.
            val snr = s.rssnr.known()?.let {
                if (Build.VERSION.SDK_INT < 29 && abs(it) > 30) (it / 10f).roundToInt() else it
            }
            val power = s.dbm.power()
            CellDetail(
                4, power,
                listOf(
                    Gauge("RSRP", power, -120, -60, 20, -95, "dBm"),
                    Gauge("RSRQ", s.rsrq.known(), -20, -4, 4, -12, "dB"),
                    Gauge("RSSI", if (Build.VERSION.SDK_INT >= 29) s.rssi.known() else null,
                        -100, -40, 20, -75, "dBm"),
                    Gauge("SNR", snr, -10, 30, 10, 10, "dB"),
                    Gauge("CQI", s.cqi.known(), 0, 15, 5, 9, ""),
                ),
                (if (Build.VERSION.SDK_INT >= 30) id.bands.firstOrNull() else null)
                    ?: Bands.fromEarfcn(id.earfcn),
                id.earfcn.known(), Bands.lteMegahertz(id.earfcn), id.pci.known(),
                lteIds(id.ci.known()) + listOf(
                    "PCI" to id.pci.known()?.toString(), "TAC" to id.tac.known()?.toString()),
                if (Build.VERSION.SDK_INT >= 28) id.bandwidth.known()?.takeIf { it > 0 } else null,
                s.timingAdvance.known()?.let { metres(4, it) }, secondary,
            )
        }
        Build.VERSION.SDK_INT >= 29 && cell is CellInfoNr -> {
            val id = cell.cellIdentity as CellIdentityNr
            val s = cell.cellSignalStrength as CellSignalStrengthNr
            val power = s.dbm.power()
            CellDetail(
                5, power,
                listOf(
                    Gauge("SS-RSRP", power, -120, -60, 20, -95, "dBm"),
                    Gauge("SS-RSRQ", s.ssRsrq.known(), -20, -4, 4, -12, "dB"),
                    Gauge("SS-SINR", s.ssSinr.known(), -10, 30, 10, 10, "dB"),
                ),
                if (Build.VERSION.SDK_INT >= 30) id.bands.firstOrNull() else null,
                id.nrarfcn.known(), Bands.nrMegahertz(id.nrarfcn), id.pci.known(),
                // How the number splits into site and sector differs per operator.
                listOf("PCI" to id.pci.known()?.toString(), "TAC" to id.tac.known()?.toString(),
                    "Cell" to id.nci.takeIf { it != CellInfo.UNAVAILABLE_LONG }?.toString()),
                metres = if (Build.VERSION.SDK_INT >= 34)
                    s.timingAdvanceMicros.known()?.let { metres(5, it) } else null,
                alsoInUse = secondary,
            )
        }
        cell is CellInfoWcdma -> {
            val id = cell.cellIdentity
            val s = cell.cellSignalStrength
            val cid = id.cid.known()
            val power = s.dbm.power()
            CellDetail(
                3, power,
                listOf(
                    Gauge("RSCP", power, -120, -60, 20, -95, "dBm"),
                    Gauge("Ec/No", if (Build.VERSION.SDK_INT >= 30) s.ecNo.known() else null,
                        -24, 0, 6, -10, "dB"),
                ),
                Bands.fromUarfcn(id.uarfcn), id.uarfcn.known(), Bands.wcdmaMegahertz(id.uarfcn),
                id.psc.known(),
                listOf("RNC" to cid?.let { (it shr 16).toString() },
                    "Cell" to cid?.let { (it and 0xFFFF).toString() },
                    "PSC" to id.psc.known()?.toString(), "LAC" to id.lac.known()?.toString()),
                alsoInUse = secondary,
            )
        }
        cell is CellInfoGsm -> {
            val id = cell.cellIdentity
            val s = cell.cellSignalStrength
            val power = s.dbm.power()
            val country = if (Build.VERSION.SDK_INT >= 28) id.mccString else null
            CellDetail(
                2, power, listOf(Gauge("RSSI", power, -110, -50, 20, -85, "dBm")),
                Bands.fromArfcn(id.arfcn, country), id.arfcn.known(),
                Bands.gsmMegahertz(id.arfcn, country), id.bsic.known(),
                listOf("Cell" to id.cid.known()?.toString(), "BSIC" to id.bsic.known()?.toString(),
                    "LAC" to id.lac.known()?.toString()),
                metres = s.timingAdvance.known()?.let { metres(2, it) },
                alsoInUse = secondary,
            )
        }
        else -> null
    }
}

/** A 4G cell number is the site's number followed by 8 bits for the sector. */
fun lteIds(ci: Int?): List<Pair<String, String?>> = listOf(
    "eNodeB" to ci?.let { (it shr 8).toString() }, "Sector" to ci?.let { (it and 0xFF).toString() })

/**
 * Upper estimate of the distance to the tower. The network measures how long the signal travels
 * and reports it in steps: 550 m on 2G, 78 m on 4G. 5G reports the round trip in microseconds.
 */
fun metres(generation: Int, timingAdvance: Int): Int? = when {
    timingAdvance < 0 -> null
    generation == 2 -> (timingAdvance + 1) * 550
    generation == 4 -> ((timingAdvance + 1) * 78.12f).roundToInt()
    generation == 5 -> ((timingAdvance + 1) * 149.9f).roundToInt()
    else -> null
}

fun distance(metres: Int): String =
    if (metres < 1000) "${(metres / 10f).roundToInt() * 10} m"
    else "${(metres / 100f).roundToInt() / 10f} km"

/** Android uses the largest int to say "not available". */
private fun Int.known(): Int? = takeIf { it != Int.MAX_VALUE }

private fun Int.power(): Int? = takeIf { it in -160..-1 }
