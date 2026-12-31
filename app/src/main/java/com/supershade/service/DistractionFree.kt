package com.supershade.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.*
import android.util.Log
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/** Decides when distraction-free mode is on: taps, drives in the Mazda, and nearby devices. */
@SuppressLint("MissingPermission", "StaticFieldLeak")
object DistractionFree {
    private const val TAG = "DistractionFree"
    private const val CONFIG = "com.supershade.WATCH_DEVICES"
    private const val ANSWER = "com.supershade.DF_ANSWER"
    private const val CHANNEL = "distraction_free"
    private const val NOTE_ID = 4711
    private const val CAR = "Mazda"
    private const val SHORT_MS = 120_000L
    private const val LONG_MS = 1_800_000L

    private enum class Ask { DRIVE, NO_DEVICES, DRIVE_END, TURNED_OFF }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val answered = ConcurrentHashMap.newKeySet<String>()
    private lateinit var app: Context
    private lateinit var service: Context   // needed to draw over other apps
    private var dialog: android.view.View? = null
    private lateinit var prefs: SharedPreferences
    private var apply: (Boolean) -> Unit = {}
    private var poll: Job? = null
    private var timeout: Job? = null
    private var driveEnd: Job? = null
    private var pending: Ask? = null
    private var started = false
    private var active = false
    val isActive: Boolean get() = active
    private var driving = false
    private var watching = false   // looking for devices after turning itself off
    private var quiet = false      // user said no; wait until devices leave and return
    private var tapCheck = false
    private var misses = 0

