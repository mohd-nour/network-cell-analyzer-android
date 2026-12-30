package com.example.netcellanalyzer

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider

/**
 * The virtual phone reports only a few values and has no neighbours. This page shows the full
 * layout with made-up numbers: 4G with a 5G cell alongside on SIM 1, and 5G on SIM 2.
 * Pass "--es case 3g" for a 3G cell on one SIM, or "--es case radio" for the Radio page.
 */
class SampleActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        if (intent.getStringExtra("case") == "radio") return radio()
        val sims = if (intent.getStringExtra("case") == "3g") listOf(old) else listOf(first, second)
        setContent {
            var sim by remember { mutableIntStateOf(sims[0].id) }
            Frame(Page.CELLS, {}) { CellsScreen(sims, sim, null, { sim = it }, {}) }
        }
    }

    /** The Radio page with saved history and a made-up live reading, since the virtual phone has no SNR. */
    private fun radio() {
        val model = ViewModelProvider(this)[RadioModel::class.java]
        fun set(name: String, type: Class<*>, value: Any) = RadioModel::class.java
            .getDeclaredMethod(name, type).apply { isAccessible = true }.invoke(model, value)
        set("setLive", Reading::class.java,
            Reading("Operator A", -76, 8, "LTE", 3, 47108L, formatTime(System.currentTimeMillis())))
        set("setSims", List::class.java, listOf(first))
        set("setSimId", Integer::class.java, 1)
        setContent { Frame(Page.RADIO, {}) { RadioScreen(model) {} } }
    }

    private fun neighbour(generation: Int, code: Int, band: Int, power: Int, inUse: Boolean = false) =
        CellDetail(generation, power, emptyList(), band, null, null, code, emptyList(), alsoInUse = inUse)

    private val first = Sim(1, "Operator A", CellDetail(4, -84, listOf(
        Gauge("RSRP", -84, -120, -60, 20, -95, "dBm"), Gauge("RSRQ", -9, -20, -4, 4, -12, "dB"),
        Gauge("RSSI", -55, -100, -40, 20, -75, "dBm"), Gauge("SNR", 14, -10, 30, 10, 10, "dB"),
        Gauge("CQI", 11, 0, 15, 5, 9, "")), 3, 1300, Bands.lteMegahertz(1300), 214,
        lteIds(47108) + listOf("PCI" to "214", "TAC" to "4102"), 20_000, metres(4, 7)),
        listOf(neighbour(4, 87, 3, -88), neighbour(5, 501, 78, -91, true), neighbour(4, 215, 3, -93),
            neighbour(4, 31, 1, -97), neighbour(4, 402, 20, -101), neighbour(4, 133, 7, -113)))

    private val second = Sim(2, "Operator B", CellDetail(5, -97, listOf(
        Gauge("SS-RSRP", -97, -120, -60, 20, -95, "dBm"), Gauge("SS-RSRQ", -11, -20, -4, 4, -12, "dB"),
        Gauge("SS-SINR", 8, -10, 30, 10, 10, "dB")), 78, 636666, Bands.nrMegahertz(636666), 77,
        listOf("PCI" to "77", "TAC" to "9011", "Cell" to "68719476735")),
        listOf(neighbour(5, 78, 78, -99)))

    private val old = Sim(1, "Operator A", CellDetail(3, -101, listOf(
        Gauge("RSCP", -101, -120, -60, 20, -95, "dBm"), Gauge("Ec/No", null, -24, 0, 6, -10, "dB")),
        8, 3012, Bands.wcdmaMegahertz(3012), 311, listOf("RNC" to "12", "Cell" to "40211", "PSC" to "311", "LAC" to "701")),
        emptyList())
}
