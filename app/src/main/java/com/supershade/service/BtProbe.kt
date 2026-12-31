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

/** Temporary test: can this phone reach an unpaired device by its address? Remove afterwards. */
@SuppressLint("MissingPermission")
object BtProbe {
    private const val ACTION = "com.supershade.BT_PROBE"
    private const val TAG = "BtProbe"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var target = ""
    @Volatile private var answered = false
    private var registered = false

    fun register(context: Context) {
        if (registered) return
        registered = true
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == ACTION) {
                    start(app, intent.getStringExtra("mac")?.uppercase() ?: return)
                } else {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                    if (device?.address == target) {
                        answered = true
                        Log.i(TAG, "link up")
                    }
                }
            }
        }
        // Only the adb shell (which holds DUMP) can start a test
        app.registerReceiver(receiver, IntentFilter(ACTION), android.Manifest.permission.DUMP, null, Context.RECEIVER_EXPORTED)
        app.registerReceiver(receiver, IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED), Context.RECEIVER_EXPORTED)
    }

    private fun start(context: Context, mac: String) {
        job?.cancel()
        target = mac
        job = scope.launch {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return@launch
            repeat(20) { i ->
                answered = false
                try {
                    val started = adapter.getRemoteDevice(mac).fetchUuidsWithSdp()
                    delay(12_000L)
                    Log.i(TAG, "check ${i + 1}: started=$started answered=$answered")
                } catch (e: IllegalArgumentException) {
                    Log.e(TAG, "bad address", e)
                    return@launch
                } catch (e: SecurityException) {
                    Log.e(TAG, "no Bluetooth permission", e)
                    return@launch
                }
                delay(18_000L)
            }
        }
    }
}
