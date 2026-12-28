package com.supershade.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowInsets
import android.view.KeyEvent
import android.widget.FrameLayout
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.supershade.ui.theme.BackdropTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.supershade.ui.shade.ShadeRoot
import com.supershade.viewmodel.ShadeViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Creates and manages the full-screen [TYPE_APPLICATION_OVERLAY] Compose window
 * that renders [ShadeRoot].
 *
 * Because this object lives inside a [android.app.Service] — not an Activity —
 * it provides its own [LifecycleOwner], [ViewModelStoreOwner], [SavedStateRegistryOwner],
 * and [OnBackPressedDispatcherOwner] to the hosted [ComposeView] so that all Compose
 * APIs (including [BackHandler]) and hardware/gesture back keys work seamlessly.
 *
 * API:
 *   [show]  — present the shade (no-op if already visible)
 *   [hide]  — dismiss the shade (no-op if not visible)
 *   [isShowing] — query current visibility
 */
class ShadeWindowManager(
    private val context: Context,
    private val viewModel: ShadeViewModel,
    private val governor: com.supershade.shizuku.StatusBarGovernor? = null,
    private val haptics: com.supershade.haptics.SuperHaptics? = null,
) {

    private val windowManager: WindowManager = context.getSystemService()!!
    private var overlayView: View? = null
    private var statusBarBlockerView: View? = null
    private val handoffController: TopEdgeHandoffController by lazy {
        TopEdgeHandoffController(
            context = context,
            statusBarHeightPx = getStatusBarHeightPx(),
            dismissOverlay = { hide() }
        )
    }

    // A fresh ShadeLifecycleOwner is created on each show() call because
    // LifecycleRegistry cannot transition out of DESTROYED back to RESUMED.
    private var lifecycleOwner: ShadeLifecycleOwner? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var hideJob: Job? = null

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        // Lock overlay display compositor to maximum supported refresh rate (e.g. 120Hz) for ultra-fluid rendering
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val display = context.display
                val maxRate = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 120f
                preferredRefreshRate = maxRate.coerceAtLeast(60f)
            } catch (_: Throwable) {
                preferredRefreshRate = 120f
            }
        }
    }

    init {
        scope.launch {
            viewModel.state
                .map { it.backdropTheme to it.backdropOpacity }
                .distinctUntilChanged()
                .collect { (backdrop, opacity) ->
                    applyBackdropTheme(backdrop, opacity)
                }
        }
    }

    private fun applyBackdropTheme(backdrop: BackdropTheme, opacity: Float = 0.78f) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            @Suppress("DEPRECATION")
            params.flags = params.flags and
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv() or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            params.blurBehindRadius = 0
            overlayView?.let { view ->
                if (view.isAttachedToWindow) {
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    // ---------------------------------------------------------------------------
    // Public API
    // ---------------------------------------------------------------------------

    private var showTimestampMs = 0L

    /** Adds the shade overlay to the window stack and notifies the ViewModel. */
    fun show(expandQs: Boolean = false) {
        showTimestampMs = System.currentTimeMillis()
        hideJob?.cancel()
        hideJob = null

        if (overlayView != null) {
            val statusBarPx = getStatusBarHeightPx()
            params.y = statusBarPx
            params.height = (context.resources.displayMetrics.heightPixels - statusBarPx).coerceAtLeast(1)
            overlayView?.let { existing ->
                handoffController.attachTo(existing)
                if (existing.isAttachedToWindow) {
                    try {
                        windowManager.updateViewLayout(existing, params)
                    } catch (_: Exception) {}
                }
            }
            if (!viewModel.state.value.isOpen) {
                viewModel.open(expandQs = expandQs)
            }
            scope.launch { governor?.collapse() }
            return
        }

        val owner = ShadeLifecycleOwner().also { lifecycleOwner = it }
        owner.start()
        val s = viewModel.state.value
        applyBackdropTheme(s.backdropTheme, s.backdropOpacity)

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeOnBackPressedDispatcherOwner(owner)
            isFocusable = true
            isFocusableInTouchMode = true
            requestFocus()
            setOnKeyListener { _, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    // Swallow spurious or residual back key events dispatched during window opening
                    if (System.currentTimeMillis() - showTimestampMs < 350L) {
                        return@setOnKeyListener true
                    }
                    if (owner.onBackPressedDispatcher.hasEnabledCallbacks()) {
                        owner.onBackPressedDispatcher.onBackPressed()
                    } else {
                        hide()
                    }
                    true
                } else {
                    false
                }
            }
            setContent {
                androidx.compose.runtime.CompositionLocalProvider(
                    com.supershade.haptics.LocalSuperHaptics provides (haptics ?: com.supershade.haptics.SuperHaptics(context))
                ) {
                    ShadeRoot(
                        viewModel = viewModel,
                        onDismiss = { hide() },
                    )
                }
            }
        }
        val view = object : FrameLayout(context) {
            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                if (handoffController.onInterceptTouchEvent(ev)) return true
                return super.onInterceptTouchEvent(ev)
            }
        }.apply {
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                )
            )
        }

        overlayView = view

        val statusBarPx = getStatusBarHeightPx()
        params.y = statusBarPx
        params.height = (context.resources.displayMetrics.heightPixels - statusBarPx).coerceAtLeast(1)
        overlayView = view
        try {
            windowManager.addView(view, params)
            handoffController.attachTo(view)
        } catch (e: Exception) {
            android.util.Log.e("ShadeWindowManager", "Failed to add overlay window", e)
        }
        view.requestApplyInsets()
        if (!viewModel.state.value.isOpen) {
            viewModel.open(expandQs = expandQs)
        }
        scope.launch { governor?.collapse() }
    }

    /** Removes the shade overlay and cleans up Compose / Lifecycle resources after exit animation. */
    fun hide() {
        if (overlayView == null) return
        if (hideJob?.isActive == true) return
        // detachStatusBarBlocker()
        viewModel.close()
        val viewToRemove = overlayView
        val ownerToStop = lifecycleOwner
        hideJob = scope.launch {
            delay(100L)
            if (viewToRemove != null) {
                try {
                    windowManager.removeView(viewToRemove)
                } catch (_: Exception) {}
            }
            if (overlayView === viewToRemove) {
                overlayView = null
                lifecycleOwner = null
            }
            ownerToStop?.stop()
            hideJob = null
        }
    }

    /** Returns true when the shade overlay is currently attached to the window. */
    fun isShowing(): Boolean = overlayView != null

    private fun getStatusBarHeightPx(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val top = windowManager.currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            if (top > 0) return top
        }
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) context.resources.getDimensionPixelSize(resId) else 115
    }

    // Adds an invisible full-width view at the top of the screen that consumes all touch events
    // in the status bar height zone, preventing the native status bar from intercepting swipes
    // while our shade is open. Removed on hide().
    private fun attachStatusBarBlocker() {
        if (statusBarBlockerView != null) return
        val calculatedHeight: Int? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = windowManager.currentWindowMetrics.windowInsets
                .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars())
            if (insets.top > 0) insets.top else null
        } else null

        val statusBarHeight = (calculatedHeight ?: run {
            val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resId > 0) {
                try {
                    context.resources.getDimensionPixelSize(resId)
                } catch (_: Exception) { 48 }
            } else 48
        }).coerceAtLeast(48)

        val blockerParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            statusBarHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        val blocker = View(context).apply {
            setOnTouchListener { _, event ->
                // Consume down/move/up — do not pass to the system status bar window.
                event.action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE,
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL)
            }
        }
        try {
            windowManager.addView(blocker, blockerParams)
            statusBarBlockerView = blocker
        } catch (_: Exception) {}
    }

    private fun detachStatusBarBlocker() {
        val v = statusBarBlockerView ?: return
        statusBarBlockerView = null
        try { windowManager.removeView(v) } catch (_: Exception) {}
    }
}

