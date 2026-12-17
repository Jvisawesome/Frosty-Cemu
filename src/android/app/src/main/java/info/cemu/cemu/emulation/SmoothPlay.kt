package info.cemu.cemu.emulation

import android.app.Activity
import android.content.Context
import android.os.PowerManager
import android.view.WindowManager
import kotlin.math.abs

/**
 * Frosty Cemu: settings that trade a little battery for steadier frame pacing.
 * - Runs the display at 60 Hz (same resolution), so the Wii U's 30/60 fps frames land on
 *   even refresh boundaries instead of the variable 120 Hz rate juggling them.
 * - Sustained performance mode, where the phone supports it, to avoid the clock spikes and
 *   drops that show up as hitches once the phone warms up.
 * - Keeps the screen on.
 */
object SmoothPlay {
    fun apply(activity: Activity) {
        val window = activity.window
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val power = activity.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (power.isSustainedPerformanceModeSupported) {
            window.setSustainedPerformanceMode(true)
        }

        val display = activity.display ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .filter { it.refreshRate >= 59f }
            .minByOrNull { abs(it.refreshRate - 60f) }
            ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }
}