    fun start(context: Context, listener: (Boolean) -> Unit) {
        apply = listener
        if (started) return
        started = true
        app = context.applicationContext
        service = context
        prefs = app.getSharedPreferences("nearby_devices", Context.MODE_PRIVATE)
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Distraction-free", NotificationManager.IMPORTANCE_HIGH).apply { setBypassDnd(true) }
        )
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                @Suppress("DEPRECATION")
                val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                when (intent.action) {
                    CONFIG -> {
                        intent.getStringExtra("macs")?.let { prefs.edit().putString("macs", it.uppercase()).apply() }
                        when (intent.getStringExtra("car")) {   // test without the car
                            "on" -> driveStarted()
                            "off" -> driveStopped()
                            else -> restart()
                        }
                    }
                    ANSWER -> if (intent.getStringExtra("ask") == pending?.name) answer(intent.getBooleanExtra("yes", false))
                    BluetoothDevice.ACTION_ACL_CONNECTED -> {
                        device?.address?.let { answered.add(it) }
                        if (device?.name == CAR) { SpeedDrive.pause(); driveStarted() }
                    }
                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> if (device?.name == CAR) { driveStopped(); SpeedDrive.resume() }
                }
            }
        }
        app.registerReceiver(receiver, IntentFilter(CONFIG), android.Manifest.permission.DUMP, null, Context.RECEIVER_EXPORTED)
        app.registerReceiver(receiver, IntentFilter(ANSWER), Context.RECEIVER_NOT_EXPORTED)
        app.registerReceiver(receiver, IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }, Context.RECEIVER_EXPORTED)

        if (prefs.getBoolean("active", false)) turn(true)
        val carConnected = try {
            adapter()?.bondedDevices?.any {
                it.name == CAR && it.javaClass.getMethod("isConnected").invoke(it) == true
            } == true
        } catch (_: Exception) { false }
        SpeedDrive.start(app, ::driveStarted, ::driveStopped)
        if (carConnected) { SpeedDrive.pause(); driveStarted() } else restart()
    }

    fun userTap() {
        if (!started) return
        dismiss()
        if (active) {
            turn(false)
            watching = false
            quiet = true
        } else {
            turn(true)
            quiet = false
            tapCheck = true
        }
        restart()
    }

    /** Something else (the DND tile) ended the mode. */
    fun forcedOff() {
        if (!started || !active) return
        active = false
        quiet = true
        prefs.edit().putBoolean("active", false).apply()
        dismiss()
    }

    private fun adapter(): BluetoothAdapter? = app.getSystemService(BluetoothManager::class.java)?.adapter

    private fun turn(on: Boolean) {
        Log.i(TAG, "mode=$on")
        active = on
        if (on) { misses = 0; watching = false }
        prefs.edit().putBoolean("active", on).apply()
        apply(on)
    }

    private fun driveStarted() {
        driveEnd?.cancel()
        if (!driving) { Log.i(TAG, "drive started"); driving = true; quiet = false }
        restart()
    }

    private fun driveStopped() {
        if (!driving) return
        driveEnd?.cancel()
        driveEnd = scope.launch {
            delay(300_000L)   // short stops still count as the same drive
            Log.i(TAG, "drive ended")
            driving = false
            quiet = false
            if (active) ask(Ask.DRIVE_END, "Stay distraction-free?")
        }
    }

    private fun restart() {
        poll?.cancel()
        poll = scope.launch {
            while (active || driving || watching) {
                val found = check() ?: break
                handle(found)
                delay(if (active || driving) SHORT_MS else LONG_MS)
            }
        }
    }

    /** True if any watched device answers, null if none are configured. */
    private suspend fun check(): Boolean? {
        val macs = prefs.getString("macs", "").orEmpty().split(",").map { it.trim() }
            .filter { BluetoothAdapter.checkBluetoothAddress(it) }
        if (macs.isEmpty()) return null
        answered.clear()
        val bt = adapter()
        if (bt?.isEnabled == true) {
            macs.forEach {
                try { bt.getRemoteDevice(it).fetchUuidsWithSdp() } catch (e: SecurityException) { Log.e(TAG, "no permission", e) }
                delay(6_000L)
            }
        }
        delay(6_000L)
        val count = macs.count { it in answered }
        Log.i(TAG, "check: $count of ${macs.size} answered")
        return count > 0
    }

    private fun handle(found: Boolean) {
        misses = if (found) 0 else misses + 1
        if (misses >= 2) quiet = false
        if (tapCheck) {
            tapCheck = false
            if (!found) ask(Ask.NO_DEVICES, "No devices. Turn on?")
        } else if (active) {
            if (misses >= 5 && pending == null) {
                turn(false)
                watching = true
                ask(Ask.TURNED_OFF, "Distraction-free turned off")
            }
        } else if (found && !quiet && pending == null && (driving || watching)) {
            ask(Ask.DRIVE, "Turn on distraction-free?")
        }
    }

    private fun ask(type: Ask, title: String) {
        dismiss()
        pending = type
        fun action(label: String, yes: Boolean): Notification.Action {
            val intent = Intent(ANSWER).setPackage(app.packageName).putExtra("ask", type.name).putExtra("yes", yes)
            val pi = PendingIntent.getBroadcast(app, if (yes) 1 else 2, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            return Notification.Action.Builder(null, label, pi).build()
        }
        val labels = if (type == Ask.TURNED_OFF) "Turn back on" to "Leave off" else "Yes" to "No"
        app.getSystemService(NotificationManager::class.java).notify(
            NOTE_ID,
            Notification.Builder(app, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .addAction(action(labels.first, true))
                .addAction(action(labels.second, false))
                .build()
        )
        showDialog(title, labels.first, labels.second)
        if (type != Ask.TURNED_OFF) timeout = scope.launch {
            delay(60_000L)
            answer(type != Ask.DRIVE_END)   // no reply: stay private, except after a drive
        }
    }

    private fun showDialog(title: String, yesLabel: String, noLabel: String) {
        val dp = service.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        fun rounded(color: Int) = android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = 24 * dp
        }
        fun button(label: String, color: Int, yes: Boolean) = android.widget.Button(service).apply {
            text = label
            textSize = 20f
            isAllCaps = false
            setTextColor(android.graphics.Color.WHITE)
            background = rounded(color)
            layoutParams = android.widget.LinearLayout.LayoutParams(-1, px(72)).apply { topMargin = px(12) }
            setOnClickListener { answer(yes) }
        }
        val card = android.widget.LinearLayout(service).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            background = rounded(0xFF1E1E24.toInt())
            setPadding(px(24), px(24), px(24), px(24))
            addView(android.widget.TextView(service).apply {
                text = title
                textSize = 22f
                setTextColor(android.graphics.Color.WHITE)
                gravity = android.view.Gravity.CENTER
            })
            addView(button(yesLabel, 0xFF3D6BE5.toInt(), true))
            addView(button(noLabel, 0xFF44444C.toInt(), false))
        }
        val params = android.view.WindowManager.LayoutParams(
            minOf(px(340), service.resources.displayMetrics.widthPixels - px(32)),
            android.view.WindowManager.LayoutParams.WRAP_CONTENT,
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply { dimAmount = 0.5f }
        try {
            service.getSystemService(android.view.WindowManager::class.java).addView(card, params)
            dialog = card
        } catch (e: Exception) {
            Log.e(TAG, "could not show dialog", e)
        }
    }

    private fun dismiss() {
        timeout?.cancel()
        timeout = null
        pending = null
        dialog?.let {
            try { service.getSystemService(android.view.WindowManager::class.java).removeView(it) } catch (_: Exception) {}
        }
        dialog = null
        app.getSystemService(NotificationManager::class.java).cancel(NOTE_ID)
    }

    private fun answer(yes: Boolean) {
        val type = pending ?: return
        dismiss()
        when (type) {
            Ask.DRIVE -> if (yes) turn(true) else quiet = true
            Ask.NO_DEVICES, Ask.DRIVE_END -> if (!yes) { turn(false); quiet = true }
            Ask.TURNED_OFF -> if (yes) turn(true) else { watching = false; quiet = true }
        }
        restart()
    }
}
