package com.supershade.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Holds a still picture of the screen over everything, to hide brief system UI. */
object ScreenCover {
    private var cover: View? = null

    suspend fun show(service: AccessibilityService) {
        if (cover != null) return
        val picture = withTimeoutOrNull(700L) { capture(service) } ?: return
        val view = ImageView(service).apply {
            setImageBitmap(picture)
            scaleType = ImageView.ScaleType.FIT_XY
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        try {
            service.getSystemService(WindowManager::class.java).addView(view, params)
            cover = view
        } catch (_: Exception) {}
    }

    fun hide(service: AccessibilityService) {
        val view = cover ?: return
        cover = null
        try {
            service.getSystemService(WindowManager::class.java).removeView(view)
        } catch (_: Exception) {}
    }

    private suspend fun capture(service: AccessibilityService): Bitmap? = suspendCancellableCoroutine { done ->
        try {
            service.takeScreenshot(
                Display.DEFAULT_DISPLAY,
                service.mainExecutor,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        val bitmap = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        result.hardwareBuffer.close()
                        if (done.isActive) done.resume(bitmap)
                    }

                    override fun onFailure(errorCode: Int) {
                        if (done.isActive) done.resume(null)
                    }
                }
            )
        } catch (_: Exception) {
            if (done.isActive) done.resume(null)
        }
    }
}
