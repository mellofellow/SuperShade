package com.supershade.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

private val DarkColors = darkColorScheme(
    primary = Color(0xFF1C6FEE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0F4BA8),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF78B3FF),
    onSecondary = Color.Black,
    background = Color(0xFF121212),
    onBackground = Color.White,
    surface = Color(0xFF1E1E1E),
    onSurface = Color.White,
    surfaceContainerLowest = Color(0xFF0C0D0F),
    surfaceContainerLow = Color(0xFF15171B),
    surfaceContainer = Color(0xFF1E2128),
    surfaceContainerHigh = Color(0xFF262932),
    surfaceContainerHighest = Color(0xFF313540),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFC7C7CC),
    outline = Color(0xFF38383A),
    error = Color(0xFFCF6679),
    onError = Color.Black,
)

private val AmoledColors = darkColorScheme(
    primary = Color(0xFF1C6FEE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0F4BA8),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF78B3FF),
    onSecondary = Color.Black,
    background = Color(0xFF000000),
    onBackground = Color.White,
    surface = Color(0xFF0D0D0D),
    onSurface = Color.White,
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF08090C),
    surfaceContainer = Color(0xFF111317),
    surfaceContainerHigh = Color(0xFF1A1C22),
    surfaceContainerHighest = Color(0xFF242730),
    surfaceVariant = Color(0xFF161616),
    onSurfaceVariant = Color(0xFFB0B0B0),
    outline = Color(0xFF242424),
    error = Color(0xFFCF6679),
    onError = Color.Black,
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1C6FEE),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E4FF),
    onPrimaryContainer = Color(0xFF001B3F),
    secondary = Color(0xFF00639B),
    onSecondary = Color.White,
    background = Color(0xFFF8F9FA),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B1F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F7F9),
    surfaceContainer = Color(0xFFECEEF2),
    surfaceContainerHigh = Color(0xFFE4E6EB),
    surfaceContainerHighest = Color(0xFFDCDFE5),
    surfaceVariant = Color(0xFFE1E2EC),
    onSurfaceVariant = Color(0xFF44474F),
    outline = Color(0xFF74777F),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

@Composable
fun SuperShadeAppTheme(
    mode: DarkThemeMode = DarkThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    accentColor: com.supershade.settings.AccentColor = com.supershade.settings.AccentColor.GALAXY_BLUE,
    dayStartHour: Int = 6,
    nightStartHour: Int = 20,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemInDark = isSystemInDarkTheme()
    var clockTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(mode, dayStartHour, nightStartHour) {
        if (mode == DarkThemeMode.AUTO_DAY_NIGHT) {
            while (true) {
                delay(60_000L)
                clockTick++
            }
        }
    }

    val isDark = when (mode) {
        DarkThemeMode.SYSTEM -> systemInDark
        DarkThemeMode.DARK, DarkThemeMode.AMOLED -> true
        DarkThemeMode.LIGHT -> false
        DarkThemeMode.AUTO_DAY_NIGHT -> {
            @Suppress("UNUSED_EXPRESSION")
            clockTick
            isNightHourNow(dayStartHour, nightStartHour)
        }
    }

    val baseScheme = when {
        mode == DarkThemeMode.AMOLED -> AmoledColors
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        isDark -> DarkColors
        else -> LightColors
    }

    val colorScheme = if (accentColor != com.supershade.settings.AccentColor.MONET) {
        val c = Color(accentColor.hex)
        baseScheme.copy(
            primary = c,
            primaryContainer = c.copy(alpha = 0.35f),
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}

fun isNightHourNow(dayStartHour: Int, nightStartHour: Int): Boolean {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val day = dayStartHour.coerceIn(0, 23)
    val night = nightStartHour.coerceIn(0, 23)
    return if (day == night) {
        false
    } else if (night > day) {
        hour >= night || hour < day
    } else {
        hour in night until day
    }
}

