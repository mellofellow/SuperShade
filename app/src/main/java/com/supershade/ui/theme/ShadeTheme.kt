package com.supershade.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf

sealed class ShadeTheme {
    data object OneUI : ShadeTheme()
    data object Pixel : ShadeTheme()
    data object PureMaterial : ShadeTheme()
    data object Nothing : ShadeTheme()
    data object Cyberpunk : ShadeTheme()
}

enum class DarkThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
    AMOLED,
    AUTO_DAY_NIGHT
}
/**
 * Returns true when the current clock hour falls inside the custom night window.
 * Supports midnight wrap-around (e.g., nightStartHour = 20, dayStartHour = 6).
 */
fun isNightHourNow(
    dayStartHour: Int = 6,
    nightStartHour: Int = 20,
    nowHour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
): Boolean {
    val day = dayStartHour.coerceIn(0, 23)
    val night = nightStartHour.coerceIn(0, 23)
    if (day == night) return false

    return if (night < day) {
        nowHour >= night || nowHour < day
    } else {
        nowHour in night until day
    }
}

val LocalShadeTheme = staticCompositionLocalOf<ShadeTheme> { ShadeTheme.OneUI }
