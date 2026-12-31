package com.supershade.service

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.*

/** Detects driving by speed, for cars other than the Mazda. GPS runs only after real movement. */
@SuppressLint("MissingPermission", "StaticFieldLeak")
object SpeedDrive {
    private const val TAG = "SpeedDrive"
    private const val DRIVE_SPEED = 20f / 3.6f   // 20 km/h in metres per second

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var app: Context
    private var onStart: () -> Unit = {}
    private var onStop: () -> Unit = {}
    private var watchdog: Job? = null
    private var listening = false
    private var paused = false
    private var driving = false
    private var fastSince = 0L
    private var lastFast = 0L

    private val motion = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent?) = listen()
    }

    private val location = LocationListener { fix: Location ->
        val now = SystemClock.elapsedRealtime()
        val speed = if (fix.hasSpeed()) fix.speed else 0f
        Log.i(TAG, "speed=${(speed * 3.6f).toInt()} km/h")
        if (speed >= DRIVE_SPEED) {
            if (fastSince == 0L) fastSince = now
            lastFast = now
            if (!driving && now - fastSince >= 50_000L) {
                driving = true
                onStart()
            }
        } else {
            fastSince = 0L
        }
    }

    fun start(context: Context, started: () -> Unit, stopped: () -> Unit) {
        app = context.applicationContext
        onStart = started
        onStop = stopped
        waitForMotion()
    }

    /** The Mazda is connected, so speed checks aren't needed. */
    fun pause() {
        paused = true
        driving = false
        stopListening()
        sensors().let { s -> s.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let { s.cancelTriggerSensor(motion, it) } }
    }

    fun resume() {
        if (!paused) return
        paused = false
        waitForMotion()
    }

    private fun sensors() = app.getSystemService(SensorManager::class.java)

    private fun waitForMotion() {
        val sensor = sensors().getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)
        if (sensor == null) listen() else sensors().requestTriggerSensor(motion, sensor)
    }

    private fun listen() {
        if (listening || paused) return
        try {
            app.getSystemService(LocationManager::class.java)
                .requestLocationUpdates(LocationManager.GPS_PROVIDER, 10_000L, 0f, location, Looper.getMainLooper())
        } catch (e: Exception) {
            Log.e(TAG, "location unavailable (is permission granted?)", e)
            return
        }
        listening = true
        Log.i(TAG, "movement: checking speed")
        fastSince = 0L
        lastFast = SystemClock.elapsedRealtime()
        watchdog = scope.launch {
            while (true) {
                delay(30_000L)
                val slow = SystemClock.elapsedRealtime() - lastFast
                if (driving && slow > 60_000L) {
                    driving = false
                    onStop()   // the usual 5-minute wait starts here
                }
                // No driving speed for 6 minutes: turn GPS off until the phone moves again
                if (!driving && slow > 360_000L) {
                    stopListening()
                    waitForMotion()
                }
            }
        }
    }

    private fun stopListening() {
        if (!listening) return
        listening = false
        app.getSystemService(LocationManager::class.java).removeUpdates(location)
        watchdog?.cancel()
    }
}