/**
 * A LifecycleOwner / ViewModelStoreOwner / SavedStateRegistryOwner / OnBackPressedDispatcherOwner
 * for use with ComposeView displayed in a WindowManager overlay.
 */
private class ShadeLifecycleOwner :
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner,
    OnBackPressedDispatcherOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val viewModelStoreInstance = ViewModelStore()
    private val onBackPressedDispatcherInstance = OnBackPressedDispatcher()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = viewModelStoreInstance
    override val onBackPressedDispatcher: OnBackPressedDispatcher
        get() = onBackPressedDispatcherInstance

    fun start() {
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStoreInstance.clear()
    }
}
private class TopEdgeHandoffController(
    private val context: Context,
    private val statusBarHeightPx: Int,
    private val dismissOverlay: () -> Unit,
    private val reattachGestureOverlayIfNeeded: () -> Unit = {},
) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val mainHandler = Handler(Looper.getMainLooper())

    private var downX = 0f
    private var downY = 0f
    private var startedInTopEdge = false
    private var handedOff = false

    @SuppressLint("ClickableViewAccessibility")
    fun attachTo(view: View) {
        view.setOnTouchListener { _, event ->
            handleMotionEvent(event)
            false
         }
     }

    fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        return handleMotionEvent(event)
    }

    private fun handleMotionEvent(event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                // overlayView is already offset by statusBarPx, so touches near y=0
                // (or within the top handoff band) count as a top-edge pull.
                startedInTopEdge = downY <= touchSlop * 3f
                handedOff = false
                false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!startedInTopEdge || handedOff) return false
                val dy = event.y - downY
                val dx = abs(event.x - downX)
                if (dy > touchSlop * 1.5f && dy > dx * 1.5f) {
                    handedOff = true
                    dismissOverlay()
                    mainHandler.postDelayed({ reattachGestureOverlayIfNeeded() }, 600L)
                    true
                } else {
                    false
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                startedInTopEdge = false
                handedOff = false
                false
            }
            else -> false
        }
    }
}
