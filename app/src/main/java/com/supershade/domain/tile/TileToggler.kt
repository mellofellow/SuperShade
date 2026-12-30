package com.supershade.domain.tile

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.provider.Settings
import com.supershade.service.NotificationCollector
import com.supershade.settings.ShadeSettings
import com.supershade.shizuku.StatusBarGovernor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import android.net.wifi.WifiManager

class TileToggler(
    private val context: Context,
    private val governor: StatusBarGovernor,
    private val tileRepo: TileRepository? = null,
    private val settings: ShadeSettings? = null,
    private val audioRepo: com.supershade.domain.audio.AudioRepository? = null,
) {
    private val coroutineScope = CoroutineScope(Dispatchers.IO)
    @Volatile private var preferredTorchLevel: Int = 3

    init {
        settings?.let { s ->
            coroutineScope.launch {
                s.torchStrengthLevel.collect { preferredTorchLevel = it }
            }
        }
    }
    suspend fun toggle(tile: TileDefinition) {
        val id = tile.id.lowercase()
        val newState = !tile.isActive

        // Optimistically update visual state immediately so touch feels instant
        tileRepo?.setTileActiveOptimistic(tile.id, newState)

        var skipPostToggleRefresh = false
        try {
            when {
                // Flashlight: direct CameraManager
                id.contains("flashlight") -> toggleFlashlight(newState)

                // Auto-Rotate: direct Settings.System if WRITE_SETTINGS granted, else Shizuku or Settings
                id.contains("rotation") || id.contains("rotationlock") -> {
                    if (governor.canRunPrivileged) {
                        governor.runShell("settings", "put", "system", "accelerometer_rotation", if (newState) "1" else "0")
                    } else if (Settings.System.canWrite(context)) {
                        try {
                            Settings.System.putInt(
                                context.contentResolver,
                                Settings.System.ACCELEROMETER_ROTATION,
                                if (newState) 1 else 0
                            )
                        } catch (_: Exception) {}
                    } else {
                        launchWriteSettingsOrSettings(tile)
                    }
                    tileRepo?.reload()
                }

                // Do Not Disturb: direct NotificationManager or NotificationCollector listener
                id.contains("dnd") || id.contains("donotdisturb") -> {
                    skipPostToggleRefresh = toggleDnd(tile, newState)
                }

                // Sound Mode / Mute: direct AudioRepository ringer cycling (Normal -> Vibrate -> Silent)
                id.contains("mute") || id.contains("sound") -> {
                    if (audioRepo != null) {
                        audioRepo.cycleRingerMode()
                    } else {
                        val am = context.getSystemService(android.media.AudioManager::class.java)
                        val nm = context.getSystemService(android.app.NotificationManager::class.java)
                        val hasDnd = nm?.isNotificationPolicyAccessGranted == true
                        try {
                            when (am.ringerMode) {
                                android.media.AudioManager.RINGER_MODE_NORMAL -> am.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
                                android.media.AudioManager.RINGER_MODE_VIBRATE -> {
                                    if (hasDnd) {
                                        am.ringerMode = android.media.AudioManager.RINGER_MODE_SILENT
                                    } else {
                                        am.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
                                    }
                                }
                                else -> am.ringerMode = android.media.AudioManager.RINGER_MODE_NORMAL
                            }
                        } catch (_: Exception) {
                            openSettings(tile)
                        }
                    }
                    tileRepo?.reload()
                }


                // Master Sync: direct ContentResolver
                id.contains("sync") -> {
                    try {
                        android.content.ContentResolver.setMasterSyncAutomatically(newState)
                    } catch (_: Exception) {
                        openSettings(tile)
                    }
                }

                // Internet / Wi-Fi / Mobile Data: Shizuku privileged or native Floating Internet Panel
                id.contains("wifi") || id.contains("internet") || id.contains("cell") || id.contains("data") -> {
                    if (governor.canRunPrivileged) {
                        if (id.contains("cell") || id.contains("data")) {
                            governor.runShell("svc", "data", if (newState) "enable" else "disable")
                        } else {
                            governor.runShell("svc", "wifi", if (newState) "enable" else "disable")
                        }
                    } else {
                        try {
                            val panelIntent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(panelIntent)
                        } catch (_: Exception) {
                            openSettings(tile)
                        }
                    }
                }

                // Wi-Fi: direct toggle on tap (no Internet popup)
                id == "wifi" || (id.contains("wifi") && !id.contains("hotspot")) -> {
                    val enable = !tile.isActive
                    if (governor.canRunPrivileged) {
                        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                            try {
                                governor.runShell(
                                    "cmd",
                                    "wifi",
                                    "set-wifi-enabled",
                                    if (enable) "enabled" else "disabled"
                                )
                            } catch (_: Exception) {}
                        }
                    } else {
                        try {
                            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                            @Suppress("DEPRECATION")
                            wm?.setWifiEnabled(enable)
                        } catch (_: Exception) {
                            openSettings(tile)
                        }
                    }
                    delay(400L)
                    tileRepo?.refreshActiveStates()
                }

                // NFC: Shizuku privileged or native Floating NFC Panel
                id.contains("nfc") -> {
                    if (governor.canRunPrivileged) {
                        governor.runShell("svc", "nfc", if (newState) "enable" else "disable")
                    } else {
                        try {
                            val panelIntent = Intent(Settings.Panel.ACTION_NFC)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(panelIntent)
                        } catch (_: Exception) {
                            openSettings(tile)
                        }
                    }
                }

                // Volume: native Floating Volume Panel
                id.contains("volume") -> {
                    skipPostToggleRefresh = true
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
                    val musicMuted = (am?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0) == 0
                    val ringerMuted = am?.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL
                    val alreadyMuted = musicMuted && ringerMuted
                    val mutedByShade = tileRepo?.volumeMutedByShade?.value == true

                    if (!alreadyMuted) {
                        try {
                            am?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0)
                            if (am?.ringerMode == android.media.AudioManager.RINGER_MODE_NORMAL) {
                                am.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
                            }
                        } catch (_: Exception) {
                            audioRepo?.muteMediaAndRinger()
                        }                        
                        tileRepo?.setVolumeMutedByShade(true)
                    } else if (!mutedByShade) {
                        tileRepo?.setVolumeMutedByShade(true)
                    } else {
                        // Do not collapse the shade here; ShadeViewModel handles the in-shade restore dialog
                        tileRepo?.setVolumeMutedByShade(true)
                    }
                }

                // Bluetooth: Shizuku privileged (svc bluetooth) or Intent request enable
                id.contains("bt") || id.contains("bluetooth") -> {
                    if (governor.canRunPrivileged) {
                        governor.runShell("svc", "bluetooth", if (newState) "enable" else "disable")
                    } else if (newState) {
                        try {
                            val intent = Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            openSettings(tile)
                        }
                    } else {
                        openSettings(tile)
                    }
                }

                // Airplane Mode: Shizuku privileged or internet connectivity panel
                id.contains("airplane") -> {
                    if (governor.canRunPrivileged) {
                        governor.runShell("cmd", "connectivity", "airplane-mode", if (newState) "enable" else "disable")
                    } else {
                        try {
                            val panelIntent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            context.startActivity(panelIntent)
                        } catch (_: Exception) {
                            openSettings(tile)
                        }
                    }
                }

                // Hotspot / Tethering: Shizuku privileged or native tether settings
                id.contains("hotspot") -> {
                    skipPostToggleRefresh = true
                    if (newState) {
                        openTetherSettings(tile)
                    } else if (governor.canRunPrivileged) {
                        governor.setHotspot(false)
                        val stillOn = tileRepo?.refreshHotspotAndVerifyOff(maxAttempts = 3, delayMs = 500L) == true
                        if (stillOn) {
                            // Never leave the tile stuck optimistically OFF if Moto firmware kept AP up;
                            // reconcile to observed state or let user finish in Tether Settings.
                            tileRepo?.setTileActive(tile.id, true)
                            tileRepo?.updateActiveStatesNow()
                        } else {
                            tileRepo?.setTileActive(tile.id, false)
                            // Hold a brief off-cooldown so draining AP broadcasts/dumpsys reads can't rebound it
                            delay(1500L)
                            tileRepo?.setTileActive(tile.id, false)                            
                        }
                    } else {
                        // Never open TETHER_SETTINGS on tap-off; keep the tile off and let next poll reconcile
                        tileRepo?.setTileActive(tile.id, false)
                    }
                }

                // Dark Mode: Shizuku privileged or display settings
                id.contains("dark") || id.contains("uimodenight") -> {
                    if (governor.canRunPrivileged) {
                        governor.runShell("cmd", "uimode", "night", if (newState) "yes" else "no")
                    } else {
                        openSettings(tile)
                    }
                }

                // Location: Shizuku privileged or location source settings
                id.contains("location") -> {
                    if (governor.canRunPrivileged) {
                        governor.runShell("cmd", "location", "set-location-enabled", if (newState) "true" else "false")
                    } else {
                        openSettings(tile)
                    }
                }

                // Battery Saver: Shizuku privileged or battery settings
                id.contains("battery") || id.contains("batterymode") -> {
                    if (governor.canRunPrivileged) {
                        governor.setBatterySaver(newState)
                        delay(400L)
                        if ((context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode != newState) {
                            governor.runShell("cmd", "power", "set-mode", if (newState) "1" else "0")
                            governor.runShell("settings", "put", "global", "low_power", if (newState) "1" else "0")
                        }
                        delay(600L)
                        tileRepo?.reload()
                    } else {
                        val intent = Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try { context.startActivity(intent) } catch (_: Exception) { openSettings(tile) }
                    }
                }

                // Screen Recorder: try privileged SystemUI tile click, then OEM/record intent, else fallback
                id.contains("record") || id.contains("screenrecord") -> {
                    val component = tile.componentName
                    if (governor.canRunPrivileged && !component.isNullOrBlank()) {
                        try {
                            governor.clickTile(component)
                        } catch (_: Exception) {
                            launchScreenRecorderFallback(tile)
                        }
                    } else {
                        launchScreenRecorderFallback(tile)
                    }
                }
                
                // Wallet: try privileged tile click, then Google Wallet / Quick Access Wallet, else settings
                id.contains("wallet") -> {
                    val component = tile.componentName
                    if (governor.canRunPrivileged && !component.isNullOrBlank()) {
                        try {
                            collapseShade()
                            delay(180L)
                            governor.clickTile(component)
                        } catch (_: Exception) {
                            launchWalletFallback(tile)
                        }
                    } else {
                        launchWalletFallback(tile)
                    }
                }

                // Extra Dim / Reduce Bright Colors
                id.contains("reducebright") || id.contains("extradim") -> {
                    if (governor.canRunPrivileged) {
                        governor.setExtraDim(newState)
                    } else {
                        openSettings(tile)
                    }
                }

                // Eye Comfort Shield / Blue Light Filter
                id.contains("night") || id.contains("bluelight") || id.contains("eyecomfort") -> {
                    if (governor.canRunPrivileged) {
                        val value = if (newState) "1" else "0"
                        governor.putSetting("secure", "night_display_activated", value)
                        governor.putSetting("system", "blue_light_filter", value)
                        val component = tile.componentName
                        if (!component.isNullOrBlank()) {
                            governor.clickTile(component)
                        }
                    } else {
                        openSettings(tile)
                    }
                }

                // Always On Display
                id.contains("aod") || id.contains("alwayson") -> {
                    if (governor.canRunPrivileged) {
                        governor.setAlwaysOnDisplay(newState)
                    } else {
                        val component = tile.componentName ?: tile.id
                        governor.clickTile(component)
                    }
                }

                // Dolby Atmos
                id.contains("dolby") -> {
                    if (governor.canRunPrivileged) {
                        governor.clickTile("com.sec.android.app.soundalive/.DolbyTile")
                    } else {
                        openSettings(tile)
                    }
                }

                // Caffeinate / Screen Timeout cycle (30s -> 2m -> 5m -> 10m -> 30m -> 30s)
                id.contains("caffeinate") || id.contains("caffeine") -> {
                    val currentTimeout = try {
                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 30000)
                    } catch (_: Exception) { 30000 }
                    val nextTimeout = when {
                        currentTimeout < 120_000   -> 120_000    // to 2m
                        currentTimeout < 300_000   -> 300_000    // to 5m
                        currentTimeout < 600_000   -> 600_000    // to 10m
                        currentTimeout < 1_800_000 -> 1_800_000  // to 30m
                        else                       -> 30_000     // wrap to 30s
                    }
                    if (governor.canRunPrivileged) {
                        governor.runShell("settings", "put", "system", "screen_off_timeout", nextTimeout.toString())
                    } else if (Settings.System.canWrite(context)) {
                        try {
                            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, nextTimeout)
                        } catch (_: Exception) {}
                    } else {
                        launchWriteSettingsOrSettings(tile)
                    }
                    tileRepo?.reload()
                }

                tile.capability == TileCapability.FULL_TOGGLE && governor.canRunPrivileged -> {
                    togglePrivileged(tile)
                }

                else -> openSettings(tile)
            }
        } finally {
            if (!skipPostToggleRefresh) {
                // Confirm actual hardware state after driver applies change
                val settleMs = if (id.contains("hotspot") || id.contains("tether")) 1500L else 250L
                delay(settleMs)
                tileRepo?.refreshActiveStates()
            }
        }
    }

    private suspend fun toggleDnd(tile: TileDefinition, newState: Boolean): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager

        if (governor.canRunPrivileged) {
            val overridden = governor.setDndOverride(newState)
            if (!overridden && !newState) {
                try {
                    if (nm?.isNotificationPolicyAccessGranted == true) {
                        nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
                    } else {
                        NotificationCollector.instance?.requestInterruptionFilter(
                            android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                        )
                    }
                } catch (_: Exception) {}
            }
        } else {
            val filter = if (newState) {
                android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            }
            if (nm?.isNotificationPolicyAccessGranted == true) {
                try {
                    nm.setInterruptionFilter(filter)
                } catch (_: Exception) {
                    openDndSettingsFallback(nm)
                    return true
                }
            } else {
                try {
                    NotificationCollector.instance?.requestInterruptionFilter(filter)
                } catch (_: Exception) {
                    openDndSettingsFallback(nm)
                    return true
                }
            }
        }

        if (!newState) {
            delay(600L)
            val stillActive = (nm?.currentInterruptionFilter
                ?: android.app.NotificationManager.INTERRUPTION_FILTER_ALL) !=
                android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            if (stillActive) {
                tileRepo?.setTileActive(tile.id, true)
                openDndSettingsFallback(nm)
                return true
            }
        }
        return false
    }

    private fun openDndSettingsFallback(nm: android.app.NotificationManager?) {
        val action = if (nm?.isNotificationPolicyAccessGranted == false) {
            Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
        } else {
            "android.settings.ZEN_MODE_SETTINGS"
        }
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        }
    }

    private fun launchWriteSettingsOrSettings(tile: TileDefinition) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            openSettings(tile)
        }
    }

    private fun toggleFlashlight(on: Boolean) {
        try {
            val cm = context.getSystemService(CameraManager::class.java)
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return

            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                val chars = cm.getCameraCharacteristics(cameraId)
                val maxStrength = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                if (maxStrength > 1) {
                    if (on) {
                        val level = preferredTorchLevel.coerceIn(1, maxStrength)
                        cm.turnOnTorchWithStrengthLevel(cameraId, level)
                    } else {
                        cm.setTorchMode(cameraId, false)
                    }
                    return
                }
            }
            cm.setTorchMode(cameraId, on)
        } catch (_: Exception) {}
    }

    fun setTorchStrength(level: Int) {
        preferredTorchLevel = level
        settings?.let { s ->
            coroutineScope.launch { s.setTorchStrengthLevel(level) }
        }
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        try {
            val cm = context.getSystemService(CameraManager::class.java)
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            val chars = cm.getCameraCharacteristics(cameraId)
            val maxStrength = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
            if (maxStrength > 1) {
                val clamped = level.coerceIn(1, maxStrength)
                cm.turnOnTorchWithStrengthLevel(cameraId, clamped)
            }
        } catch (_: Exception) {}
    }

    fun getTorchMaxStrength(): Int {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return 1
        return try {
            val cm = context.getSystemService(CameraManager::class.java)
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return 1
            cm.getCameraCharacteristics(cameraId)
                .get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
        } catch (_: Exception) {
            1
        }
    }

   private fun openTetherSettings(tile: TileDefinition) {
        try {
            val tetherIntent = Intent("android.settings.TETHER_SETTINGS")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(tetherIntent)
        } catch (_: Exception) {
            openSettings(tile)
        }
    }


    private suspend fun togglePrivileged(tile: TileDefinition) {
        val id = tile.id.lowercase()
        val newState = !tile.isActive

        when {
            id.contains("wifi") || id.contains("internet") -> {
                governor.runShell("svc", "wifi", if (newState) "enable" else "disable")
            }
            id.contains("bt") || id.contains("bluetooth") -> {
                governor.runShell("svc", "bluetooth", if (newState) "enable" else "disable")
            }
            id.contains("dark") || id.contains("uimodenight") || id.contains("night") -> {
                governor.runShell("cmd", "uimode", "night", if (newState) "yes" else "no")
            }
            id.contains("rotation") || id.contains("rotationlock") -> {
                governor.runShell("settings", "put", "system", "accelerometer_rotation", if (newState) "1" else "0")
            }
            id.contains("airplane") -> {
                governor.runShell("cmd", "connectivity", "airplane-mode", if (newState) "enable" else "disable")
            }
            id.contains("location") -> {
                governor.runShell("cmd", "location", "set-location-enabled", if (newState) "true" else "false")
            }
            id.contains("nfc") -> {
                governor.runShell("svc", "nfc", if (newState) "enable" else "disable")
            }
            id.contains("cell") || id.contains("cellular") || id.contains("data") -> {
                governor.runShell("svc", "data", if (newState) "enable" else "disable")
            }
            id.contains("dnd") || id.contains("donotdisturb") -> {
                toggleDnd(tile, newState)
            }
            id.contains("battery") || id.contains("batterymode") -> {
                governor.runShell("cmd", "power", "set-mode", if (newState) "1" else "0")
            }
            else -> {
                val component = tile.componentName ?: tile.id
                governor.clickTile(component)
            }
        }
    }

    private fun openSettings(tile: TileDefinition) {
        val action = tile.settingsAction ?: when (tile.id.lowercase()) {
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "battery", "batterymode" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "vpn" -> Settings.ACTION_VPN_SETTINGS
            "cast" -> Settings.ACTION_CAST_SETTINGS
            "volume" -> Settings.ACTION_SOUND_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
    }

    private fun collapseShade() {
        try {
            val collapseIntent = Intent(context, com.supershade.service.ShadeService::class.java).apply {
                action = com.supershade.service.ShadeService.ACTION_COLLAPSE_SHADE
            }
            context.startService(collapseIntent)
        } catch (_: Exception) {}
        val actions = listOf(
            "com.supershade.action.COLLAPSE_SHADE",
            Intent.ACTION_CLOSE_SYSTEM_DIALOGS,
        )
        for (action in actions) {
            try {
                context.sendBroadcast(Intent(action).setPackage(context.packageName))
            } catch (_: Exception) {}
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                governor.runShell("cmd", "statusbar", "collapse")
            } catch (_: Exception) {}
        }
    }
    
    private fun launchScreenRecorderFallback(tile: TileDefinition) {
        collapseShade()
        val candidates = listOfNotNull(
            tile.componentName?.substringBefore("/")?.let { pkg ->
                context.packageManager.getLaunchIntentForPackage(pkg)
            },
            Intent("com.android.systemui.screenrecord.START_RECORDING").setPackage("com.android.systemui"),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
    }

    private fun launchWalletFallback(tile: TileDefinition) {
        collapseShade()
        val pm = context.packageManager
        val candidates = listOfNotNull(
            pm.getLaunchIntentForPackage("com.google.android.apps.walletnfcrel"),
            Intent("android.service.quickaccesswallet.action.VIEW_WALLET"),
            tile.settingsAction?.let { Intent(it) },
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
    }
}


