package com.example.netcellanalyzer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val model: RadioModel by viewModels()
    private var refused = false
    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refused = true
            model.poll()
        }

    private val notification =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Recording works without it. Only the notification and the alarm stay hidden.
            Recorder.start(model.simId)
        }
    private val picture = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it != null) Recorder.usePlan(it)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Recorder.prepare(application)
        // The radio is a light object, so the system icons stay dark in dark mode too.
        val bars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent { App(model, ::record, ::choosePlan, ::fix) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    model.poll()
                    delay(3_000)
                }
            }
        }
        if (state == null) {
            model.poll()
            if (model.problem == Problem.PERMISSION) ask()
        }
    }

    private fun record() {
        when {
            Recorder.recording -> Recorder.stop()
            Recorder.kind == Kind.ROUTE && Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED ->
                notification.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> Recorder.start(model.simId)
        }
    }

    private fun choosePlan() = picture.launch(
        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    private fun fix(problem: Problem) {
        when (problem) {
            Problem.PERMISSION ->
                // After two refusals Android stops showing its dialog, so open the app's settings.
                if (refused && !shouldShowRequestPermissionRationale(
                        Manifest.permission.ACCESS_FINE_LOCATION)
                ) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)))
                else ask()
            Problem.LOCATION_OFF -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            Problem.NO_SIGNAL -> Unit
        }
    }

    private fun ask() = permission.launch(arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
}
