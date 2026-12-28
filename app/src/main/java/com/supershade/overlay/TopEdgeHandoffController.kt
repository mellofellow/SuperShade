import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

class TopEdgeHandoffController(
    private val context: Context,
    private val statusBarHeightPx: Int,
    private val dismissOverlay: () -> Unit,
    private val reattachGestureOverlayIfNeeded: () -> Unit = {}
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
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    startedInTopEdge = downY <= statusBarHeightPx + touchSlop
                    handedOff = false
                    false // Don't steal normal taps/scrolls unless it becomes a downward edge pull
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!startedInTopEdge || handedOff) return@setOnTouchListener false

                    val dy = event.y - downY
                    val dx = abs(event.x - downX)

                    if (dy > touchSlop * 1.5f && dy > dx * 1.5f) {
                        handedOff = true
                        handoffToStockShade()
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

    private fun handoffToStockShade() {
        // 1. Remove/hide SuperShade's overlay windows (and keep GestureOverlay detached)
        dismissOverlay()

        // 2. Give Moto SystemUI a brief window to settle after overlay removal
        //    before re-enabling any edge gesture monitor.
        mainHandler.postDelayed({
            reattachGestureOverlayIfNeeded()
        }, 600L)
    }
}
