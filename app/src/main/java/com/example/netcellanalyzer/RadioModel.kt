package com.example.netcellanalyzer

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Problem { PERMISSION, LOCATION_OFF, NO_SIGNAL }

class RadioModel(app: Application) : AndroidViewModel(app) {
    var live by mutableStateOf<Reading?>(null)
        private set
    var problem by mutableStateOf<Problem?>(null)
        private set
    var history by mutableStateOf<History?>(null)
        private set
    /** One entry per active SIM. */
    var sims by mutableStateOf<List<Sim>>(emptyList())
        private set
    /** The SIM the whole app shows and records. Null until the phone names one. */
    var simId by mutableStateOf<Int?>(null)
        private set
    var mode by mutableStateOf(Mode.SIGNAL)
    var span by mutableStateOf(Span.DAY)
        private set

    private val database = DatabaseHelper.get(app)
    private val telephony = app.getSystemService(TelephonyManager::class.java)
    private val subscriptions = app.getSystemService(SubscriptionManager::class.java)
    private val location = app.getSystemService(LocationManager::class.java)
    private var savedAt = 0L
    private var loading: Job? = null

    init {
        load()
    }

    fun choose(span: Span) {
        if (span == this.span) return
        this.span = span
        load()
    }

    fun chooseSim(id: Int) {
        if (id == simId) return
        simId = id
        live = null
        savedAt = 0
        poll()
    }

    /** The active SIMs. Asking by slot needs no extra permission, unlike asking for a list. */
    private fun activeSims(): List<Int> {
        val main = SubscriptionManager.getDefaultSubscriptionId()
        if (Build.VERSION.SDK_INT < 29) return listOf(main)
        @Suppress("DEPRECATION") val slots = telephony.phoneCount
        return (0 until slots)
            .mapNotNull { subscriptions.getSubscriptionIds(it)?.firstOrNull() }
            .filter { SubscriptionManager.isValidSubscriptionId(it) }
            .distinct().ifEmpty { listOf(main) }
    }

    /** Asks the phone for its current cell. The needles move on every call. */
    fun poll() {
        val app = getApplication<Application>()
        if (app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return fail(Problem.PERMISSION)
        val locationOn = if (Build.VERSION.SDK_INT >= 28) location.isLocationEnabled
        else location.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            location.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        if (!locationOn) return fail(Problem.LOCATION_OFF)
        val ids = activeSims()
        if (simId !in ids) simId = SubscriptionManager.getDefaultSubscriptionId()
            .takeIf { it in ids } ?: ids.first()
        sims = sims.filter { it.id in ids }
        for (id in ids) ask(id, ids)
    }

    private fun ask(id: Int, order: List<Int>) {
        val app = getApplication<Application>()
        val phone = telephony.createForSubscriptionId(id) ?: telephony
        try {
            phone.readCells(app) { show(id, order, phone, it) }
        } catch (e: SecurityException) {
            if (id == simId) fail(Problem.PERMISSION)
        }
    }

    private fun fail(problem: Problem) {
        live = null
        if (problem != Problem.NO_SIGNAL) sims = emptyList()
        this.problem = problem
    }

    private fun show(id: Int, order: List<Int>, phone: TelephonyManager, cells: List<CellInfo>) {
        val now = System.currentTimeMillis()
        val operator = phone.operatorName()
        val serving = servingCell(cells, phone.networkOperator)
        sims = (sims.filter { it.id != id } + simOf(id, operator, serving, cells))
            .sortedBy { order.indexOf(it.id) }
        if (id != simId) return
        val reading = serving?.let { CellReader.read(it, operator, formatTime(now)) }
            ?: return fail(Problem.NO_SIGNAL)
        live = reading
        problem = null
        if (now - savedAt < SAVE_EVERY) return
        savedAt = now
        load(reading)
    }

    private fun load(save: Reading? = null) {
        val previous = loading
        loading = viewModelScope.launch {
            // Never drop a reading, even if a newer load replaces this one.
            if (save != null) withContext(NonCancellable + Dispatchers.IO) { database.logData(save) }
            val end = System.currentTimeMillis()
            val start = end - span.millis
            history = withContext(Dispatchers.IO) {
                History(database.getReadingsSince(formatTime(start)), start, end)
            }
        }
        if (save == null) previous?.cancel()
    }

    private companion object {
        const val SAVE_EVERY = 20_000L
    }
}
