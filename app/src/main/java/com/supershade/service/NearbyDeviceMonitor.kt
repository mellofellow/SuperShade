package com.supershade.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Turns private mode on while any watched Bluetooth address is reachable. No pairing needed. */
@SuppressLint("MissingPermission")
object NearbyDeviceMonitor {
    private const val ACTION = "com.supershade.WATCH_DEVICES"
    private const val TAG = "NearbyMonitor"
    private const val MISSES_BEFORE_AWAY = 4
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val answered = ConcurrentHashMap.newKeySet<String>()
    private var job: Job? = null
    private var onChange: ((Boolean) -> Unit)? = null
    private var near = false
    private var registered = false

    fun start(context: Context, listener: (Boolean) -> Unit) {
        onChange = listener
        if (registered) return
        registered = true
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("nearby_devices", Context.MODE_PRIVATE)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == ACTION) {
                    val macs = intent.getStringExtra("macs").orEmpty().uppercase()
                    prefs.edit().putString("macs", macs).apply()
                    watch(app, macs)
                } else {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    device?.address?.let { answered.add(it) }
                }
            }
        }
        // Only the adb shell (which holds DUMP) can change the watched addresses
        app.registerReceiver(receiver, IntentFilter(ACTION), android.Manifest.permission.DUMP, null, Context.RECEIVER_EXPORTED)
        app.registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED), Context.RECEIVER_EXPORTED)
        watch(app, prefs.getString("macs", "").orEmpty())
    }

    private fun setNear(value: Boolean) {
        if (value == near) return
        near = value
        Log.i(TAG, "near=$value")
        onChange?.invoke(value)
    }

    private fun watch(context: Context, list: String) {
        job?.cancel()
        val macs = list.split(",").map { it.trim() }.filter { android.bluetooth.BluetoothAdapter.checkBluetoothAddress(it) }
        Log.i(TAG, "watching ${macs.size} device(s)")
        if (macs.isEmpty()) {
            setNear(false)
            return
        }
        job = scope.launch {
            var misses = 0
            while (true) {
                answered.clear()
                val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                if (adapter?.isEnabled == true) {
                    try {
                        macs.forEach {
                            adapter.getRemoteDevice(it).fetchUuidsWithSdp()
                            delay(6_000L)
                        }
                    } catch (e: SecurityException) {
                        Log.e(TAG, "no Bluetooth permission", e)
                    }
                }
                delay(6_000L)
                val found = macs.count { it in answered }
                Log.i(TAG, "check: $found of ${macs.size} answered")
                if (found > 0) {
                    misses = 0
                    setNear(true)
                } else if (++misses >= MISSES_BEFORE_AWAY) {
                    setNear(false)
                }
                delay(20_000L)
            }
        }
    }
}
