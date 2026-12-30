package com.example.netcellanalyzer

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The survey being recorded, or the last one. It lives as long as the app's process, because a route
 * keeps recording while the screen is closed. Use it from the main thread.
 */
@SuppressLint("StaticFieldLeak") // holds the application, which never goes away
object Recorder {
    var kind by mutableStateOf(Kind.ROUTE)
        private set
    var session by mutableStateOf<Session?>(null)
        private set
    var recording by mutableStateOf(false)
        private set
    /** True while a route has no usable position yet, or has lost it. */
    var searching by mutableStateOf(false)
    /** File name of the floor plan the next survey will use. */
    var plan by mutableStateOf<String?>(null)
        private set
    var alarmOn by mutableStateOf(false)
        private set
    var alarmLimit by mutableIntStateOf(-110)
        private set
    val points = mutableStateListOf<SurveyPoint>()

    private lateinit var app: Application
    private lateinit var store: SurveyStore
    @OptIn(ExperimentalCoroutinesApi::class)
    private val disk = Dispatchers.IO.limitedParallelism(1) // keeps writes in order
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settings get() = app.getSharedPreferences("survey", Context.MODE_PRIVATE)
    private var phone: TelephonyManager? = null
    private var pressedAt = 0L
    private var jumps = 0

    fun prepare(application: Application) {
        if (::app.isInitialized) return
        app = application
        store = SurveyStore(app)
        alarmOn = settings.getBoolean("alarm", false)
        alarmLimit = settings.getInt("limit", -110)
        plan = settings.getString("plan", null)?.takeIf { planFile(it).exists() }
        scope.launch {
            withContext(disk) { store.finishInterrupted() }
            show(kind)
        }
    }

    fun planFile(name: String) = File(File(app.filesDir, "plans"), name)

    /** Shows the last survey of this kind. */
    fun choose(next: Kind) {
        if (recording || next == kind) return
        kind = next
        scope.launch { show(next) }
    }

    /** Puts a survey from the log on the map. */
    fun open(old: Session) {
        if (recording) return
        kind = old.kind
        if (old.kind == Kind.PLAN && old.plan != null && planFile(old.plan).exists()) {
            plan = old.plan
            settings.edit().putString("plan", plan).apply()
        }
        scope.launch {
            val saved = withContext(disk) { store.points(old.id) }
            if (recording) return@launch
            session = old
            points.clear()
            points.addAll(saved)
        }
    }

    /** A deleted survey may still be on the map, and its floor plan may no longer be needed. */
    fun forget(old: Session) {
        scope.launch {
            if (old.plan != null && old.plan != plan) withContext(disk) {
                if (!store.planInUse(old.plan)) planFile(old.plan).delete()
            }
            if (session?.id == old.id) show(kind)
        }
    }

    private suspend fun show(wanted: Kind) {
        val (last, saved) = withContext(disk) {
            val last = store.latest(wanted)
            last to last?.let { store.points(it.id) }.orEmpty()
        }
        if (recording || kind != wanted) return
        // A new floor plan has been chosen, so readings from another one do not belong on it.
        val fits = wanted == Kind.ROUTE || last?.plan == plan
        session = last.takeIf { fits }
        points.clear()
        if (fits) points.addAll(saved)
    }

    fun start(simId: Int?) {
        if (recording || (kind == Kind.PLAN && plan == null)) return
        recording = true
        pressedAt = SystemClock.elapsedRealtime()
        searching = kind == Kind.ROUTE
        points.clear()
        session = null
        val main = app.getSystemService(TelephonyManager::class.java)
        phone = simId?.let { main.createForSubscriptionId(it) } ?: main
        scope.launch {
            session = withContext(disk) { store.create(kind, plan.takeIf { kind == Kind.PLAN }) }
            if (kind == Kind.ROUTE) app.startForegroundService(Intent(app, SurveyService::class.java))
        }
    }

    fun stop() {
        // A double tap would stop the service before Android has finished starting it.
        if (!recording || SystemClock.elapsedRealtime() - pressedAt < 1_000) return
        recording = false
        searching = false
        app.stopService(Intent(app, SurveyService::class.java))
        val done = session ?: return
        val now = System.currentTimeMillis()
        session = done.copy(ended = now)
        scope.launch(disk) { store.finish(done.id, now) }
    }

    /** Reads the cell and saves it at this place. [then] gets the saved point. */
    fun measure(x: Double, y: Double, accuracy: Float?, then: (SurveyPoint) -> Unit = {}) {
        val current = session ?: return
        val phone = phone ?: return
        try {
            phone.readCells(app) { cells ->
                if (!recording || session?.id != current.id) return@readCells
                val cell = servingCell(cells, phone.networkOperator)
                val detail = cell?.let(::detailOf)
                val reading = cell?.let { CellReader.read(it, "", "") }
                val point = SurveyPoint(System.currentTimeMillis(), x, y, accuracy,
                    phone.operatorName(), reading?.dbm, reading?.snr,
                    reading?.let { Reading.generation(it.networkType) } ?: 0, reading?.band,
                    reading?.cellId, detail?.code)
                if (current.kind == Kind.ROUTE) {
                    val last = points.lastOrNull()
                    if (!worthSaving(last, point)) return@readCells
                    // One odd position is skipped. Several in a row mean the earlier one was wrong.
                    if (last != null && impossible(last, point) && ++jumps < 3) return@readCells
                    jumps = 0
                }
                points += point
                scope.launch(disk) { store.add(current.id, point) }
                then(point)
            }
        } catch (e: SecurityException) { // permission was taken away during the recording
            stop()
        }
    }

    fun toggleAlarm() {
        alarmOn = !alarmOn
        settings.edit().putBoolean("alarm", alarmOn).apply()
    }

    /** Steps through -90 to -115 and starts over. */
    fun nextLimit() {
        alarmLimit = if (alarmLimit <= -115) -90 else alarmLimit - 5
        settings.edit().putInt("limit", alarmLimit).apply()
    }

    /** Copies the picture, so the plan still opens if the original is moved or deleted. */
    fun usePlan(picture: Uri) {
        if (recording) return
        scope.launch {
            val name = "${System.currentTimeMillis()}"
            val old = plan
            val copied = withContext(disk) {
                val file = planFile(name)
                try {
                    file.parentFile?.mkdirs()
                    app.contentResolver.openInputStream(picture)?.use { from ->
                        file.outputStream().use { from.copyTo(it) }
                    }
                    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, size)
                    if (size.outWidth <= 0) throw IOException("Not a picture")
                    if (old != null && !store.planInUse(old)) planFile(old).delete()
                    true
                } catch (e: IOException) {
                    Log.w("Recorder", "Could not open the floor plan", e)
                    file.delete()
                    false
                }
            }
            if (!copied) return@launch
            plan = name
            settings.edit().putString("plan", name).apply()
            show(Kind.PLAN)
        }
    }
}
