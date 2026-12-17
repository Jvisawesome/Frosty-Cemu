package info.cemu.cemu.emulation.layout

import android.graphics.Rect
import android.view.MotionEvent
import info.cemu.cemu.nativeinterface.NativeInput

/**
 * Sends touches on the TV / GamePad screens to Cemu when the touch-control layer, which
 * covers the whole area, did not use them. One finger at a time, like Cemu's own handler.
 */
object ScreenTouchRouter {
    @Volatile var overlayHandlesScreens = false
    @Volatile var tvRect: Rect? = null
    @Volatile var padRect: Rect? = null

    private var pointerId = -1
    private var isTV = true
    private var origin = Rect()

    fun onTouch(event: MotionEvent, usedByControls: Boolean): Boolean {
        val index = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (usedByControls || pointerId != -1) return false
                val x = event.getX(index).toInt()
                val y = event.getY(index).toInt()
                val pad = padRect
                val tv = tvRect
                val (target, rect) = when {
                    pad != null && pad.contains(x, y) -> false to pad
                    tv != null && tv.contains(x, y) -> true to tv
                    else -> return false
                }
                pointerId = event.getPointerId(index)
                isTV = target
                origin = Rect(rect)
                NativeInput.onTouchDown(x - origin.left, y - origin.top, isTV)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (pointerId == -1) return false
                val i = event.findPointerIndex(pointerId)
                if (i < 0) return false
                NativeInput.onTouchMove(event.getX(i).toInt() - origin.left, event.getY(i).toInt() - origin.top, isTV)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (pointerId == -1) return false
                if (event.actionMasked != MotionEvent.ACTION_CANCEL && event.getPointerId(index) != pointerId) return false
                val i = event.findPointerIndex(pointerId)
                val x = if (i >= 0) event.getX(i).toInt() - origin.left else 0
                val y = if (i >= 0) event.getY(i).toInt() - origin.top else 0
                NativeInput.onTouchUp(x, y, isTV)
                pointerId = -1
                return true
            }
        }
        return false
    }
}
