package com.example.netcellanalyzer

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager

/** Keeps a route recording while the screen is off. Its notification shows for as long as it runs. */
class SurveyService : Service(), LocationListener {
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val locations by lazy { getSystemService(LocationManager::class.java) }
    private var awake: PowerManager.WakeLock? = null
    private val alarm = Alarm()

    override fun onBind(intent: Intent?) = null

    @SuppressLint("MissingPermission", "WakelockTimeout") // released in onDestroy
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            Recorder.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        notifications.createNotificationChannel(NotificationChannel(
            RECORDING, "Recording", NotificationManager.IMPORTANCE_LOW))
        notifications.createNotificationChannel(NotificationChannel(
            WEAK, "Weak signal alarm", NotificationManager.IMPORTANCE_HIGH))
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, status("Finding your position"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(1, status("Finding your position"))
            val provider = listOf(LocationManager.GPS_PROVIDER, "fused", LocationManager.NETWORK_PROVIDER)
                .firstOrNull { it in locations.allProviders }
            if (provider == null) Recorder.stop()
            else locations.requestLocationUpdates(provider, 2_000, 0f, this, Looper.getMainLooper())
        } catch (e: RuntimeException) { // Android refused the start, or permission is gone
            Recorder.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        if (awake == null) awake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NetCellAnalyzer:survey").apply { acquire() }
        return START_NOT_STICKY
    }

    override fun onLocationChanged(location: Location) {
        // A position that may be 50 m off would draw the route through the wrong street.
        val usable = location.hasAccuracy() && location.accuracy <= 50
        Recorder.searching = !usable
        if (!usable) return
        Recorder.measure(location.longitude, location.latitude, location.accuracy) { point ->
            notifications.notify(1, status(point.dbm?.let { "${number(it)} dBm, ${quality(it)}" }
                ?: "No signal here"))
            if (Recorder.alarmOn && alarm.check(point.dbm, Recorder.alarmLimit)) notifications.notify(2,
                base(WEAK).setContentTitle(point.dbm?.let { "Weak signal, ${number(it)} dBm" }
                    ?: "No signal").setAutoCancel(true).build())
        }
    }

    override fun onProviderDisabled(provider: String) {
        Recorder.searching = true
    }

    override fun onProviderEnabled(provider: String) = Unit

    @Deprecated("Android 9 and older still call this")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private fun base(channel: String) = Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_survey)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))

    private fun status(text: String): Notification = base(RECORDING)
        .setContentTitle("Recording signal and location").setContentText(text)
        .setOngoing(true).setOnlyAlertOnce(true)
        .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_survey),
            "Stop", PendingIntent.getService(this, 1, Intent(this, SurveyService::class.java)
                .setAction(STOP), PendingIntent.FLAG_IMMUTABLE)).build())
        .build()

    override fun onDestroy() {
        locations.removeUpdates(this)
        awake?.release()
        super.onDestroy()
    }

    private companion object {
        const val STOP = "stop"
        const val RECORDING = "recording"
        const val WEAK = "weak"
    }
}
